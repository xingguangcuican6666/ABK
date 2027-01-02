// SPDX-License-Identifier: GPL-2.0
/*
 * Locate and verify the installed ABK manager APK.
 *
 * The None build trusts exactly one package name and one APK signing
 * certificate. Both are compiled in from ABK's public certificate metadata
 * by the build host (identity.generated.h).
 */
#include <linux/version.h>
#include <crypto/hash.h>
#if LINUX_VERSION_CODE >= KERNEL_VERSION(5, 11, 0)
#include <crypto/sha2.h>
#else
#include <crypto/sha.h>
#endif
#include <linux/err.h>
#include <linux/errno.h>
#include <linux/fs.h>
#include <linux/mm.h>
#include <linux/stat.h>
#include <linux/slab.h>
#include <linux/dcache.h>
#include <linux/kernel.h>
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 12, 0)
#include <linux/sprintf.h>
#endif
#include <linux/limits.h>
#include <linux/namei.h>
#include <linux/path.h>
#include <linux/string.h>
#include <linux/types.h>
#include <linux/uaccess.h>

#include "abk_manager.h"
#include "identity.generated.h"

#ifndef SHA256_DIGEST_SIZE
#define SHA256_DIGEST_SIZE 32
#endif

#define ABK_PACKAGES_LIST "/data/system/packages.list"
#define ABK_SCAN_MAX_ENTRIES 1024
#define ABK_NAME_MAX 256
#define ABK_V2_BLOCK_ID 0x7109871aU
#define ABK_PADDING_BLOCK_ID 0x42726577U
#define ABK_DEP_INFO_BLOCK_ID 0x504b4453U
#define ABK_MAX_SIGNING_PAIR (1024 * 1024)
#define ABK_EOCD_MAX 65557
#define ABK_PATH_MAX 512

static int abk_sha256(const void *data, size_t len, u8 *digest)
{
	struct crypto_shash *alg;
	struct shash_desc *desc;
	int ret;

	alg = crypto_alloc_shash("sha256", 0, 0);
	if (IS_ERR(alg))
		return PTR_ERR(alg);
	desc = kzalloc(sizeof(*desc) + crypto_shash_descsize(alg), GFP_KERNEL);
	if (!desc) {
		crypto_free_shash(alg);
		return -ENOMEM;
	}
	desc->tfm = alg;
	ret = crypto_shash_digest(desc, data, len, digest);
	kfree(desc);
	crypto_free_shash(alg);
	return ret;
}

static u16 abk_le16(const u8 *p)
{
	return (u16)p[0] | (u16)p[1] << 8;
}

static u32 abk_le32(const u8 *p)
{
	return (u32)p[0] | (u32)p[1] << 8 | (u32)p[2] << 16 | (u32)p[3] << 24;
}

static bool abk_read_exact(struct file *file, void *buf, size_t len,
			   loff_t *pos, loff_t end)
{
	if (*pos < 0 || *pos > end || len > (size_t)(end - *pos))
		return false;
	if (kernel_read(file, buf, len, pos) != (ssize_t)len)
		return false;
	return true;
}

static bool abk_read_u32(struct file *file, u32 *value, loff_t *pos, loff_t end)
{
	return abk_read_exact(file, value, sizeof(*value), pos, end);
}

static bool abk_read_u64(struct file *file, u64 *value, loff_t *pos, loff_t end)
{
	return abk_read_exact(file, value, sizeof(*value), pos, end);
}

static bool abk_read_prefix(struct file *file, loff_t *pos, loff_t container_end,
			    loff_t *value_end)
{
	u32 length;

	if (!abk_read_u32(file, &length, pos, container_end))
		return false;
	if (length > INT_MAX || length > (u64)(container_end - *pos))
		return false;
	*value_end = *pos + length;
	return true;
}

