// SPDX-License-Identifier: GPL-2.0
/*
 * Runtime SELinux domain for the None build.
 *
 * The None image has no root provider, so this driver duplicates the active
 * policydb, creates abk_app and an exclusive device type for /dev/abk_plugins,
 * clones the device's untrusted_app permissions for abk_app and redirects the
 * verified ABK manager's setprocattr("current") write to abk_app.
 */
#include <linux/atomic.h>
#include <linux/cred.h>
#include <linux/err.h>
#include <linux/errno.h>
#include <linux/fs.h>
#include <linux/dcache.h>
#include <linux/init.h>
#include <linux/jiffies.h>
#include <linux/kernel.h>
#include <linux/version.h>
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 12, 0)
#include <linux/sprintf.h>
#endif
#include <linux/kprobes.h>
#include <linux/lockdep.h>
#include <linux/mm.h>
#include <linux/mutex.h>
#include <linux/namei.h>
#include <linux/path.h>
#include <linux/rcupdate.h>
#include <linux/sched.h>
#include <linux/security.h>
#include <linux/slab.h>
#include <linux/stat.h>
#include <linux/string.h>
#include <linux/types.h>
#include <linux/uaccess.h>
#include <linux/vmalloc.h>
#include <linux/workqueue.h>

#include "ss/avtab.h"
#include "ss/constraint.h"
#include "ss/ebitmap.h"
#include "ss/hashtab.h"
#include "ss/policydb.h"
#include "ss/services.h"
#include "ss/symtab.h"
#include "objsec.h"
#include "security.h"
#include "xfrm.h"

#include "abk_manager.h"
#include "abk_selinux.h"
#include "abk_selinux_context.h"

#define ABK_MAX_UNTRUSTED_TYPES 16
#define ABK_RULE_COPY_LIMIT 65536

#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 4, 0)
static bool abk_selinux_ready(void)
{
	return selinux_initialized();
}
#else
static bool abk_selinux_ready(void)
{
	return selinux_initialized(&selinux_state);
}
#endif

#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 4, 0)
extern int avc_ss_reset(u32 seqno);
#else
extern int avc_ss_reset(struct selinux_avc *avc, u32 seqno);
#endif

static void abk_reset_avc(u32 seqno)
{
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 4, 0)
	avc_ss_reset(seqno);
#else
	avc_ss_reset(selinux_state.avc, seqno);
#endif
	selnl_notify_policyload(seqno);
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 4, 0)
	selinux_status_update_policyload(seqno);
#else
	selinux_status_update_policyload(&selinux_state, seqno);
#endif
	selinux_xfrm_notify_policyload();
}

/* ------------------------------------------------------------------ */
/* Minimal policydb editing, adapted from the GPL-2.0 KernelSU core.  */
/* ------------------------------------------------------------------ */

static void *abk_kvrealloc(void *p, size_t new_size, size_t old_size)
{
	void *next;

	if (new_size <= old_size)
		return p;
	next = kvmalloc(new_size, GFP_KERNEL);
	if (!next)
		return NULL;
	if (p) {
		memcpy(next, p, old_size);
		kvfree(p);
	}
	return next;
}

static void abk_policydb_grow(struct policydb *db, size_t extra)
{
	db->len += extra;
}

static struct avtab_node *abk_get_avtab_node(struct policydb *db,
					     struct avtab_key *key)
{
	struct avtab_node *node;
	struct avtab_datum datum = {};

	node = avtab_search_node(&db->te_avtab, key);
	if (node)
		return node;
	datum.u.data = key->specified == AVTAB_AUDITDENY ? ~0U : 0U;
	node = avtab_insert_nonunique(&db->te_avtab, key, &datum);
	if (node)
		abk_policydb_grow(db, sizeof(struct avtab_key) +
				  sizeof(struct avtab_datum) + 16);
	return node;
}

static bool abk_has_type(struct policydb *db, const char *name)
{
	return symtab_search(&db->p_types, name) != NULL;
}

static bool abk_set_permissive(struct policydb *db, const char *type_name)
{
	struct type_datum *type;

	type = symtab_search(&db->p_types, type_name);
	if (!type)
		return false;
	if (ebitmap_set_bit(&db->permissive_map, type->value, 1))
		return false;
	abk_policydb_grow(db, 32);
	return true;
}

