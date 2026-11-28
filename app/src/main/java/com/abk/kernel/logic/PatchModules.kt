package com.abk.kernel.logic

/** `patch_modules` is `|`-separated, each entry `repo_url[@ref]` (see build.yml). */
private const val PATCH_MODULES_SEPARATOR = "|"

private val ENTRY_SEPARATORS = charArrayOf('|', '\n')

/** The entries `patch_modules` currently carries. Old values used newlines; accept both. */
fun patchModuleEntries(patchModules: String): List<String> =
    patchModules.split(*ENTRY_SEPARATORS)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()

/**
 * Appends [repoUrl] to the `|`-separated `patch_modules` value. Picking the same repository
 * twice is a no-op rather than a duplicate entry.
 */
fun mergedPatchModules(currentPatchModules: String, repoUrl: String): String =
    patchModuleEntries(currentPatchModules + PATCH_MODULES_SEPARATOR + repoUrl)
        .joinToString(PATCH_MODULES_SEPARATOR)
