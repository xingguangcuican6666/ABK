package com.abk.kernel.ui.screens

import com.abk.kernel.ui.components.rememberBackPreview
import com.abk.kernel.ui.components.rememberSectionMotion
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Surface
import androidx.compose.material3.FilterChip
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.abk.kernel.ui.components.AppTopBar
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import java.util.Locale

internal fun groupModuleSetChildrenByRepository(
    children: List<BuildModuleCatalogChild>
): List<List<BuildModuleCatalogChild>> = children
    .groupBy { it.repoUrl.trim().trimEnd('/').lowercase(Locale.ROOT) }
    .values
    .toList()

@Composable
internal fun BuildModuleCatalogPicker(
    pagePadding: PaddingValues?,
    selectedUrls: List<String>,
    repositories: List<BuildModuleCatalogRepository>,
    refreshingRepositoryIds: Set<String>,
    onSelectionChange: (List<String>) -> Unit,
    onAddRepository: (String) -> Unit,
    onRefreshRepository: (String) -> Unit,
    onRefreshAll: () -> Unit,
    onDeleteRepository: (String) -> Unit,
    onLoadModuleSetChildren: suspend (String) -> Result<List<BuildModuleCatalogChild>>,
    dependencies: @Composable (String) -> Unit = {}
) {
    var showCatalog by rememberSaveable { mutableStateOf(false) }
    var custom by rememberSaveable { mutableStateOf(false) }
    val catalogEntries = remember(repositories) {
        repositories.flatMap { repository ->
            repository.modules.map { item -> CatalogEntry(item, repository.name.ifBlank { repository.url }) }
        }.distinctBy { it.item.repoUrl.trim().lowercase(Locale.ROOT) }
            .sortedBy { it.item.name.lowercase(Locale.ROOT) }
    }
    val names = remember(catalogEntries) {
        buildMap {
            catalogEntries.forEach { entry ->
                entry.item.children.forEach { put(it.repoUrl.moduleKey(), it.name) }
                put(entry.item.repoUrl.moduleKey(), entry.item.name)
            }
        }
    }
    fun name(url: String) = names[url.moduleKey()]?.takeIf { it.isNotBlank() }
        ?: url.trimEnd('/').substringAfterLast('/').removeSuffix(".git")
    var draft by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val standalone = pagePadding != null
    val selection = if (standalone || !showCatalog) selectedUrls else draft
    fun change(urls: List<String>) {
        val unique = uniqueModuleUrls(urls)
        if (standalone || !showCatalog) onSelectionChange(unique) else draft = unique
    }
    if (!standalone) {
        selectedUrls.forEach { url ->
            AppListItem(
                title = name(url),
                subtitle = url.removePrefix("https://github.com/"),
                leadingIcon = Icons.Default.Extension,
                trailingContent = {
                    AppIconButton(onClick = { change(selectedUrls - url) }) {
                        Icon(Icons.Default.Delete, stringResource(R.string.build_remove))
                    }
                }
            )
            dependencies(url)
        }
        AppOutlinedButton(onClick = {
            draft = selectedUrls
            showCatalog = true
        }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.build_external_modules_add))
        }
        AppTextButton(onClick = { custom = true }) {
            Text(stringResource(R.string.build_external_modules_custom))
        }
    }

    if (standalone || showCatalog) {
        var settings by rememberSaveable { mutableStateOf(false) }
        var setUrl by rememberSaveable { mutableStateOf<String?>(null) }
        val currentSet = catalogEntries.find { it.item.repoUrl == setUrl }
        fun back() {
            when {
                settings -> settings = false
                setUrl != null -> setUrl = null
                else -> showCatalog = false
            }
        }
        val subpage = settings || currentSet != null
        val content: @Composable () -> Unit = {
            val preview = rememberBackPreview(subpage && !custom) { back() }
            val motion = rememberSectionMotion(settings to setUrl, subpage)
            Column(Modifier.fillMaxSize().then(preview).then(motion).imePadding().padding(bottom = pagePadding?.calculateBottomPadding() ?: 0.dp)) {
                AppTopBar(
                    title = when {
                        settings -> stringResource(R.string.build_external_modules_manage_catalogs)
                        currentSet != null -> currentSet.item.name
                        else -> stringResource(R.string.build_external_modules_title)
                    },
                    navigationIcon = if (standalone && !subpage) null else ({
                        AppIconButton(onClick = ::back) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                        }
                    }),
                    actions = {
                        if (currentSet == null) {
                            AppIconButton(onClick = onRefreshAll, enabled = refreshingRepositoryIds.isEmpty()) {
                                if (refreshingRepositoryIds.isNotEmpty()) AppSpinner(Modifier.size(18.dp))
                                else Icon(Icons.Default.Refresh, stringResource(R.string.build_external_modules_refresh))
                            }
                            if (!settings) AppIconButton(onClick = { settings = true }) {
                                Icon(Icons.Default.Settings, stringResource(R.string.build_external_modules_manage_catalogs))
                            }
                        }
                    }
                )
                Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                    if (settings) {
                        CatalogSources(repositories, refreshingRepositoryIds, onAddRepository, onRefreshRepository, onDeleteRepository)
                    } else {
                        CatalogList(catalogEntries, currentSet, selection, ::name, ::change,
                            { setUrl = it }, onLoadModuleSetChildren)
                    }
                }
                if (!subpage) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        AppTextButton(onClick = { custom = true }) {
                            Text(stringResource(R.string.build_external_modules_custom))
                        }
                        if (!standalone) AppButton(onClick = {
                            onSelectionChange(draft)
                            showCatalog = false
                        }) { Text(stringResource(R.string.confirm)) }
                    }
                }
            }
        }
        if (standalone) content() else Dialog(
            onDismissRequest = ::back,
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(Modifier.navigationBarsPadding()) { content() }
            }
        }
    }
    if (custom) {
        var input by rememberSaveable { mutableStateOf("") }
        AppDialog(
            onDismissRequest = { custom = false },
            title = { Text(stringResource(R.string.build_external_modules_custom)) },
            text = {
                OutlinedTextField(value = input, onValueChange = { input = it }, minLines = 3, maxLines = 7,
                    placeholder = { Text(stringResource(R.string.build_external_modules_hint)) },
                    colors = appFieldColors())
            },
            confirmButton = {
                AppButton(onClick = {
                    change(selection + input.lines())
                    custom = false
                }, enabled = input.isNotBlank()) { Text(stringResource(R.string.add)) }
            },
            dismissButton = {
                AppTextButton(onClick = { custom = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

internal fun uniqueModuleUrls(urls: List<String>) =
    urls.map(String::trim).filter(String::isNotEmpty).distinctBy { it.moduleKey() }

private fun String.moduleKey() = trim().trimEnd('/').lowercase(Locale.ROOT)

private data class CatalogEntry(val item: BuildModuleCatalogItem, val source: String)

@Composable
private fun CatalogSources(
    repositories: List<BuildModuleCatalogRepository>,
    refreshingRepositoryIds: Set<String>,
    onAddRepository: (String) -> Unit,
    onRefreshRepository: (String) -> Unit,
    onDeleteRepository: (String) -> Unit
) {
    var repositoryUrl by rememberSaveable { mutableStateOf("") }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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

@Composable
private fun CatalogList(
    entries: List<CatalogEntry>,
    currentSet: CatalogEntry?,
    selection: List<String>,
    name: (String) -> String,
    change: (List<String>) -> Unit,
    openSet: (String) -> Unit,
    loadChildren: suspend (String) -> Result<List<BuildModuleCatalogChild>>
) {
    var query by rememberSaveable { mutableStateOf("") }
    var childQuery by rememberSaveable(currentSet?.item?.repoUrl) { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(0) }
    val selected = selection.map { it.moduleKey() }.toSet()
    val search = if (currentSet == null) query else childQuery
    fun matches(text: String) = text.contains(search.trim(), ignoreCase = true)
    fun toggle(url: String) {
        change(if (url.moduleKey() in selected) selection.filterNot { it.moduleKey() == url.moduleKey() }
            else selection + url)
    }
    OutlinedTextField(
        value = search,
        onValueChange = { if (currentSet == null) query = it else childQuery = it },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = appFieldColors(),
        singleLine = true,
        label = { Text(stringResource(R.string.module_repo_search)) }
    )
    if (currentSet != null) {
        var children by remember(currentSet) { mutableStateOf(currentSet.item.children) }
        var loading by remember(currentSet) { mutableStateOf(children.isEmpty()) }
        var error by remember(currentSet) { mutableStateOf<String?>(null) }
        LaunchedEffect(currentSet) {
            if (children.isEmpty()) {
                when (val result = loadChildren(currentSet.item.repoUrl)) {
                    is Result.Success -> children = result.data
                    is Result.Error -> error = result.message
                    Result.Loading -> Unit
                }
                loading = false
            }
        }
        val groups = remember(children) { groupModuleSetChildrenByRepository(children) }
        val visible = groups.mapNotNull { group ->
            val rows = group.filter { matches("${it.name} ${it.description} ${it.repoUrl}") }
            if (rows.isEmpty()) null else group to rows
        }
        val urls = visible.map { it.first.first().repoUrl }
        val keys = urls.map { it.moduleKey() }.toSet()
        val count = visible.sumOf { (group, _) ->
            if (group.first().repoUrl.moduleKey() in selected) group.size else 0
        }
        val total = visible.sumOf { it.first.size }
        when {
            loading -> AppSpinner(Modifier.padding(16.dp).size(24.dp))
            error != null -> Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
            children.isEmpty() -> Text(stringResource(R.string.build_external_modules_no_set_children))
            visible.isEmpty() -> Text(stringResource(R.string.build_external_modules_empty))
            else -> {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.build_external_modules_set_count, count, total), Modifier.weight(1f))
                    val all = count == total
                    AppTextButton(onClick = {
                        change(if (all) selection.filterNot { it.moduleKey() in keys } else selection + urls.filterNot { it.moduleKey() in selected })
                    }) {
                        Text(stringResource(if (all) R.string.build_external_modules_deselect_all
                            else R.string.build_external_modules_select_all))
                    }
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    visible.forEach { (group, rows) ->
                        val url = group.first().repoUrl
                        val key = url.moduleKey()
                        if (group.size == 1) {
                            val child = group.single()
                            item(key = key) {
                                ModuleChoice(child.name.ifBlank { name(url) }, child.description.ifBlank { url },
                                    key in selected) { toggle(url) }
                            }
                        } else {
                            item(key = key) {
                                ModuleChoice(name(url), stringResource(R.string.module_set_linked, group.size),
                                    key in selected) { toggle(url) }
                            }
                            items(rows, key = { child -> "$key#${child.id.ifBlank { child.name }}" }) { child ->
                                AppListItem(
                                    title = child.name.ifBlank { child.id },
                                    subtitle = child.description,
                                    leadingIcon = Icons.Default.Extension
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(stringResource(R.string.build_external_modules_all),
            stringResource(R.string.build_external_modules_selected, selected.size),
            stringResource(R.string.build_external_modules_sets)).forEachIndexed { index, label ->
            FilterChip(selected = filter == index, onClick = { filter = index }, label = { Text(label) })
        }
    }
    val filtered = entries.filter { (item, source) ->
        (filter != 2 || item.kind == BUILD_MODULE_CATALOG_KIND_MODULE_SET) &&
            matches("${item.name} ${item.author} ${item.description} ${item.repoUrl} $source")
    }
    val chosen = selection.filter { matches("${name(it)} $it") }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
        if (filter == 1) {
            if (chosen.isEmpty()) item { Text(stringResource(R.string.build_external_modules_empty)) }
            items(chosen, key = { it }) { url ->
                ModuleChoice(name(url), url, true) { toggle(url) }
            }
        } else {
            if (filtered.isEmpty()) item {
                Text(stringResource(if (entries.isEmpty()) R.string.build_external_modules_catalog_empty
                    else R.string.build_external_modules_empty))
            }
            items(filtered, key = { it.item.repoUrl }) { (item, source) ->
                val title = item.name.ifBlank { name(item.repoUrl) }
                val subtitle = listOf(item.author, item.version, source).filter(String::isNotBlank)
                    .joinToString(" · ") + if (item.description.isBlank()) "" else "\n" + item.description
                if (item.kind == BUILD_MODULE_CATALOG_KIND_MODULE_SET) {
                    val keys = item.children.map { it.repoUrl.moduleKey() }
                    val count = keys.count { it in selected }
                    val label = if (keys.isEmpty()) stringResource(R.string.build_external_modules_sets)
                        else stringResource(R.string.build_external_modules_set_count, count, keys.size)
                    AppListItem(title = title, subtitle = "$label · $subtitle",
                        leadingIcon = Icons.Default.Extension,
                        trailingContent = { Icon(Icons.Default.ChevronRight, null) },
                        onClick = { openSet(item.repoUrl) })
                } else {
                    ModuleChoice(title, subtitle, item.repoUrl.moduleKey() in selected) { toggle(item.repoUrl) }
                }
            }
        }
    }
}

@Composable
private fun ModuleChoice(title: String, subtitle: String, checked: Boolean, toggle: () -> Unit) {
    AppListItem(
        title = title,
        subtitle = subtitle,
        leadingContent = { AppCheckbox(checked = checked, onCheckedChange = null) },
        selected = checked,
        onClick = toggle
    )
}
