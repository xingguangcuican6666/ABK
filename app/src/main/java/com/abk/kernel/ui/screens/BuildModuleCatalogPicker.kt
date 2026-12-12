package com.abk.kernel.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abk.kernel.R
import com.abk.kernel.data.model.BuildModuleCatalogItem
import com.abk.kernel.data.model.BuildModuleCatalogChild
import com.abk.kernel.data.model.BuildModuleCatalogRepository
import com.abk.kernel.data.model.BUILD_MODULE_CATALOG_KIND_MODULE_SET
import com.abk.kernel.ui.components.AppButton
import com.abk.kernel.ui.components.AppCheckbox
import com.abk.kernel.ui.components.AppDialog
import com.abk.kernel.ui.components.AppIconButton
import com.abk.kernel.ui.components.AppListItem
import com.abk.kernel.ui.components.AppOutlinedButton
import com.abk.kernel.ui.components.AppSpinner
import com.abk.kernel.ui.components.AppTextButton
import com.abk.kernel.ui.components.appFieldColors
import com.abk.kernel.data.repository.Result
import kotlinx.coroutines.launch
import java.util.Locale

internal fun groupModuleSetChildrenByRepository(
    children: List<BuildModuleCatalogChild>
): List<List<BuildModuleCatalogChild>> = children
    .groupBy { it.repoUrl.trim().trimEnd('/').lowercase(Locale.ROOT) }
    .values
    .toList()

