package com.abk.kernel.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathEffect.Companion.cornerPathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abk.kernel.R
import com.abk.kernel.data.model.*
import com.abk.kernel.ui.components.AppSectionCard
import kotlin.math.roundToInt

internal data class GraphContext(
    val modules: List<OverlayModule>, val catalog: List<BuildModuleCatalogItem>, val source: String
)
internal val LocalGraphContext = staticCompositionLocalOf { GraphContext(emptyList(), emptyList(), "") }

internal data class GraphPoint(val module: OverlayModule, val x: Float, val level: Int, val width: Float)
internal data class GraphEdge(val parent: String, val child: String, val dependency: Boolean)
internal data class ModuleGraph(val points: Map<String, GraphPoint>, val edges: List<GraphEdge>, val width: Float)

internal fun GraphContext.graph(config: KernelBuildConfig, inputs: Map<String, String>): ModuleGraph {
    val selected = modules.selectedModules(config, inputs)
    val active = modules.moduleTree(selected).associate { it.module.id to it.module }.toMutableMap()
    val known = active.values.map { it.repository.moduleRepoKey() }.toMutableSet()
    val entries = catalog.associateBy { it.repoUrl.moduleRepoKey() }
    for (url in config.nyasuModules) {
        val key = url.moduleRepoKey()
        if (!known.add(key)) continue
        val item = entries[key]
        val id = "repo:$key"
        active[id] = OverlayModule(id, item?.name.orEmpty().ifBlank { url.trimEnd('/').substringAfterLast('/') },
            "module_picker", emptyList(), emptyList(), emptyList(), emptyList(), url, version = item?.version.orEmpty())
    }
    val edges = active.values.flatMap { m -> m.depends.distinct().map { GraphEdge(m.id, it, true) } }.toMutableList()
    val incoming = edges.groupBy { it.child }
    val roots = active.values.filter { it.id !in incoming }
    val base = roots.singleOrNull { it.kind == "kernel" } ?: OverlayModule(
        ":target", config.buildTarget, "", emptyList(), emptyList(), emptyList(), emptyList(), "", "target")
    active[base.id] = base
    roots.filter { it != base }.forEach { edges.add(GraphEdge(base.id, it.id, false)) }

    // Longest paths keep shared dependencies below all their parents.
    val parents = edges.groupBy { it.child }
    val levels = mutableMapOf<String, Int>()
    fun level(id: String): Int = levels.getOrPut(id) {
        parents[id]?.maxOf { level(it.parent) + 1 } ?: 0
    }
    val points = linkedMapOf<String, GraphPoint>()
    var width = 0f
    for ((depth, row) in active.values.groupBy { level(it.id) }.toSortedMap()) {
        fun center(m: OverlayModule) = parents[m.id]?.map { points.getValue(it.parent).x }?.average()?.toFloat() ?: 0f
        val ordered = row.sortedBy(::center)
        val sizes = ordered.map { (it.name.length * 7f + if (depth == 0) 120f else 26f).coerceIn(74f, 174f) }
        val span = sizes.sum() + 10f * (row.size - 1)
        var left = -span / 2
        ordered.forEachIndexed { i, m ->
            val w = sizes[i]
            val x = if (depth > 1 && row.size == 1) center(m) else left + w / 2
            points[m.id] = GraphPoint(m, x, depth, w)
            width = maxOf(width, 2 * kotlin.math.abs(x) + w)
            left += w + 10f
        }
    }
    return ModuleGraph(points, edges, width + 8f)
}

internal val LocalExpandGraph = staticCompositionLocalOf<((String) -> Unit)?> { null }

@Composable
internal fun ModuleGraphCard(node: FormNode, config: KernelBuildConfig, form: FormSnapshot) {
    val title = node.title.ifBlank { stringResource(R.string.graph_title) }
    val expand = LocalExpandGraph.current
    var reset by remember { mutableIntStateOf(0) }
    AppSectionCard(title = title, icon = Icons.Default.CallSplit, trailingContent = {
        if (node.interactive) Row {
            IconButton(onClick = { reset++ }) {
                Icon(Icons.Default.CenterFocusStrong, stringResource(R.string.graph_center))
            }
            if (expand != null) IconButton(onClick = { expand(title) }) {
                Icon(Icons.Default.Fullscreen, stringResource(R.string.graph_expand))
            }
        }
    }) {
        ModuleGraphView(config, form, node.interactive, reset)
    }
}