static bool abk_verify_v2_block(struct file *file, loff_t *pos, loff_t block_end)
{
	loff_t signers_end, signer_end, signed_data_end, digests_end;
	loff_t certificates_end;
	u32 cert_size;
	unsigned char *cert;
	u8 digest[SHA256_DIGEST_SIZE];
	char hex[SHA256_DIGEST_SIZE * 2 + 1];
	int i, ret;

	if (!abk_read_prefix(file, pos, block_end, &signers_end) ||
	    !abk_read_prefix(file, pos, signers_end, &signer_end) ||
	    !abk_read_prefix(file, pos, signer_end, &signed_data_end) ||
	    !abk_read_prefix(file, pos, signed_data_end, &digests_end))
		return false;
	*pos = digests_end;
	if (!abk_read_prefix(file, pos, signed_data_end, &certificates_end))
		return false;
	if (!abk_read_u32(file, &cert_size, pos, certificates_end))
		return false;
	if (cert_size != ABK_MANAGER_CERT_SIZE ||
	    !cert_size || cert_size > INT_MAX ||
	    cert_size > (u64)(certificates_end - *pos))
		return false;
	cert = kmalloc(cert_size, GFP_KERNEL);
	if (!cert)
		return false;
	if (!abk_read_exact(file, cert, cert_size, pos, certificates_end)) {
		kfree(cert);
		return false;
	}
	ret = abk_sha256(cert, cert_size, digest);
	kfree(cert);
	if (ret)
		return false;
	for (i = 0; i < SHA256_DIGEST_SIZE; i++)
		scnprintf(hex + i * 2, 3, "%02x", digest[i]);
	hex[SHA256_DIGEST_SIZE * 2] = '\0';
	return !strcmp(hex, ABK_MANAGER_CERT_SHA256);
}

static bool abk_check_signing_block(struct file *file, loff_t file_size)
{
	unsigned char *tail;
	loff_t tail_start, tail_len, eocd = -1, i;
	u32 cd_offset, cd_size, magic;
	u64 size_of_block, size_head, pair_len;
	loff_t pairs_end, pos, pair_end;
	u32 id;
	int v2_blocks = 0;
	bool has_dep_info = false;
	bool valid = false;

	if (file_size < 22)
		return false;
	tail_len = min_t(loff_t, file_size, ABK_EOCD_MAX);
	tail_start = file_size - tail_len;
	tail = kvzalloc(tail_len, GFP_KERNEL);
	if (!tail)
		return false;
	pos = tail_start;
	if (!abk_read_exact(file, tail, tail_len, &pos, file_size))
		goto out_free;
	for (i = 0; i + 22 <= tail_len; ++i) {
		loff_t at = tail_len - 22 - i;
		u16 comment;

		magic = abk_le32(tail + at);
		comment = abk_le16(tail + at + 20);
		if (magic == 0x06054b50U && comment == i) {
			eocd = tail_start + at;
			break;
		}
		if (i == 0xffff)
			break;
	}
	if (eocd < 0)
		goto out_free;
	cd_size = abk_le32(tail + (eocd - tail_start) + 12);
	cd_offset = abk_le32(tail + (eocd - tail_start) + 16);
	if (!cd_offset || (u64)cd_offset + cd_size != (u64)eocd || cd_offset < 0x20)
		goto out_free;
	kvfree(tail);
	tail = NULL;

	/* Reject ZIP64 and locate the APK Signing Block right before the CD. */
	if (eocd >= 20) {
		u32 zip64_magic;

		pos = eocd - 20;
		if (!abk_read_u32(file, &zip64_magic, &pos, file_size))
			goto out_free;
		if (zip64_magic == 0x07064b50U)
			goto out_free;
	}
	pairs_end = (loff_t)cd_offset - 0x18;
	pos = pairs_end;
	if (!abk_read_u64(file, &size_of_block, &pos, cd_offset))
		goto out_free;
	{
		u8 sig[16];

		if (!abk_read_exact(file, sig, sizeof(sig), &pos, cd_offset))
			goto out_free;
		if (memcmp(sig, "APK Sig Block 42", sizeof(sig)))
			goto out_free;
	}
	if (size_of_block < 0x18 || size_of_block > INT_MAX - 8 ||
	    size_of_block > (u64)cd_offset - 8)
		goto out_free;
	pos = (loff_t)cd_offset - (loff_t)size_of_block - 8;
	if (!abk_read_u64(file, &size_head, &pos, pairs_end) ||
	    size_head != size_of_block)
		goto out_free;
	/* pos is now at the first length-prefixed pair. */
	while (pos < pairs_end) {
		if (!abk_read_u64(file, &pair_len, &pos, pairs_end))
			goto out_free;
		if (pair_len < sizeof(id) || pair_len > ABK_MAX_SIGNING_PAIR ||
		    pair_len > (u64)(pairs_end - pos))
			goto out_free;
		pair_end = pos + (loff_t)pair_len;
		if (!abk_read_u32(file, &id, &pos, pair_end))
			goto out_free;
		if (id == ABK_V2_BLOCK_ID) {
			v2_blocks++;
			if (!abk_verify_v2_block(file, &pos, pair_end))
				goto out_free;
		} else if (id == ABK_DEP_INFO_BLOCK_ID) {
			if (has_dep_info)
				goto out_free;
			has_dep_info = true;
		} else if (id == ABK_PADDING_BLOCK_ID) {
			/* APK verity padding. */
		} else {
			/* Match ABK's kernel-side signature parser: any other
			 * pair id invalidates the file. */
			goto out_free;
		}
		pos = pair_end;
	}
	if (v2_blocks != 1)
		goto out_free;
	valid = true;

out_free:
	if (tail)
		kvfree(tail);
	return valid;
}

