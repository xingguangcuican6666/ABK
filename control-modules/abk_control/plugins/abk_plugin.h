// SPDX-License-Identifier: GPL-2.0
#ifndef _LINUX_ABK_PLUGIN_H
#define _LINUX_ABK_PLUGIN_H

#define ABK_PLUGIN_API 1

/* Built-in drivers only. Keep ops alive until unregister returns.
 * Callbacks run under a mutex and must not re-enter the registry.
 */
struct abk_plugin_ops {
	const char *id;
	int (*get_setting)(const char *key, int *value);
	int (*set_setting)(const char *key, int value);
};

int abk_plugin_register(const struct abk_plugin_ops *ops);
void abk_plugin_unregister(const struct abk_plugin_ops *ops);
#endif