@Composable
internal fun BuildModuleCatalogPicker(
    selectedUrls: List<String>,
    repositories: List<BuildModuleCatalogRepository>,
    refreshingRepositoryIds: Set<String>,
    onSelectionChange: (List<String>) -> Unit,
    onAddRepository: (String) -> Unit,
    onRefreshRepository: (String) -> Unit,
    onRefreshAll: () -> Unit,
    onDeleteRepository: (String) -> Unit,
    onLoadModuleSetChildren: suspend (String) -> Result<List<BuildModuleCatalogChild>>
) {
    var showCatalog by rememberSaveable { mutableStateOf(false) }
    var showRepositoryManagement by rememberSaveable { mutableStateOf(false) }
    var repositoryUrl by rememberSaveable { mutableStateOf("") }
    val coroutineScope = rememberCoroutineScope()
    val catalogEntries = remember(repositories) {
        repositories.flatMap { repository ->
            repository.modules.map { item -> CatalogEntry(item, repository.name.ifBlank { repository.url }) }
        }.distinctBy { it.item.repoUrl.trim().lowercase(Locale.ROOT) }
            .sortedBy { it.item.name.lowercase(Locale.ROOT) }
    }
    val selectedCount = remember(selectedUrls) {
        selectedUrls.asSequence()
            .map(String::trim)
            .filter(String::isNotBlank)
            .distinctBy { it.lowercase(Locale.ROOT) }
            .count()
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            AppOutlinedButton(onClick = { showCatalog = true }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Extension, null, Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.build_external_modules_browse, selectedCount))
            }
            AppIconButton(onClick = onRefreshAll, enabled = refreshingRepositoryIds.isEmpty()) {
                if (refreshingRepositoryIds.isNotEmpty()) AppSpinner(Modifier.size(18.dp))
                else Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.build_external_modules_refresh))
            }
        }
        AppTextButton(onClick = { showRepositoryManagement = !showRepositoryManagement }) {
            Text(stringResource(R.string.build_external_modules_manage_catalogs))
        }
        AnimatedVisibility(showRepositoryManagement) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = repositoryUrl,
                        onValueChange = { repositoryUrl = it },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = appFieldColors(),
                        singleLine = true,
                        label = { Text(stringResource(R.string.build_external_modules_catalog_url)) }
                    )
                    AppButton(
                        onClick = {
                            onAddRepository(repositoryUrl.trim())
                            repositoryUrl = ""
                        },
                        enabled = repositoryUrl.isNotBlank()
                    ) { Text(stringResource(R.string.add)) }
                }
                repositories.forEach { repository ->
                    AppListItem(
                        title = repository.name.ifBlank { repository.url },
                        subtitle = repository.error ?: stringResource(R.string.build_external_modules_catalog_count, repository.modules.size),
                        leadingIcon = Icons.Default.Extension,
                        trailingContent = {
                            Row {
                                AppIconButton(
                                    onClick = { onRefreshRepository(repository.id) },
                                    enabled = repository.id !in refreshingRepositoryIds
                                ) {
                                    if (repository.id in refreshingRepositoryIds) AppSpinner(Modifier.size(18.dp))
                                    else Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.build_external_modules_refresh))
                                }
                                AppIconButton(onClick = { onDeleteRepository(repository.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.build_external_modules_remove_catalog))
                                }
                            }
                        }
                    )
                }
            }
        }
    }

    if (showCatalog) {
        var query by rememberSaveable { mutableStateOf("") }
        var draftUrls by remember { mutableStateOf(selectedUrls.distinctBy { it.trim().lowercase(Locale.ROOT) }) }
        var expandedModuleSets by remember { mutableStateOf(emptySet<String>()) }
        var moduleSetChildren by remember(catalogEntries) {
            mutableStateOf(
                catalogEntries.mapNotNull { entry ->
                    entry.item.children.takeIf { it.isNotEmpty() }?.let { entry.item.repoUrl.lowercase(Locale.ROOT) to it }
                }.toMap()
            )
        }
        var loadingModuleSets by remember { mutableStateOf(emptySet<String>()) }
        var moduleSetErrors by remember { mutableStateOf(emptyMap<String, String>()) }
        LaunchedEffect(showCatalog) {
            if (showCatalog) draftUrls = selectedUrls.distinctBy { it.trim().lowercase(Locale.ROOT) }
        }
        fun toggleUrl(url: String) {
            val selected = draftUrls.any { it.equals(url, ignoreCase = true) }
            draftUrls = if (selected) {
                draftUrls.filterNot { it.equals(url, ignoreCase = true) }
            } else {
                (draftUrls + url).distinctBy { it.trim().lowercase(Locale.ROOT) }
            }
        }
        fun expandModuleSet(entry: CatalogEntry) {
            val url = entry.item.repoUrl.trim()
            val key = url.lowercase(Locale.ROOT)
            if (key in expandedModuleSets) {
                expandedModuleSets = expandedModuleSets - key
                return
            }
            expandedModuleSets = expandedModuleSets + key
            if (moduleSetChildren[key].orEmpty().isNotEmpty() || key in loadingModuleSets) return
            loadingModuleSets = loadingModuleSets + key
            coroutineScope.launch {
                when (val result = onLoadModuleSetChildren(url)) {
                    is Result.Success -> {
                        moduleSetChildren = moduleSetChildren + (key to result.data)
                        moduleSetErrors = moduleSetErrors - key
                    }
                    is Result.Error -> moduleSetErrors = moduleSetErrors + (key to result.message)
                    Result.Loading -> Unit
                }
                loadingModuleSets = loadingModuleSets - key
            }
        }
        val filteredEntries = remember(catalogEntries, query) {
            val normalizedQuery = query.trim().lowercase(Locale.ROOT)
            if (normalizedQuery.isBlank()) catalogEntries else catalogEntries.filter { entry ->
                listOf(entry.item.name, entry.item.description, entry.item.repoUrl, entry.source)
                    .any { it.lowercase(Locale.ROOT).contains(normalizedQuery) }
            }
        }
        AppDialog(
            onDismissRequest = { showCatalog = false },
            title = { Text(stringResource(R.string.build_external_modules_catalog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = appFieldColors(),
                        singleLine = true,
                        label = { Text(stringResource(R.string.module_repo_search)) }
                    )
                    if (repositories.isEmpty() || catalogEntries.isEmpty()) {
                        Text(stringResource(R.string.build_external_modules_catalog_empty))
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp),
                            contentPadding = PaddingValues(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(filteredEntries, key = { it.item.repoUrl.lowercase(Locale.ROOT) }) { entry ->
                                val url = entry.item.repoUrl.trim()
                                val isModuleSet = entry.item.kind == BUILD_MODULE_CATALOG_KIND_MODULE_SET
                                if (isModuleSet) {
                                    val key = url.lowercase(Locale.ROOT)
                                    val children = moduleSetChildren[key].orEmpty()
                                    AppListItem(
                                        title = entry.item.name.ifBlank { url },
                                        subtitle = buildCatalogSubtitle(entry),
                                        leadingIcon = Icons.Default.Extension,
                                        selected = children.isNotEmpty() && children.all { child ->
                                            draftUrls.any { it.equals(child.repoUrl, ignoreCase = true) }
                                        },
                                        trailingContent = {
                                            if (key in loadingModuleSets) AppSpinner(Modifier.size(18.dp))
                                            else Text(if (key in expandedModuleSets) "−" else "+")
                                        },
                                        onClick = { expandModuleSet(entry) }
                                    )
                                    if (key in expandedModuleSets) {
                                        val error = moduleSetErrors[key]
                                        if (error != null) {
                                            Text(error, color = MaterialTheme.colorScheme.error,
                                                style = MaterialTheme.typography.bodySmall,
                                                modifier = Modifier.padding(start = 24.dp))
                                        }
                                        groupModuleSetChildrenByRepository(children).forEach { sameRepositoryChildren ->
                                                val child = sameRepositoryChildren.first()
                                                val childUrl = child.repoUrl.trim()
                                                val selected = draftUrls.any { it.equals(childUrl, ignoreCase = true) }
                                                val childNames = sameRepositoryChildren.map { it.name }.distinct()
                                                val childDescriptions = sameRepositoryChildren.map { it.description }
                                                    .filter(String::isNotBlank).distinct()
                                                AppListItem(
                                                    title = childNames.joinToString(" · "),
                                                    subtitle = (childDescriptions + childUrl).joinToString("\n"),
                                                    leadingContent = { AppCheckbox(checked = selected, onCheckedChange = null) },
                                                    selected = selected,
                                                    modifier = Modifier.padding(start = 18.dp),
                                                    onClick = { toggleUrl(childUrl) }
                                                )
                                            }
                                    }
                                } else {
                                    val selected = draftUrls.any { it.equals(url, ignoreCase = true) }
                                    AppListItem(
                                        title = entry.item.name.ifBlank { url },
                                        subtitle = buildCatalogSubtitle(entry),
                                        leadingContent = { AppCheckbox(checked = selected, onCheckedChange = null) },
                                        selected = selected,
                                        onClick = { toggleUrl(url) }
                                    )
                                }
                            }
                        }
                    }
                    repositories.filter { !it.error.isNullOrBlank() }.forEach { repository ->
                        Text(
                            text = "${repository.name}: ${repository.error}",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            },
            confirmButton = {
                AppButton(
                    onClick = {
                        onSelectionChange(draftUrls.distinctBy { it.trim().lowercase(Locale.ROOT) })
                        showCatalog = false
                    }
                ) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = {
                AppTextButton(onClick = { showCatalog = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

@Composable
private fun buildCatalogSubtitle(entry: CatalogEntry): String = buildString {
    if (entry.item.description.isNotBlank()) append(entry.item.description)
    if (entry.source.isNotBlank()) {
        if (isNotEmpty()) append(" · ")
        append(entry.source)
    }
    if (isNotEmpty()) append("\n")
    append(entry.item.repoUrl)
}

private data class CatalogEntry(
    val item: BuildModuleCatalogItem,
    val source: String
)
