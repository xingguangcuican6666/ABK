// SPDX-License-Identifier: GPL-2.0
#ifndef ABK_MANAGER_H
#define ABK_MANAGER_H

#include <linux/types.h>

/* Caller must run with credentials that can read /data. The APK certificate
 * and package name are compiled in (identity.generated.h). Returns 0 and the
 * verified appid on success, -ENOENT when the package or APK is absent and
 * other negative errno values for read or verification errors. */
int abk_manager_sync(int *appid);

#endif
