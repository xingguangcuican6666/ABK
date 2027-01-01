// SPDX-License-Identifier: GPL-2.0
#include <linux/abk_plugin.h>
#include <linux/errno.h>
#include <linux/kernel.h>
#include <linux/mutex.h>
#include <linux/mm.h>
#include <linux/slab.h>
#include <linux/string.h>
#include <linux/abk_plugins_internal.h>

#define SNAPSHOT_SIZE 65536

struct abk_rule {
	const char *key;
	int min_value, max_value, step, initial;
	bool read_only;
	unsigned int count;
	int options[32];
};

struct abk_descriptor {
	const char *id;
	const char *spec;
	unsigned int count;
	const struct abk_rule *rules;
};

static const struct abk_descriptor catalog[] = {
#include "settings.inc"
};

static DEFINE_MUTEX(plugin_lock);
static const struct abk_plugin_ops *handlers[ARRAY_SIZE(catalog)];

static int lookup(const char *id)
{
	int i;

	for (i = 0; i < ARRAY_SIZE(catalog); ++i)
		if (!strcmp(id, catalog[i].id))
			return i;
	return -ENOENT;
}

int abk_plugin_register(const struct abk_plugin_ops *ops)
{
	int index, ret = 0;
	unsigned int j;

	if (!ops || !ops->id || !ops->get_setting)
		return -EINVAL;
	index = lookup(ops->id);
	if (index < 0)
		return index;
	for (j = 0; j < catalog[index].count; ++j)
		if (!catalog[index].rules[j].read_only && !ops->set_setting)
			return -EINVAL;
	mutex_lock(&plugin_lock);
	if (handlers[index])
		ret = -EEXIST;
	else
		handlers[index] = ops;
	mutex_unlock(&plugin_lock);
	return ret;
}

void abk_plugin_unregister(const struct abk_plugin_ops *ops)
{
	unsigned int i;

	mutex_lock(&plugin_lock);
	for (i = 0; i < ARRAY_SIZE(handlers); ++i)
		if (handlers[i] == ops)
			handlers[i] = NULL;
	mutex_unlock(&plugin_lock);
}

static bool accepts(const struct abk_rule *rule, int value)
{
	unsigned int i;

	if (rule->count) {
		for (i = 0; i < rule->count; ++i)
			if (value == rule->options[i])
				return true;
		return false;
	}
	return value >= rule->min_value && value <= rule->max_value &&
		!(((unsigned int)value - (unsigned int)rule->min_value) % rule->step);
}

/* Generation bounds the total descriptors plus all integer values to 60 KB.
 * Suppress a single faulty plugin without losing other plugins or Control.
 */
char *abk_plugins_snapshot(void)
{
	char *out = kvzalloc(SNAPSHOT_SIZE, GFP_KERNEL);
	unsigned int i, j;
	size_t n = 1;

	if (!out)
		return NULL;
	out[0] = '[';
	mutex_lock(&plugin_lock);
	for (i = 0; i < ARRAY_SIZE(catalog); ++i) {
		const struct abk_descriptor *desc = &catalog[i];
		const struct abk_plugin_ops *ops = handlers[i];
		size_t start = n;

		if (!ops)
			continue;
		n += scnprintf(out + n, SNAPSHOT_SIZE - n,
			       "%s{\"spec\":%s,\"values\":[", n > 1 ? "," : "", desc->spec);
		for (j = 0; j < desc->count; ++j) {
			const struct abk_rule *rule = &desc->rules[j];
			int value = 0;

			if (ops->get_setting(rule->key, &value) || !accepts(rule, value))
				break;
			n += scnprintf(out + n, SNAPSHOT_SIZE - n, "%s%d", j ? "," : "", value);
		}
		if (j != desc->count || n > SNAPSHOT_SIZE - 5) {
			n = start;
			continue;
		}
		out[n++] = ']';
		out[n++] = '}';
	}
	mutex_unlock(&plugin_lock);
	out[n++] = ']';
	out[n] = '\0';
	return out;
}

/* plugin ID KEY INTEGER, or plugin ID for reset. No arbitrary command dispatch. */
int abk_plugins_command(const char *command)
{
	char buf[160], *cursor = buf, *id, *key;
	const struct abk_descriptor *desc;
	const struct abk_plugin_ops *ops;
	int index, ret = -ENOENT, value = 0;
	unsigned int i;

	if (!command || strscpy(buf, command, sizeof(buf)) < 0 ||
	    strcmp(strsep(&cursor, " "), "plugin") || !cursor)
		return -EINVAL;
	id = strsep(&cursor, " ");
	key = strsep(&cursor, " ");
	if (key && (!cursor || kstrtoint(cursor, 10, &value)))
		return -EINVAL;
	index = lookup(id);
	if (index < 0)
		return index;
	desc = &catalog[index];
	mutex_lock(&plugin_lock);
	ops = handlers[index];
	if (!ops || !ops->set_setting)
		goto done;
	for (i = 0; i < desc->count; ++i) {
		const struct abk_rule *rule = &desc->rules[i];

		if (rule->read_only || (key && strcmp(key, rule->key)))
			continue;
		if (key && !accepts(rule, value)) {
			ret = -ERANGE;
			break;
		}
		ret = ops->set_setting(rule->key, key ? value : rule->initial);
		if (ret || key)
			break;
	}
done:
	mutex_unlock(&plugin_lock);
	return ret;
}
