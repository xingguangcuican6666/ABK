package com.abk.kernel.data.model

enum class WorkspaceOrigin { UPSTREAM, UNCHANGED_FORK, MODIFIED_FORK, THIRD_PARTY, UNVERIFIED }

internal fun GitHubRepo.workspaceOrigin(upstream: String, comparison: CompareResult? = null): WorkspaceOrigin {
    if (fullName.equals(upstream, true)) return WorkspaceOrigin.UPSTREAM
    if (!fork) return WorkspaceOrigin.THIRD_PARTY
    val source = parent ?: return WorkspaceOrigin.UNVERIFIED
    if (!source.fullName.equals(upstream, true)) return WorkspaceOrigin.THIRD_PARTY
    return when {
        comparison == null -> WorkspaceOrigin.UNVERIFIED
        comparison.aheadBy > 0 -> WorkspaceOrigin.MODIFIED_FORK
        comparison.aheadBy == 0 && comparison.status in setOf("identical", "behind") ->
            WorkspaceOrigin.UNCHANGED_FORK
        else -> WorkspaceOrigin.UNVERIFIED
    }
}