static bool abk_verify_apk(const char *path)
{
	struct file *file;
	loff_t size;
	bool valid;

	file = filp_open(path, O_RDONLY, 0);
	if (IS_ERR(file))
		return false;
	size = i_size_read(file_inode(file));
	if (size < 22) {
		filp_close(file, NULL);
		return false;
	}
	valid = abk_check_signing_block(file, size);
	filp_close(file, NULL);
	return valid;
}

/* ------------------------------------------------------------------ */
/* Directory and package scanning.                                     */
/* ------------------------------------------------------------------ */

#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 1, 0)
typedef bool abk_filldir_ret;
#define ABK_FILLDIR_CONTINUE true
#define ABK_FILLDIR_STOP false
#else
typedef int abk_filldir_ret;
#define ABK_FILLDIR_CONTINUE 0
#define ABK_FILLDIR_STOP -EINVAL
#endif

struct abk_name_list {
	struct dir_context base;
	char (*names)[ABK_NAME_MAX];
	int max;
	int count;
};

static abk_filldir_ret abk_list_actor(struct dir_context *ctx, const char *name,
				      int namelen, loff_t offset, u64 ino,
				      unsigned int d_type)
{
	struct abk_name_list *scan =
		container_of(ctx, struct abk_name_list, base);

	if (namelen <= 0 || namelen >= ABK_NAME_MAX || scan->count >= scan->max)
		return ABK_FILLDIR_CONTINUE;
	if ((namelen == 1 && name[0] == '.') ||
	    (namelen == 2 && name[0] == '.' && name[1] == '.'))
		return ABK_FILLDIR_CONTINUE;
	memcpy(scan->names[scan->count], name, namelen);
	scan->names[scan->count][namelen] = '\0';
	scan->count++;
	return ABK_FILLDIR_CONTINUE;
}

static int abk_list_dir(const char *path, char (*names)[ABK_NAME_MAX], int max)
{
	struct abk_name_list scan = {
		.base = { .actor = abk_list_actor },
		.names = names,
		.max = max,
	};
	struct file *dir;
	int ret;

	dir = filp_open(path, O_RDONLY | O_DIRECTORY, 0);
	if (IS_ERR(dir))
		return PTR_ERR(dir);
	ret = iterate_dir(dir, &scan.base);
	filp_close(dir, NULL);
	if (ret < 0 && !scan.count)
		return ret;
	return scan.count;
}

static bool abk_path_is_file(const char *path)
{
	struct path p;
	struct inode *inode;
	bool ok = false;

	if (kern_path(path, LOOKUP_FOLLOW, &p))
		return false;
	inode = d_backing_inode(p.dentry);
	if (inode && S_ISREG(inode->i_mode))
		ok = true;
	path_put(&p);
	return ok;
}

static bool abk_name_has_pkg_prefix(const char *name)
{
	size_t len = strlen(ABK_MANAGER_PACKAGE);

	return !strncmp(name, ABK_MANAGER_PACKAGE, len) && name[len] == '-';
}

static bool abk_check_apk_dir(const char *dir, char *out, size_t out_size)
{
	char candidate[ABK_PATH_MAX];

	if (scnprintf(candidate, sizeof(candidate), "%s/base.apk", dir) >=
	    (int)sizeof(candidate))
		return false;
	if (!abk_path_is_file(candidate))
		return false;
	strscpy(out, candidate, out_size);
	return true;
}

