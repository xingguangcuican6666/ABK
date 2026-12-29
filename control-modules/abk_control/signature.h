// SPDX-License-Identifier: GPL-2.0
static bool abk_control_allowed(void)
{
    u32 appid = ksu_get_uid_t(current_uid()) % 100000;

    if (only_root())
        return true;
    /* Slot 1 is assigned only after the ABK package and release certificate match. */
    return appid >= 10000 && appid < 20000 && is_manager() &&
           ksu_get_manager_signature_index_by_appid((u16)appid) == 1;
}
