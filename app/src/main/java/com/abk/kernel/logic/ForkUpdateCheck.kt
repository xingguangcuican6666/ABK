package com.abk.kernel.logic

import com.abk.kernel.data.model.CompareDetail

/**
 * What a fork is missing from upstream.
 *
 * Builds dispatch from the selected repository's own workflows and `abk/buildui.yml`, so a
 * fork that trails upstream keeps working: the question is only whether upstream changed one
 * of the files the app reads, which makes a sync worth offering rather than required.
 */
data class ForkUpdate(
    /** Upstream commits the fork does not have; a sync brings them in. */
    val commitsToSync: Int = 0,
    /** Commits the fork has that upstream does not. */
    val ownCommits: Int = 0,
    /** Paths among [FORK_UPDATE_PATHS] changed among [commitsToSync]; the rest of the tree is not listed. */
    val changedPaths: List<String> = emptyList(),
)

/** The files a fork must keep current for the app: the workflows it dispatches and its form. */
val FORK_UPDATE_PATHS: List<String> = listOf(
    ".github/workflows/kernel-custom.yml",
    ".github/workflows/kernel-source.yml",
    ".github/workflows/oneplus-custom.yml",
    "abk/buildui.yml",
)

/**
 * Reads a `GET /compare/{upstream}...{forkOwner}:{forkBranch}` answer.
 *
 * The caller passes the fork's own default branch, and GitHub compares as if upstream authored
 * the fork, so `behind_by` is what upstream has that the fork lacks. An unknown answer (no
 * body) yields null so callers keep the previous verdict rather than claim the fork is current.
 */
fun evaluateForkUpdate(compare: CompareDetail?, paths: List<String> = FORK_UPDATE_PATHS): ForkUpdate? {
    compare ?: return null
    // A plain compare of a fork leaves one of the two counts out when it is zero.
    val toSync = compare.behindBy ?: compare.totalCommits ?: 0
    val own = compare.aheadBy ?: 0
    if (toSync <= 0) return ForkUpdate(ownCommits = own)
    // Workflows and the form are known by path, so upstream's other changes need no listing.
    val changed = compare.files
        ?.map { it.filename }
        ?.filter { it in paths }
        ?.distinct()
        ?: emptyList()
    return ForkUpdate(commitsToSync = toSync, ownCommits = own, changedPaths = changed)
}

/**
 * Sync is offered for any upstream commit: a fork that trails the workflows it displays can
 * dispatch an older workflow than the app, and the user should be told. [changedPaths] only
 * sharpens the message.
 */
fun needsForkUpdate(update: ForkUpdate?): Boolean = update != null && update.commitsToSync > 0
