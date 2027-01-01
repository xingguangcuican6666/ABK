package com.abk.kernel.data.model

import com.google.gson.annotations.SerializedName

data class KernelRunnerTarget(
    val runnerVariable: String,
    val switchVariable: String,
    val workflowPath: String,
    val title: String = ""
) {
    init {
        require(workflowPath.matches(Regex("""[.]github/workflows/[A-Za-z0-9_-][A-Za-z0-9_.-]*[.]ya?ml""")))
        require(runnerVariable != switchVariable)
        for (key in listOf(runnerVariable, switchVariable)) {
            require(key.matches(Regex("[A-Z_][A-Z0-9_]{0,99}")) && !key.startsWith("GITHUB_"))
        }
    }

    companion object {
        val GKI = KernelRunnerTarget("KERNEL_RUNNER", "KERNEL_SELF_HOSTED", ".github/workflows/build.yml")
        val ONEPLUS = KernelRunnerTarget("ONEPLUS_RUNNER", "ONEPLUS_SELF_HOSTED", ".github/workflows/oneplus-build.yml")
        val entries = listOf(GKI, ONEPLUS)
    }
}

data class KernelRunnerConfig(
    val labels: String = "",
    val selfHostedEnabled: Boolean = false,
    val supported: Boolean = false
)

data class KernelRunnerSettings(
    val configs: Map<KernelRunnerTarget, KernelRunnerConfig>
)

data class GitHubRepositoryVariable(val name: String, val value: String)

data class GitHubRepositoryVariablesResponse(
    @SerializedName("total_count") val totalCount: Int,
    val variables: List<GitHubRepositoryVariable>
)

data class RepositoryVariableRequest(val name: String, val value: String)
