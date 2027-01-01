// SPDX-License-Identifier: GPL-2.0
#ifndef ABK_PLUGIN_INTERNAL_H
#define ABK_PLUGIN_INTERNAL_H
/* Only trusted Control adapters call these. Free snapshots with kvfree(). */
char *abk_plugins_snapshot(void);
int abk_plugins_command(const char *command);
#endif
