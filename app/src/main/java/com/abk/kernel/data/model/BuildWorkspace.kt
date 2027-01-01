package com.abk.kernel.data.model

data class BuildWorkspace(val name: String, val repository: String, val branch: String) {
    val label get() = "$repository@$branch"
}

data class WorkspaceRules(
    val roots: List<String> = emptyList(),
    val rootInput: String? = null,
    val prebuilt: Boolean = true,
    val releaseRepo: String? = null,
    val tagPrefix: String? = null,
    val artifactPrefixes: List<String> = emptyList(),
    val runners: List<KernelRunnerTarget>? = null
) {
    fun kernelArtifact(name: String): Boolean {
        val lower = name.lowercase()
        if (lower.endsWith(".apk") || lower.contains("reject") || lower.contains("manager")) return false
        return artifactPrefixes.any { name.startsWith(it, true) } ||
            kernelSignal.containsMatchIn(lower)
    }

    companion object {
        private val kernelSignal = Regex("""(?:^|[-_. ])(?:anykernel3?|ak3|boot[_.-]?img|kernel[_.-]?(?:android|img|image)|raw[_.-]?image|image(?:\.gz)?|gki)(?:$|[-_. 0-9])|(?:boot|kernel)\.img$|kernel[-_].*\.zip$""")
    }
}
