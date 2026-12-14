// SPDX-License-Identifier: GPL-2.0
static bool abk_control_allowed(void)
{
#ifdef CONFIG_KSU_DISABLE_MANAGER
    return only_root();
#else
    return only_root() || abk_manager_uid(current_uid().val);
#endif
}