static bool abk_add_type(struct policydb *db, const char *type_name, bool attr)
{
	struct type_datum *type;
	struct ebitmap *new_attr_map;
	struct type_datum **new_val_to_struct;
	char **new_name;
	char *key;
	u32 value;
	int i;

	if (symtab_search(&db->p_types, type_name))
		return true;
	type = kzalloc(sizeof(*type), GFP_KERNEL);
	if (!type)
		return false;
	key = kstrdup(type_name, GFP_KERNEL);
	if (!key) {
		kfree(type);
		return false;
	}
	value = db->p_types.nprim + 1;
	type->primary = 1;
	type->value = value;
	type->attribute = attr;

	new_attr_map = abk_kvrealloc(db->type_attr_map_array,
				     value * sizeof(struct ebitmap),
				     (value - 1) * sizeof(struct ebitmap));
	if (!new_attr_map)
		goto err_free;
	db->type_attr_map_array = new_attr_map;
	ebitmap_init(&db->type_attr_map_array[value - 1]);

	new_val_to_struct = abk_kvrealloc(db->type_val_to_struct,
					  sizeof(*db->type_val_to_struct) * value,
					  sizeof(*db->type_val_to_struct) * (value - 1));
	if (!new_val_to_struct)
		goto err_ebitmap;
	db->type_val_to_struct = new_val_to_struct;

	new_name = abk_kvrealloc(db->sym_val_to_name[SYM_TYPES],
				 sizeof(char *) * value,
				 sizeof(char *) * (value - 1));
	if (!new_name)
		goto err_ebitmap;
	db->sym_val_to_name[SYM_TYPES] = new_name;

	if (ebitmap_set_bit(&db->type_attr_map_array[value - 1], value - 1, 1))
		goto err_ebitmap;
	for (i = 0; i < db->p_roles.nprim; ++i) {
		struct role_datum *role = db->role_val_to_struct[i];

		if (role && ebitmap_set_bit(&role->types, value - 1, 1))
			goto err_ebitmap;
	}
	if (symtab_insert(&db->p_types, key, type))
		goto err_ebitmap;

	db->p_types.nprim = value;
	db->type_val_to_struct[value - 1] = type;
	db->sym_val_to_name[SYM_TYPES][value - 1] = key;
	abk_policydb_grow(db, strlen(key) + 256);
	return true;

err_ebitmap:
	for (i = 0; i < db->p_roles.nprim; ++i) {
		struct role_datum *role = db->role_val_to_struct[i];

		if (role)
			ebitmap_set_bit(&role->types, value - 1, 0);
	}
	ebitmap_destroy(&db->type_attr_map_array[value - 1]);
	db->type_attr_map_array[value - 1] = (struct ebitmap){};
err_free:
	kfree(key);
	kfree(type);
	return false;
}

static bool abk_add_attr_raw(struct policydb *db, struct type_datum *type,
			     struct type_datum *attr)
{
	struct ebitmap *sattr = &db->type_attr_map_array[type->value - 1];
	bool had_attr = ebitmap_get_bit(sattr, attr->value - 1);
	int i;

	if (ebitmap_set_bit(sattr, attr->value - 1, 1))
		return false;
	if (!had_attr)
		abk_policydb_grow(db, 64);
	for (i = 0; i < db->p_classes.table.size; ++i) {
		struct hashtab_node *node;

		for (node = db->p_classes.table.htable[i]; node; node = node->next) {
			struct class_datum *cls = node->datum;
			struct constraint_node *n;
			struct constraint_expr *e;

			for (n = cls->constraints; n; n = n->next) {
				for (e = n->expr; e; e = e->next) {
					if (e->expr_type == CEXPR_NAMES &&
					    ebitmap_get_bit(&e->type_names->types,
							    attr->value - 1) &&
					    ebitmap_set_bit(&e->names,
							    type->value - 1, 1))
						return false;
				}
			}
			for (n = cls->validatetrans; n; n = n->next) {
				for (e = n->expr; e; e = e->next) {
					if (e->expr_type == CEXPR_NAMES &&
					    ebitmap_get_bit(&e->type_names->types,
							    attr->value - 1) &&
					    ebitmap_set_bit(&e->names,
							    type->value - 1, 1))
						return false;
				}
			}
		}
	}
	return true;
}