static bool abk_scan_subdir(const char *dir, char *out, size_t out_size)
{
	char (*names)[ABK_NAME_MAX];
	int count, i;
	bool found = false;

	names = kvzalloc((size_t)ABK_SCAN_MAX_ENTRIES * ABK_NAME_MAX, GFP_KERNEL);
	if (!names)
		return false;
	count = abk_list_dir(dir, names, ABK_SCAN_MAX_ENTRIES);
	for (i = 0; i < count; ++i) {
		char candidate[ABK_PATH_MAX];

		if (!abk_name_has_pkg_prefix(names[i]))
			continue;
		if (scnprintf(candidate, sizeof(candidate), "%s/%s",
			      dir, names[i]) >= (int)sizeof(candidate))
			continue;
		if (abk_check_apk_dir(candidate, out, out_size)) {
			found = true;
			break;
		}
	}
	kvfree(names);
	return found;
}

/* Find /data/app/<pkg>-<hash>/base.apk (legacy) or
 * /data/app/~~<hash>/<pkg>-<hash>/base.apk (Android 11+). */
static bool abk_locate_apk(char *out, size_t out_size)
{
	char (*names)[ABK_NAME_MAX];
	char path[ABK_PATH_MAX];
	int count, i;
	bool found = false;

	names = kvzalloc((size_t)ABK_SCAN_MAX_ENTRIES * ABK_NAME_MAX, GFP_KERNEL);
	if (!names)
		return false;
	count = abk_list_dir("/data/app", names, ABK_SCAN_MAX_ENTRIES);
	for (i = 0; i < count && !found; ++i) {
		if (abk_name_has_pkg_prefix(names[i])) {
			if (scnprintf(path, sizeof(path), "/data/app/%s",
				      names[i]) < (int)sizeof(path) &&
			    abk_check_apk_dir(path, out, out_size))
				found = true;
			continue;
		}
		if (names[i][0] != '~' || names[i][1] != '~')
			continue;
		if (scnprintf(path, sizeof(path), "/data/app/%s", names[i]) >=
		    (int)sizeof(path))
			continue;
		if (abk_scan_subdir(path, out, out_size))
			found = true;
	}
	kvfree(names);
	return found;
}

static char *abk_next_token(char **cursor)
{
	char *start = *cursor;

	while (*start == ' ' || *start == '\t')
		start++;
	if (!*start) {
		*cursor = start;
		return NULL;
	}
	*cursor = start;
	while (**cursor && **cursor != ' ' && **cursor != '\t')
		(*cursor)++;
	if (**cursor) {
		**cursor = '\0';
		(*cursor)++;
	}
	return start;
}

static bool abk_parse_uid_token(const char *token, u32 *uid)
{
	u32 value = 0;
	const char *p;

	if (!token || !*token)
		return false;
	for (p = token; *p; ++p) {
		u32 digit;

		if (*p < '0' || *p > '9')
			return false;
		digit = *p - '0';
		if (value > (U32_MAX - digit) / 10)
			return false;
		value = value * 10 + digit;
	}
	*uid = value;
	return true;
}

/* Parse the stable header fields used by packages.list. */
static bool abk_package_header(char *line, char **package, u32 *uid,
			       char **fields)
{
	char *cursor = line;
	char *uid_token;

	*package = abk_next_token(&cursor);
	if (!*package)
		return false;
	uid_token = abk_next_token(&cursor);
	if (!uid_token || strlen(*package) >= ABK_NAME_MAX ||
	    !abk_parse_uid_token(uid_token, uid))
		return false;
	*fields = cursor;
	return true;
}

static bool abk_package_record_valid(char *fields)
{
	char *debuggable = abk_next_token(&fields);
	char *data_dir = abk_next_token(&fields);
	char *seinfo = abk_next_token(&fields);
	char *target_sdk = abk_next_token(&fields);
	u32 sdk;

	if (!debuggable || (strcmp(debuggable, "0") && strcmp(debuggable, "1")) ||
	    !data_dir || data_dir[0] != '/' || !data_dir[1] || !seinfo ||
	    !target_sdk || !abk_parse_uid_token(target_sdk, &sdk) ||
	    !sdk || sdk > 1000)
		return false;
	return true;
}