@Composable
internal fun ModuleGraphView(config: KernelBuildConfig, form: FormSnapshot, interactive: Boolean,
                            reset: Int, fullscreen: Boolean = false) {
    val context = LocalGraphContext.current
    val graph = remember(context, config, form.inputs) { context.graph(config, form.inputs) }
    val colors = MaterialTheme.colorScheme
    var zoom by remember(graph, reset) { mutableFloatStateOf(1f) }
    var pan by remember(graph, reset) { mutableStateOf(Offset.Zero) }
    var detail by remember(graph) { mutableStateOf<OverlayModule?>(null) }
    val height = graph.points.values.maxOf { it.level } * 70f + 52f
    Column(if (fullscreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth()) {
        val viewport = if (fullscreen) Modifier.fillMaxWidth().weight(1f)
            else Modifier.fillMaxWidth().animateContentSize().height(height.coerceIn(112f, 320f).dp)
        BoxWithConstraints(viewport.clipToBounds()) {
            val density = LocalDensity.current.density
            val fit = minOf(maxWidth.value / graph.width, maxHeight.value / height, if (fullscreen) 1.65f else 1f)
            val scale = fit * zoom
            val transform = rememberTransformableState { factor, delta, _ ->
                val next = (zoom * factor).coerceIn(1f, maxOf(3f, 1.5f / fit))
                val limitX = ((graph.width * fit * next - maxWidth.value) * density / 2).coerceAtLeast(0f)
                val limitY = ((height * fit * next - maxHeight.value) * density / 2).coerceAtLeast(0f)
                val moved = pan * (next / zoom) + delta
                pan = Offset(moved.x.coerceIn(-limitX, limitX), moved.y.coerceIn(-limitY, limitY))
                zoom = next
            }
            val origin = Offset(maxWidth.value * density / 2, maxHeight.value * density / 2) + pan
            Box(Modifier.fillMaxSize().transformable(transform, canPan = { zoom > 1f }, enabled = interactive)) {
                val positions = graph.points.mapValues { (id, point) ->
                    key(id) {
                        val x by animateFloatAsState(point.x * fit, label = "graph-x")
                        val y by animateFloatAsState((point.level * 70 + 26 - height / 2) * fit, label = "graph-y")
                        origin + Offset(x, y) * (density * zoom)
                    }
                }
                Canvas(Modifier.fillMaxSize()) {
                    val rounded = cornerPathEffect(7.dp.toPx())
                    val dash = PathEffect.chainPathEffect(
                        PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx())), rounded)
                    for (edge in graph.edges) {
                        val a = positions.getValue(edge.parent)
                        val b = positions.getValue(edge.child)
                        val mid = (a.y + b.y) / 2
                        val line = Path().apply {
                            moveTo(a.x, a.y)
                            if (a.x != b.x) {
                                lineTo(a.x, mid)
                                lineTo(b.x, mid)
                            }
                            lineTo(b.x, b.y)
                        }
                        drawPath(line, if (edge.dependency) colors.primary else colors.outline.copy(alpha = .65f),
                            style = Stroke(1.5.dp.toPx(), pathEffect = if (edge.dependency) rounded else dash))
                    }
                }
                for ((id, point) in graph.points) key(id) {
                    val m = point.module
                    val pos = positions.getValue(id)
                    val w = point.width * scale
                    val h = 36f * scale
                    val (bg, fg) = when {
                        point.level == 0 -> colors.primary to colors.onPrimary
                        m.repository.isNotEmpty() -> colors.tertiaryContainer to colors.onTertiaryContainer
                        m.kind == "root" -> colors.inverseSurface to colors.inverseOnSurface
                        else -> colors.secondaryContainer to colors.onSecondaryContainer
                    }
                    Row(Modifier.offset { IntOffset((pos.x - w * density / 2).roundToInt(), (pos.y - h * density / 2).roundToInt()) }
                        .requiredSize(w.dp, h.dp).clip(CircleShape).background(bg)
                        .clickable(enabled = interactive) { detail = m }.padding(horizontal = (6 * scale).dp),
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        if (point.level == 0) {
                            Icon(Icons.Default.Memory, null, Modifier.size((16 * scale).dp), tint = fg)
                            Spacer(Modifier.width((5 * scale).dp))
                        }
                        val label = if (m.kind == "kernel") m.name + " · " + stringResource(R.string.graph_kernel) else m.name
                        Text(label, style = MaterialTheme.typography.labelLarge.copy(fontSize = (13 * scale).sp,
                            lineHeight = (16 * scale).sp), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Text(stringResource(R.string.graph_legend), style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
    }
    detail?.let { module ->
        val unknown = stringResource(R.string.graph_unspecified)
        val parents = graph.edges.filter { it.dependency && it.child == module.id }.map { it.parent }
        fun names(ids: List<String>) = ids.joinToString(" · ") { graph.points.getValue(it).module.name }
        AlertDialog(onDismissRequest = { detail = null }, title = { Text(module.name) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(when {
                    module.repository.isNotBlank() -> R.string.graph_external
                    module.kind == "kernel" -> R.string.graph_kernel
                    module.kind == "target" -> R.string.graph_target
                    else -> R.string.graph_builtin
                }), color = colors.primary)
                Text(stringResource(R.string.status_version, module.version.ifBlank { unknown }))
                Text(module.repository.ifBlank { context.source })
                if (parents.isNotEmpty()) Text(stringResource(R.string.graph_parents) + " · " + names(parents))
                if (module.depends.isNotEmpty()) Text(stringResource(R.string.build_modules_dependency) + " · " + names(module.depends))
                Text(stringResource(R.string.graph_compatibility) + " · " +
                    (module.targets + module.roots + module.kernels).joinToString(" · ").ifBlank { unknown })
            }
        }, confirmButton = { TextButton(onClick = { detail = null }) { Text(stringResource(R.string.confirm)) } })
    }
}