static bool abk_add_attr(struct policydb *db, const char *type_name,
			 const char *attr_name)
{
	struct type_datum *type_d;
	struct type_datum *attr_d;

	type_d = symtab_search(&db->p_types, type_name);
	if (!type_d || type_d->attribute)
		return false;
	attr_d = symtab_search(&db->p_types, attr_name);
	if (!attr_d || !attr_d->attribute)
		return false;
	return abk_add_attr_raw(db, type_d, attr_d);
}

static bool abk_ensure_type(struct policydb *db, const char *name,
			    const char *attr)
{
	if (!symtab_search(&db->p_types, name) && !abk_add_type(db, name, false))
		return false;
	if (attr && abk_has_type(db, attr))
		return abk_add_attr(db, name, attr);
	return true;
}

static bool abk_allow(struct policydb *db, const char *src, const char *tgt,
		      const char *cls_name, const char *perm)
{
	struct type_datum *src_d, *tgt_d;
	struct class_datum *cls_d;
	struct perm_datum *perm_d;
	struct avtab_key key = {};
	struct avtab_node *node;

	src_d = symtab_search(&db->p_types, src);
	tgt_d = symtab_search(&db->p_types, tgt);
	cls_d = symtab_search(&db->p_classes, cls_name);
	if (!src_d || !tgt_d || !cls_d)
		return false;
	perm_d = symtab_search(&cls_d->permissions, perm);
	if (!perm_d && cls_d->comdatum)
		perm_d = symtab_search(&cls_d->comdatum->permissions, perm);
	if (!perm_d || !perm_d->value || perm_d->value > 32)
		return false;
	key.source_type = src_d->value;
	key.target_type = tgt_d->value;
	key.target_class = cls_d->value;
	key.specified = AVTAB_ALLOWED;
	node = abk_get_avtab_node(db, &key);
	if (!node)
		return false;
	node->datum.u.data |= 1U << (perm_d->value - 1);
	return true;
}

static bool abk_allow_if(struct policydb *db, const char *src, const char *tgt,
			 const char *cls_name, const char *perm)
{
	if (!abk_has_type(db, tgt) || !abk_has_type(db, src))
		return true;
	return abk_allow(db, src, tgt, cls_name, perm);
}

static struct selinux_policy *abk_dup_policy(struct selinux_policy *old_pol)
{
	struct policy_file fp;
	struct selinux_policy *new_pol;
	void *data;
	size_t len;
	int ret;

	/* Some device policymakers omit a type from its own type_attr_map
	 * entry; policydb_read() adds it back and may need one extra ebitmap
	 * word per type. Test for that and reserve the extra space. */
	len = old_pol->policydb.len +
	      (size_t)old_pol->policydb.p_types.nprim * (sizeof(u32) + sizeof(u64));
	data = vmalloc(len);
	if (!data)
		return ERR_PTR(-ENOMEM);
	fp.data = data;
	fp.len = len;
	ret = policydb_write(&old_pol->policydb, &fp);
	if (ret)
		goto err_free;
	len -= fp.len;
#if LINUX_VERSION_CODE < KERNEL_VERSION(6, 18, 0) && \
    defined(POLICYDB_CONFIG_ANDROID_NETLINK_ROUTE)
	{
		/* Preserve Android netlink configuration bits lost by policydb_write. */
		size_t config_off = sizeof(u32) * 2 + strlen(POLICYDB_STRING) + sizeof(u32);
		u32 *config;

		if (len >= config_off + sizeof(u32)) {
			config = (u32 *)((unsigned long)data + config_off);
			if (old_pol->policydb.android_netlink_route)
				*config |= POLICYDB_CONFIG_ANDROID_NETLINK_ROUTE;
			if (old_pol->policydb.android_netlink_getneigh)
				*config |= POLICYDB_CONFIG_ANDROID_NETLINK_GETNEIGH;
		}
	}
#endif
	new_pol = kmemdup(old_pol, sizeof(*old_pol), GFP_KERNEL);
	if (!new_pol) {
		ret = -ENOMEM;
		goto err_free;
	}
	memset(&new_pol->policydb, 0, sizeof(new_pol->policydb));
	fp.data = data;
	fp.len = len;
	ret = policydb_read(&new_pol->policydb, &fp);
	if (ret) {
		kfree(new_pol);
		goto err_free;
	}
	new_pol->policydb.len = len;
	kvfree(data);
	return new_pol;

err_free:
	kvfree(data);
	return ERR_PTR(ret);
}

