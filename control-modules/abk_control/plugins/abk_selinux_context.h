// SPDX-License-Identifier: GPL-2.0
#ifndef ABK_SELINUX_CONTEXT_H
#define ABK_SELINUX_CONTEXT_H

#ifdef ABK_HOST_TEST
#include <stdbool.h>
#include <stddef.h>
#include <string.h>
#else
#include <linux/string.h>
#include <linux/types.h>
#endif

#ifndef ABK_APP_DOMAIN
#define ABK_APP_DOMAIN "abk_app"
#endif
#define ABK_APP_UNTRUSTED_PREFIX "untrusted_app"

static inline bool abk_context_has_nul(const char *buffer, size_t size)
{
	return memchr(buffer, 0, size) != NULL;
}

/* Rewrite a zygote supplied "u:r:untrusted_app*:<mls>" context to abk_app.
 * The input may include a trailing NUL (libselinux) and/or newline. Returns 1
 * when rewritten and updates *size_out; the shortened context always fits.
 */
static inline int abk_selinux_rewrite_context(void *value, size_t *size_out)
{
	char *buffer = value;
	size_t raw_size = *size_out;
	size_t parse_end = raw_size;
	size_t content_len;
	size_t type_end;
	size_t new_content_len;
	size_t new_end;
	bool has_nul = false;
	bool has_newline = false;
	static const char prefix[] = "u:r:";
	static const char domain[] = ABK_APP_DOMAIN;
	const size_t prefix_len = sizeof(prefix) - 1;
	const size_t domain_len = sizeof(domain) - 1;
	const size_t untrusted_len = sizeof(ABK_APP_UNTRUSTED_PREFIX) - 1;

	if (!value || raw_size < prefix_len + untrusted_len + 2 || raw_size > 512)
		return 0;
	if (buffer[raw_size - 1] == '\0') {
		has_nul = true;
		parse_end--;
	}
	if (abk_context_has_nul(buffer, parse_end))
		return 0;
	content_len = parse_end;
	if (content_len && buffer[content_len - 1] == '\n') {
		has_newline = true;
		content_len--;
	}
	if (content_len < prefix_len + untrusted_len + 2)
		return 0;
	if (memcmp(buffer, prefix, prefix_len))
		return 0;
	type_end = prefix_len;
	while (type_end < content_len && buffer[type_end] != ':')
		type_end++;
	if (type_end == content_len || type_end - prefix_len < untrusted_len)
		return 0;
	if (memcmp(buffer + prefix_len, ABK_APP_UNTRUSTED_PREFIX, untrusted_len))
		return 0;
	if (prefix_len + untrusted_len < type_end &&
	    buffer[prefix_len + untrusted_len] != '_')
		return 0;
	new_content_len = prefix_len + domain_len + (content_len - type_end);
	new_end = new_content_len + (has_newline ? 1 : 0);
	if (new_end + (has_nul ? 1 : 0) > raw_size)
		return 0;
	memmove(buffer + prefix_len + domain_len, buffer + type_end,
		content_len - type_end);
	memcpy(buffer + prefix_len, domain, domain_len);
	if (has_newline)
		buffer[new_content_len] = '\n';
	if (has_nul)
		buffer[new_end] = '\0';
	*size_out = new_end + (has_nul ? 1 : 0);
	return 1;
}

#endif
