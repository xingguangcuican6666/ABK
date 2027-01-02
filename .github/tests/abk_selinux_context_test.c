#include <assert.h>
#include <stdio.h>
#include <string.h>

#define ABK_HOST_TEST
#include "abk_selinux_context.h"

static void check_rewrite(const char *input, size_t input_size,
			  const char *expected, size_t expected_size)
{
	char buffer[128];
	size_t size = input_size;
	int changed;

	memset(buffer, 'X', sizeof(buffer));
	memcpy(buffer, input, input_size);
	changed = abk_selinux_rewrite_context(buffer, &size);
	assert(changed == 1);
	assert(size == expected_size);
	assert(!memcmp(buffer, expected, size));
}

int main(void)
{
	char buffer[128] = "u:r:untrusted_app:s0:c512,c768";
	size_t size = strlen(buffer) + 1;

	check_rewrite("u:r:untrusted_app:s0:c512,c768\0",
		      strlen("u:r:untrusted_app:s0:c512,c768") + 1,
		      "u:r:abk_app:s0:c512,c768\0",
		      strlen("u:r:abk_app:s0:c512,c768") + 1);
	check_rewrite("u:r:untrusted_app_32:s0:c10,c20\n",
		      strlen("u:r:untrusted_app_32:s0:c10,c20\n"),
		      "u:r:abk_app:s0:c10,c20\n",
		      strlen("u:r:abk_app:s0:c10,c20\n"));
	check_rewrite("u:r:untrusted_app_30:s0\0", strlen("u:r:untrusted_app_30:s0") + 1,
		      "u:r:abk_app:s0\0", strlen("u:r:abk_app:s0") + 1);
	/* Rewrite the same buffer with libselinux's trailing NUL. */
	assert(abk_selinux_rewrite_context(buffer, &size) == 1);
	assert(size == strlen("u:r:abk_app:s0:c512,c768") + 1);
	assert(!memcmp(buffer, "u:r:abk_app:s0:c512,c768\0", size));

	/* Second rewrite on abk_app is a no-op. */
	{
		char again[128] = "u:r:abk_app:s0:c512,c768";
		size_t again_size = strlen(again) + 1;

		assert(abk_selinux_rewrite_context(again, &again_size) == 0);
	}

	/* Non-untrusted domains, malformed and embedded NUL inputs are untouched. */
	size = strlen("u:r:zygote:s0") + 1;
	memcpy(buffer, "u:r:zygote:s0", size);
	assert(abk_selinux_rewrite_context(buffer, &size) == 0);
	assert(!strcmp(buffer, "u:r:zygote:s0"));

	size = strlen("u:r:untrusted_app") + 1;
	memcpy(buffer, "u:r:untrusted_app", size);
	assert(abk_selinux_rewrite_context(buffer, &size) == 0);

	memset(buffer, 0, sizeof(buffer));
	memcpy(buffer, "u:r:untrusted_app:s0", 20);
	buffer[8] = '\0';
	size = 21;
	assert(abk_selinux_rewrite_context(buffer, &size) == 0);

	size = 0;
	assert(abk_selinux_rewrite_context(buffer, &size) == 0);
	assert(abk_selinux_rewrite_context(NULL, &size) == 0);
	puts("abk context rewrite ok");
	return 0;
}