static void abk_destroy_policy(struct selinux_policy *pol)
{
	policydb_destroy(&pol->policydb);
	kfree(pol);
}

static int abk_untrusted_types(struct policydb *db, u32 *values, int max)
{
	const size_t prefix_len = sizeof(ABK_APP_UNTRUSTED_PREFIX) - 1;
	int i, count = 0;

	for (i = 0; i < db->p_types.table.size && count < max; ++i) {
		struct hashtab_node *node;

		for (node = db->p_types.table.htable[i]; node; node = node->next) {
			struct type_datum *type = node->datum;
			const char *name = node->key;

			if (!type || type->attribute || !name || !node->key)
				continue;
			if (strncmp(name, ABK_APP_UNTRUSTED_PREFIX, prefix_len))
				continue;
			values[count++] = type->value;
			if (count >= max)
				break;
		}
	}
	return count;
}

struct abk_rule_copy {
	struct avtab_key key;
	struct avtab_datum datum;
};

static bool abk_matches_type(const u32 *values, int count, u32 value)
{
	int i;

	for (i = 0; i < count; ++i)
		if (values[i] == value)
			return true;
	return false;
}

static int abk_clone_one(struct policydb *db, struct avtab_key *key,
			 struct avtab_datum *datum)
{
	struct avtab_node *node;

	if (key->specified & AVTAB_XPERMS) {
		/* XPERMS entries are intentionally non-unique and the
		 * avtab stores a copy in its own slab, so copy the datum
		 * payload directly. */
		if (!avtab_insert_nonunique(&db->te_avtab, key, datum))
			return -ENOMEM;
		abk_policydb_grow(db, sizeof(struct avtab_key) +
				  sizeof(struct avtab_datum) + 64);
		return 0;
	}
	node = avtab_search_node(&db->te_avtab, key);
	if (node) {
		if (key->specified & AVTAB_TYPE) {
			if (node->datum.u.data == datum->u.data)
				return 0;
			if (key->specified & AVTAB_CHANGE) {
				node->datum.u.data = datum->u.data;
				return 0;
			}
			/* Keep the first conflicting transition; later
			 * rules for the same key are ambiguous on the
			 * source policy too. */
			return 0;
		}
		if (key->specified & AVTAB_AUDITDENY)
			node->datum.u.data &= datum->u.data;
		else
			node->datum.u.data |= datum->u.data;
		return 0;
	}
	if (!avtab_insert_nonunique(&db->te_avtab, key, datum))
		return -ENOMEM;
	abk_policydb_grow(db, sizeof(struct avtab_key) +
			  sizeof(struct avtab_datum) + 16);
	return 0;
}

static int abk_clone_rules(struct policydb *db, const u32 *values, int count,
			   u32 app_value)
{
	struct abk_rule_copy *copies = NULL;
	struct avtab_node *node;
	u32 nel = db->te_avtab.nel;
	size_t capacity = 0, found = 0;
	int i, ret = 0;

	if (!nel)
		return 0;
	/* First count how many clones are needed, allocating in a second pass. */
	for (i = 0; i < db->te_avtab.nslot; ++i) {
		for (node = db->te_avtab.htable[i]; node; node = node->next) {
			bool s = abk_matches_type(values, count, node->key.source_type);
			bool t = abk_matches_type(values, count, node->key.target_type);

			if (!s && !t)
				continue;
			capacity += (s && t) ? 3 : 1;
		}
	}
	if (!capacity)
		return 0;
	if (capacity > ABK_RULE_COPY_LIMIT)
		return -E2BIG;
	copies = kvzalloc(capacity * sizeof(*copies), GFP_KERNEL);
	if (!copies)
		return -ENOMEM;
	for (i = 0; i < db->te_avtab.nslot; ++i) {
		for (node = db->te_avtab.htable[i]; node; node = node->next) {
			bool s = abk_matches_type(values, count, node->key.source_type);
			bool t = abk_matches_type(values, count, node->key.target_type);

			if (!s && !t)
				continue;
			copies[found].key = node->key;
			copies[found].datum = node->datum;
			if (node->key.specified & AVTAB_XPERMS) {
				/* avtab_insert_nonunique copies xperms synchronously;
				 * the caller's pointer remains valid through the
				 * clone loop because the old table is still intact.
				 * This is only true while the node exists; run the
				 * clones before touching the source list. */
			}
			if (s && t) {
				copies[found].key.source_type = app_value;
				copies[found].key.target_type = node->key.target_type;
				copies[found + 1] = copies[found];
				copies[found + 1].key.source_type = node->key.source_type;
				copies[found + 1].key.target_type = app_value;
				copies[found + 2] = copies[found];
				copies[found + 2].key.source_type = app_value;
				copies[found + 2].key.target_type = app_value;
				found += 3;
			} else {
				if (s)
					copies[found].key.source_type = app_value;
				if (t)
					copies[found].key.target_type = app_value;
				found++;
			}
		}
	}
	for (i = 0; i < found; ++i) {
		ret = abk_clone_one(db, &copies[i].key, &copies[i].datum);
		if (ret)
			break;
	}
	kvfree(copies);
	return ret;
}

