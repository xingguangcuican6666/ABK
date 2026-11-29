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
    addPatchModules(currentPatchModules, listOf(repoUrl))

/**
 * Appends several entries in one step.
 *
 * Picking a module out of a module set lands as one entry per child, and applying it one call at
 * a time used to rebuild the value from a stale [currentPatchModules], so only the last child
 * survived.
 */
fun addPatchModules(currentPatchModules: String, repoUrls: Collection<String>): String =
    patchModuleEntries(currentPatchModules + PATCH_MODULES_SEPARATOR + repoUrls.joinToString(PATCH_MODULES_SEPARATOR))
        .joinToString(PATCH_MODULES_SEPARATOR)

/**
 * Drop every occurrence of the given entries.
 *
 * A module set is picked one child at a time and each child is written as its own entry, so
 * turning a set off has to be able to remove several entries at once.
 */
fun withoutPatchModules(currentPatchModules: String, repoUrls: Collection<String>): String {
    val dropped = repoUrls.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    return patchModuleEntries(currentPatchModules)
        .filterNot { it in dropped }
        .joinToString(PATCH_MODULES_SEPARATOR)
}

/** Move one entry one step towards the front (delta = -1) or the back (delta = +1). */
fun movedPatchModules(currentPatchModules: String, repoUrl: String, delta: Int): String {
    val entries = patchModuleEntries(currentPatchModules).toMutableList()
    val from = entries.indexOfFirst { it == repoUrl }
    if (from < 0) return entries.joinToString(PATCH_MODULES_SEPARATOR)
    val to = (from + delta).coerceIn(0, entries.size - 1)
    if (to == from) return entries.joinToString(PATCH_MODULES_SEPARATOR)
    val entry = entries.removeAt(from)
    entries.add(to, entry)
    return entries.joinToString(PATCH_MODULES_SEPARATOR)
}

/** `repo_url@ref` → `repo_url`, so a pinned entry still matches its catalogue row. */
fun patchModuleRepoUrl(entry: String): String = entry.substringBefore('@').trim()

/**
 * The label a chosen entry shows: the catalogue's module name when one matches its URL, else the
 * entry itself. Entries carry a URL, not a name, so a list of raw URLs is unreadable on its own.
 */
fun patchModuleLabel(entry: String, nameByRepoUrl: Map<String, String>): String {
    val name = nameByRepoUrl[patchModuleRepoUrl(entry).lowercase()].orEmpty()
    return name.ifBlank { entry }
}
