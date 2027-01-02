// SPDX-License-Identifier: GPL-2.0
/* No Root provider. The kernel worker injects the abk_app SELinux domain and
 * labels this node exclusively; the device also verifies the caller belongs
 * to the certificate-checked ABK manager package.
 */
#include <linux/fs.h>
#include <linux/init.h>
#include <linux/miscdevice.h>
#include <linux/mm.h>
#include <linux/slab.h>
#include <linux/uaccess.h>
#include <linux/abk_plugins_internal.h>
#include "abk_selinux.h"

static ssize_t plugin_read(struct file *file, char __user *dst, size_t len, loff_t *pos)
{
	char *snapshot = file->private_data;

	return simple_read_from_buffer(dst, len, pos, snapshot, strlen(snapshot));
}

static int plugin_open(struct inode *inode, struct file *file)
{
	if (!abk_plugins_access_allowed())
		return -EACCES;
	file->private_data = NULL;
	if (file->f_mode & FMODE_READ) {
		file->private_data = abk_plugins_snapshot();
		if (!file->private_data)
			return -ENOMEM;
	}
	return nonseekable_open(inode, file);
}

static int plugin_release(struct inode *inode, struct file *file)
{
	kvfree(file->private_data);
	return 0;
}

static ssize_t plugin_write(struct file *file, const char __user *src, size_t len, loff_t *pos)
{
	char cmd[160];
	int ret;

	if (!abk_plugins_access_allowed())
		return -EACCES;
	if (!len || len >= sizeof(cmd))
		return -EINVAL;
	if (copy_from_user(cmd, src, len))
		return -EFAULT;
	if (memchr(cmd, 0, len))
		return -EINVAL;
	cmd[len] = 0;
	ret = abk_plugins_command(cmd);
	if (ret)
		return ret;
	return len;
}

static const struct file_operations plugin_fops = {
	.open = plugin_open,
	.read = plugin_read,
	.write = plugin_write,
	.release = plugin_release,
};

static struct miscdevice plugin_device = {
	.minor = MISC_DYNAMIC_MINOR,
	.name = "abk_plugins",
	.fops = &plugin_fops,
	.mode = 0666,
};

static int __init plugin_device_init(void)
{
	return misc_register(&plugin_device);
}
device_initcall(plugin_device_init);