static int abk_clone_filename_trans(struct policydb *db, const u32 *values,
				    int count, u32 app_value)
{
	int i;

	for (i = 0; i < db->filename_trans.size; ++i) {
		struct hashtab_node *node;

		for (node = db->filename_trans.htable[i]; node; node = node->next) {
			struct filename_trans_datum *datum = node->datum;

			while (datum) {
				u32 bit;
				bool copy = false;
				struct ebitmap_node *n;

				ebitmap_for_each_positive_bit(&datum->stypes, n, bit) {
					if (abk_matches_type(values, count, bit + 1)) {
						copy = true;
						break;
					}
				}
				if (copy) {
					if (ebitmap_set_bit(&datum->stypes,
							    app_value - 1, 1))
						return -ENOMEM;
					abk_policydb_grow(db, 64);
				}
				datum = datum->next;
			}
		}
	}
	return 0;
}

static int abk_install_policy(struct policydb *db)
{
	u32 untrusted[ABK_MAX_UNTRUSTED_TYPES];
	struct type_datum *app;
	int count, i;
	u32 app_value;

	count = abk_untrusted_types(db, untrusted, ABK_MAX_UNTRUSTED_TYPES);
	if (!count) {
		pr_warn("abk_plugins: no untrusted_app type in SELinux policy\n");
		return -ENOENT;
	}
	if (!abk_ensure_type(db, ABK_APP_DOMAIN, "domain"))
		return -EINVAL;
	if (!abk_ensure_type(db, ABK_KERNEL_DOMAIN, "domain"))
		return -EINVAL;
	if (!abk_set_permissive(db, ABK_KERNEL_DOMAIN))
		return -EINVAL;
	if (!abk_ensure_type(db, ABK_DEVICE_TYPE, "file_type"))
		return -EINVAL;
	if (abk_has_type(db, "dev_type") &&
	    !abk_add_attr(db, ABK_DEVICE_TYPE, "dev_type"))
		return -EINVAL;
	if (abk_has_type(db, "mlstrustedobject") &&
	    !abk_add_attr(db, ABK_DEVICE_TYPE, "mlstrustedobject"))
		return -EINVAL;

	app = symtab_search(&db->p_types, ABK_APP_DOMAIN);
	if (!app)
		return -EINVAL;
	app_value = app->value;
	for (i = 0; i < count; ++i) {
		struct ebitmap *attrs = &db->type_attr_map_array[untrusted[i] - 1];
		struct ebitmap_node *n;
		u32 bit;

		ebitmap_for_each_positive_bit(attrs, n, bit) {
			struct type_datum *attr;

			if (bit >= db->p_types.nprim)
				continue;
			attr = db->type_val_to_struct[bit];
			if (attr && attr->attribute && attr->value != app_value &&
			    !abk_add_attr_raw(db, app, attr))
				return -ENOMEM;
		}
	}
	{
		int ret = abk_clone_rules(db, untrusted, count, app_value);

		if (ret)
			return ret;
	}
	if (abk_clone_filename_trans(db, untrusted, count, app_value))
		return -ENOMEM;

	if (!abk_allow_if(db, "zygote", ABK_APP_DOMAIN,
			  "process", "dyntransition") ||
	    !abk_allow_if(db, "zygote", "zygote", "process", "setcurrent") ||
	    !abk_allow(db, ABK_APP_DOMAIN, ABK_DEVICE_TYPE,
		       "chr_file", "getattr") ||
	    !abk_allow(db, ABK_APP_DOMAIN, ABK_DEVICE_TYPE,
		       "chr_file", "open") ||
	    !abk_allow(db, ABK_APP_DOMAIN, ABK_DEVICE_TYPE,
		       "chr_file", "read") ||
	    !abk_allow(db, ABK_APP_DOMAIN, ABK_DEVICE_TYPE,
		       "chr_file", "write"))
		return -EINVAL;
	abk_allow_if(db, ABK_APP_DOMAIN, "device", "dir", "search");
	abk_allow_if(db, ABK_APP_DOMAIN, "device", "dir", "getattr");
	abk_allow_if(db, ABK_APP_DOMAIN, "device", "dir", "read");
	abk_allow_if(db, ABK_APP_DOMAIN, "tmpfs", "dir", "search");
	abk_allow_if(db, ABK_APP_DOMAIN, "tmpfs", "dir", "getattr");
	abk_allow_if(db, ABK_APP_DOMAIN, "tmpfs", "dir", "read");

	return 0;
}