static bool abk_copy_packages_line(const char *data, size_t len, size_t *offset,
				   char line[512])
{
	size_t start = *offset, line_len;

	while (*offset < len && data[*offset] != '\n')
		(*offset)++;
	line_len = *offset - start;
	if (*offset < len)
		(*offset)++;
	if (line_len && data[start + line_len - 1] == '\r')
		line_len--;
	if (line_len >= 512)
		return false;
	memcpy(line, data + start, line_len);
	line[line_len] = '\0';
	return true;
}

static int abk_find_uid(u32 *appid_out)
{
	struct file *file;
	char *data;
	loff_t pos = 0, end;
	ssize_t n;
	size_t offset = 0;
	u32 candidate = 0;
	bool found = false;
	int ret = -ENOENT;

	if (!appid_out)
		return -EINVAL;
	file = filp_open(ABK_PACKAGES_LIST, O_RDONLY, 0);
	if (IS_ERR(file))
		return PTR_ERR(file);
	end = i_size_read(file_inode(file));
	if (end <= 0 || end > 8 * 1024 * 1024) {
		ret = end <= 0 ? -ENOENT : -E2BIG;
		goto out_close;
	}
	data = kvzalloc((size_t)end + 1, GFP_KERNEL);
	if (!data) {
		ret = -ENOMEM;
		goto out_close;
	}
	while (pos < end) {
		n = kernel_read(file, data + pos, min_t(loff_t, end - pos, 65536), &pos);
		if (n <= 0) {
			ret = n < 0 ? (int)n : -EIO;
			goto out_free;
		}
	}

	/* First find a complete manager record. Reject malformed manager records. */
	while (offset < end) {
		char line[512];
		char *package, *fields;
		u32 uid;
		bool fits = abk_copy_packages_line(data, (size_t)end, &offset, line);

		if (!fits) {
			/* Never accept a matching identity from a truncated record. */
			ret = -E2BIG;
			goto out_free;
		}
		if (!abk_package_header(line, &package, &uid, &fields)) {
			char *cursor = line;
			char *record_package = abk_next_token(&cursor);

			if (record_package && !strcmp(record_package, ABK_MANAGER_PACKAGE)) {
				ret = -EINVAL;
				goto out_free;
			}
			continue;
		}
		if (strcmp(package, ABK_MANAGER_PACKAGE))
			continue;
		if (!abk_package_record_valid(fields)) {
			ret = -EINVAL;
			goto out_free;
		}
		if (uid % 100000 < 10000 ||
		    (found && candidate != uid % 100000)) {
			ret = -EINVAL;
			goto out_free;
		}
		candidate = uid % 100000;
		found = true;
	}
	if (!found)
		goto out_free;

	/* Refuse shared appIds: UID-only authorization cannot distinguish packages. */
	offset = 0;
	while (offset < end) {
		char line[512];
		char *package, *fields;
		u32 uid;
		bool fits = abk_copy_packages_line(data, (size_t)end, &offset, line);

		if (!fits) {
			ret = -E2BIG;
			goto out_free;
		}
		if (!abk_package_header(line, &package, &uid, &fields))
			continue;
		if (strcmp(package, ABK_MANAGER_PACKAGE) && uid % 100000 == candidate) {
			pr_warn("abk_plugins: manager appId is shared with package %s\n",
				package);
			ret = -EACCES;
			goto out_free;
		}
	}
	*appid_out = candidate;
	ret = 0;
out_free:
	kvfree(data);
out_close:
	filp_close(file, NULL);
	return ret;
}

/* Serializes scans; the worker calls this from process context only. */
int abk_manager_sync(int *appid)
{
	char *apk_path;
	u32 verified_appid;
	int ret;

	if (!appid)
		return -EINVAL;
	ret = abk_find_uid(&verified_appid);
	if (ret)
		return ret;
	apk_path = kmalloc(ABK_PATH_MAX, GFP_KERNEL);
	if (!apk_path)
		return -ENOMEM;
	ret = -ENOENT;
	if (abk_locate_apk(apk_path, ABK_PATH_MAX)) {
		if (abk_verify_apk(apk_path))
			ret = 0;
		else
			pr_warn("abk_plugins: APK signature mismatch: %s\n",
				apk_path);
	}
	kfree(apk_path);
	if (!ret)
		*appid = verified_appid;
	return ret;
}
