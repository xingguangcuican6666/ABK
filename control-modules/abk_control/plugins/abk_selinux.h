// SPDX-License-Identifier: GPL-2.0
#ifndef ABK_PLUGINS_SELINUX_H
#define ABK_PLUGINS_SELINUX_H

#include <linux/types.h>

#define ABK_DEVICE_NAME "abk_plugins"
#define ABK_DEVICE_PATH "/dev/" ABK_DEVICE_NAME
#define ABK_DEVICE_TYPE "abk_plugins_device"
#define ABK_DEVICE_CONTEXT "u:object_r:" ABK_DEVICE_TYPE ":s0"
#define ABK_APP_DOMAIN "abk_app"
#define ABK_KERNEL_DOMAIN "abk_kernel"
#define ABK_KERNEL_CONTEXT "u:r:" ABK_KERNEL_DOMAIN ":s0"

/* Only the certificate verified ABK package (uid appid) may use the node. */
bool abk_plugins_access_allowed(void);

#endif