static bool abk_has_allow(struct policydb *db, const char *src,
			  const char *tgt, const char *class_name,
			  const char *perm_name)
{
	struct type_datum *src_type = symtab_search(&db->p_types, src);
	struct type_datum *tgt_type = symtab_search(&db->p_types, tgt);
	struct class_datum *class = symtab_search(&db->p_classes, class_name);
	struct perm_datum *perm;
	struct avtab_key key = {};
	struct avtab_node *node;

	if (!src_type || !tgt_type || !class)
		return false;
	perm = symtab_search(&class->permissions, perm_name);
	if (!perm && class->comdatum)
		perm = symtab_search(&class->comdatum->permissions, perm_name);
	if (!perm || !perm->value || perm->value > 32)
		return false;
	key.source_type = src_type->value;
	key.target_type = tgt_type->value;
	key.target_class = class->value;
	key.specified = AVTAB_ALLOWED;
	node = avtab_search_node(&db->te_avtab, &key);
	return node && (node->datum.u.data & (1U << (perm->value - 1)));
}

static bool abk_policy_complete(struct policydb *db)
{
	struct type_datum *kernel = symtab_search(&db->p_types, ABK_KERNEL_DOMAIN);

	return abk_has_type(db, ABK_APP_DOMAIN) && kernel &&
	       abk_has_type(db, ABK_DEVICE_TYPE) &&
	       ebitmap_get_bit(&db->permissive_map, kernel->value) &&
	       abk_has_allow(db, ABK_APP_DOMAIN, ABK_DEVICE_TYPE,
			     "chr_file", "write") &&
	       abk_has_allow(db, "zygote", ABK_APP_DOMAIN,
			     "process", "dyntransition");
}

static bool abk_policy_ensure(void)
{
	struct selinux_policy *old_pol, *new_pol;
	struct policydb *db;

	if (!abk_selinux_ready())
		return false;
	mutex_lock(&selinux_state.policy_mutex);
	old_pol = rcu_dereference_protected(selinux_state.policy,
					    lockdep_is_held(&selinux_state.policy_mutex));
	if (!old_pol) {
		mutex_unlock(&selinux_state.policy_mutex);
		return false;
	}
	db = &old_pol->policydb;
	if (abk_policy_complete(db)) {
		mutex_unlock(&selinux_state.policy_mutex);
		return true;
	}
	new_pol = abk_dup_policy(old_pol);
	if (IS_ERR(new_pol)) {
		pr_warn("abk_plugins: duplicate SELinux policy failed: %ld\n",
			PTR_ERR(new_pol));
		mutex_unlock(&selinux_state.policy_mutex);
		return false;
	}
	if (abk_install_policy(&new_pol->policydb)) {
		pr_warn("abk_plugins: install SELinux policy failed\n");
		abk_destroy_policy(new_pol);
		mutex_unlock(&selinux_state.policy_mutex);
		return false;
	}
	new_pol->latest_granting = old_pol->latest_granting + 1;
	rcu_assign_pointer(selinux_state.policy, new_pol);
	synchronize_rcu();
	abk_destroy_policy(old_pol);
	abk_reset_avc(new_pol->latest_granting);
	mutex_unlock(&selinux_state.policy_mutex);
	pr_info("abk_plugins: installed abk_app SELinux domain\n");
	return true;
}

