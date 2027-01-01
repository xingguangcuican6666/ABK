/* Host-only contract test. Kernel locks, allocation and logging are stubbed. */
#include <assert.h>
#include <errno.h>
#include <stdbool.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <limits.h>

#define ARRAY_SIZE(a) (sizeof(a) / sizeof(*(a)))
#define DEFINE_MUTEX(n) int n
#define mutex_lock(n) ((void)(n))
#define mutex_unlock(n) ((void)(n))
#define kvzalloc(n, g) calloc(1, n)
#define scnprintf snprintf
#define strscpy(d, s, n) ((strlen(s) >= (n)) ? -1 : (int)strlen(strcpy(d, s)))
#define __init
#define late_initcall(x)
#define pr_info(...) fprintf(stderr, __VA_ARGS__)

static int kstrtoint(char *s, int base, int *p)
{
	char *end;
	long value = strtol(s, &end, base);

	if (*end || s == end || value < INT_MIN || value > INT_MAX)
		return -EINVAL;
	*p = value;
	return 0;
}

#include "drivers/abk_plugins/core.c"
#include "drivers/abk_example_build_note.c"

static void snapshot(void)
{
	char *json = abk_plugins_snapshot();

	assert(json);
	puts(json);
	free(json);
}

int main(void)
{
	snapshot();
	assert(example_build_note_init() == 0);
	assert(example_build_note_init() == -EEXIST);
	snapshot();
	assert(abk_plugins_command("plugin example_build_note enabled 1") == 0);
	assert(abk_plugins_command("plugin example_build_note every 0") == -ERANGE);
	assert(abk_plugins_command("plugin example_build_note mode 2") == -ERANGE);
	assert(abk_plugins_command("plugin example_build_note messages 4") < 0);
	assert(abk_plugins_command("plugin example_build_note limit 1 extra") < 0);
	assert(abk_plugins_command("plugin unknown") < 0);
	snapshot();
	assert(abk_plugins_command("plugin example_build_note") == 0);
	snapshot();
	abk_plugin_unregister(&settings);
	snapshot();
	return 0;
}