static void abk_label_device(void)
{
	struct inode_security_struct *isec;
	struct path path;
	struct inode *inode;
	u32 sid = 0;
	int ret;

	ret = security_secctx_to_secid(ABK_DEVICE_CONTEXT,
				       sizeof(ABK_DEVICE_CONTEXT) - 1, &sid);
	if (ret || !sid)
		return;
	if (kern_path(ABK_DEVICE_PATH, LOOKUP_FOLLOW, &path))
		return;
	inode = d_backing_inode(path.dentry);
	if (inode) {
		isec = selinux_inode(inode);
		if (isec) {
			spin_lock(&isec->lock);
			if (isec->sid != sid) {
				isec->sid = sid;
				isec->initialized = LABEL_INITIALIZED;
			}
			spin_unlock(&isec->lock);
		}
		/* ueventd may reset /dev nodes to 0600 after our misc_register. Keep
		 * the node reachable for the verified domain; SELinux and the open
		 * callback still gate every access. */
		if ((inode->i_mode & 0777) != 0666) {
			inode_lock(inode);
			inode->i_mode = (inode->i_mode & S_IFMT) | 0666;
			inode_unlock(inode);
		}
	}
	path_put(&path);
}

static u32 abk_manager_appid;
static bool abk_policy_ready;
static bool abk_probe_registered;
static bool abk_selinux_probe_registered;
static unsigned int abk_tick;

/* ------------------------------------------------------------------ */
/* setprocattr kprobe: steer the verified manager to abk_app.          */
/* ------------------------------------------------------------------ */

#if defined(CONFIG_ARM64)
static unsigned long abk_get_arg(struct pt_regs *regs, int index)
{
	return regs->regs[index];
}
#elif defined(CONFIG_X86_64)
static unsigned long abk_get_arg(struct pt_regs *regs, int index)
{
	switch (index) {
	case 0: return regs->di;
	case 1: return regs->si;
	case 2: return regs->dx;
	case 3: return regs->cx;
	default: return 0;
	}
}
#elif defined(CONFIG_RISCV)
static unsigned long abk_get_arg(struct pt_regs *regs, int index)
{
	switch (index) {
	case 0: return regs->a0;
	case 1: return regs->a1;
	case 2: return regs->a2;
	case 3: return regs->a3;
	default: return 0;
	}
}
#else
static unsigned long abk_get_arg(struct pt_regs *regs, int index)
{
	return 0;
}
#endif

static void abk_set_size_arg(struct pt_regs *regs, int index, unsigned long value)
{
#if defined(CONFIG_ARM64)
	regs->regs[index] = value;
#elif defined(CONFIG_X86_64)
	switch (index) {
	case 0: regs->di = value; break;
	case 1: regs->si = value; break;
	case 2: regs->dx = value; break;
	case 3: regs->cx = value; break;
	}
#elif defined(CONFIG_RISCV)
	switch (index) {
	case 0: regs->a0 = value; break;
	case 1: regs->a1 = value; break;
	case 2: regs->a2 = value; break;
	case 3: regs->a3 = value; break;
	}
#else
	(void)regs; (void)index; (void)value;
#endif
}

static int __nocfi abk_setprocattr_pre(struct kprobe *p, struct pt_regs *regs)
{
	const char *name;
	void *value;
	size_t size;
	u32 appid;

#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 8, 0)
	{
		int lsmid = (int)abk_get_arg(regs, 0);
		if (lsmid != 0 && lsmid != 101) /* LSM_ID_SELINUX */
			return 0;
	}
#else
	{
		const char *lsm = (const char *)abk_get_arg(regs, 0);
		if (lsm && strcmp(lsm, "selinux"))
			return 0;
	}
#endif
	name = (const char *)abk_get_arg(regs, 1);
	value = (void *)abk_get_arg(regs, 2);
	size = (size_t)abk_get_arg(regs, 3);
	if (!name || !value || !size || strcmp(name, "current"))
		return 0;
	if (!READ_ONCE(abk_policy_ready))
		return 0;
	appid = READ_ONCE(abk_manager_appid);
	if (appid < 10000 || (current_uid().val % 100000) != appid)
		return 0;
	if (abk_selinux_rewrite_context(value, &size))
		abk_set_size_arg(regs, 3, (unsigned long)size);
	return 0;
}

static struct kprobe abk_setprocattr_probe = {
	.symbol_name = "security_setprocattr",
	.pre_handler = abk_setprocattr_pre,
};

static int __nocfi abk_selinux_setprocattr_pre(struct kprobe *p, struct pt_regs *regs)
{
	const char *name;
	void *value;
	size_t size;
	u32 appid;

	name = (const char *)abk_get_arg(regs, 0);
	value = (void *)abk_get_arg(regs, 1);
	size = (size_t)abk_get_arg(regs, 2);
	if (!name || !value || !size || strcmp(name, "current"))
		return 0;
	if (!READ_ONCE(abk_policy_ready))
		return 0;
	appid = READ_ONCE(abk_manager_appid);
	if (appid < 10000 || (current_uid().val % 100000) != appid)
		return 0;
	if (abk_selinux_rewrite_context(value, &size))
		abk_set_size_arg(regs, 2, (unsigned long)size);
	return 0;
}

static struct kprobe abk_selinux_setprocattr_probe = {
	.symbol_name = "selinux_setprocattr",
	.pre_handler = abk_selinux_setprocattr_pre,
};

/* ------------------------------------------------------------------ */
/* Periodic worker: inject policy, label node and verify the APK.      */
/* ------------------------------------------------------------------ */

static void abk_work_fn(struct work_struct *work);
static DECLARE_DELAYED_WORK(abk_work, abk_work_fn);

static void abk_set_cred_sid(struct cred *cred, u32 sid)
{
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 18, 0)
	struct cred_security_struct *tsec = selinux_cred(cred);
#else
	struct task_security_struct *tsec = selinux_cred(cred);
#endif
	if (tsec)
		tsec->sid = sid;
}

static struct cred *abk_worker_creds(void)
{
	const char context[] = ABK_KERNEL_CONTEXT;
	struct cred *cred;
	u32 sid = 0;

	if (security_secctx_to_secid(context, sizeof(context) - 1, &sid) || !sid)
		return NULL;
	cred = prepare_creds();
	if (!cred)
		return NULL;
	abk_set_cred_sid(cred, sid);
	return cred;
}

static void abk_work_fn(struct work_struct *work)
{
	const struct cred *old_cred;
	struct cred *worker;
	unsigned int tick = READ_ONCE(abk_tick) + 1;
	int appid = 0;
	int ret;
	bool ready;
	u32 current_appid = READ_ONCE(abk_manager_appid);

	WRITE_ONCE(abk_tick, tick);
	ready = abk_policy_ensure();
	WRITE_ONCE(abk_policy_ready, ready);
	if (ready) {
		worker = abk_worker_creds();
		if (worker) {
			old_cred = override_creds(worker);
			abk_label_device();
			if (!current_appid || (tick % 20) == 0) {
				ret = abk_manager_sync(&appid);
				if (ret == 0)
					WRITE_ONCE(abk_manager_appid, (u32)appid);
				else
					WRITE_ONCE(abk_manager_appid, 0);
			}
			revert_creds(old_cred);
			put_cred(worker);
		}
	}
	if (!READ_ONCE(abk_probe_registered)) {
		if (!register_kprobe(&abk_setprocattr_probe))
			WRITE_ONCE(abk_probe_registered, true);
		else
			pr_warn_ratelimited("abk_plugins: security_setprocattr kprobe unavailable\n");
	}
	if (!READ_ONCE(abk_selinux_probe_registered)) {
		if (!register_kprobe(&abk_selinux_setprocattr_probe))
			WRITE_ONCE(abk_selinux_probe_registered, true);
		else
			pr_warn_ratelimited("abk_plugins: selinux_setprocattr kprobe unavailable\n");
	}
	/* Keep the device label/mode refreshed against ueventd updates; rescan
	 * the package every twentieth tick after the first successful verification. */
	schedule_delayed_work(&abk_work, 3 * HZ);
}

bool abk_plugins_access_allowed(void)
{
	u32 appid = READ_ONCE(abk_manager_appid);

	if (appid < 10000)
		return false;
	return (current_uid().val % 100000) == appid;
}

int __init abk_selinux_init(void)
{
	if (!register_kprobe(&abk_setprocattr_probe))
		WRITE_ONCE(abk_probe_registered, true);
	if (!register_kprobe(&abk_selinux_setprocattr_probe))
		WRITE_ONCE(abk_selinux_probe_registered, true);
	schedule_delayed_work(&abk_work, HZ);
	return 0;
}
late_initcall(abk_selinux_init);
