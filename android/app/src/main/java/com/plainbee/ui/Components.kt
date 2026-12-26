package com.plainbee.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.plainbee.app.AppModel
import com.plainbee.data.NinovaError
import com.plainbee.data.Page
import com.plainbee.data.Site
import kotlinx.coroutines.launch
import java.time.Instant

val LocalApp = staticCompositionLocalOf<AppModel> { error("No app") }

// MARK: Grouped rows

/** The rows of one section. They are composed only when visible. */
class SectionScope {
    class Row(val onClick: (() -> Unit)?, val content: @Composable () -> Unit)

    val rows = mutableListOf<Row>()

    fun row(onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
        rows += Row(onClick, content)
    }
}

fun LazyListScope.section(title: String? = null, footer: String? = null, content: SectionScope.() -> Unit) {
    val rows = SectionScope().apply(content).rows
    item {
        if (title == null) Spacer(Modifier.height(16.dp)) else SectionTitle(title)
    }
    items(rows.size) { index ->
        val row = rows[index]
        val top = if (index == 0) 20.dp else 0.dp
        val bottom = if (index == rows.lastIndex) 20.dp else 0.dp
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(top, top, bottom, bottom))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .then(if (row.onClick != null) Modifier.clickable(onClick = row.onClick) else Modifier),
        ) {
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { row.content() }
                if (row.onClick != null) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.padding(start = 8.dp).size(20.dp), MaterialTheme.colorScheme.outline)
                }
            }
            if (index < rows.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
    if (footer != null) item { Footer(footer) }
}

@Composable
private fun SectionTitle(text: String) = Text(
    text, Modifier.padding(start = 32.dp, end = 32.dp, top = 24.dp, bottom = 8.dp).semantics { heading() },
    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleSmall,
)

@Composable
fun Footer(text: String) = Text(
    text, Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
)

// MARK: Row contents

@Composable
fun Lines(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.spacedBy(4.dp), content = content)

@Composable
fun Headline(text: String) = Text(text, style = MaterialTheme.typography.titleMedium)

@Composable
fun Tinted(text: String) = Text(text, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)

@Composable
fun Secondary(text: String, maxLines: Int = Int.MAX_VALUE) = Text(
    text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
)

@Composable
fun Caption(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) = Text(text, color = color, style = MaterialTheme.typography.bodySmall)

@Composable
fun IconLabel(icon: ImageVector, text: String, tint: Color = MaterialTheme.colorScheme.primary, color: Color = Color.Unspecified) =
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(icon, null, tint = tint)
        Text(text, color = color, style = MaterialTheme.typography.bodyLarge)
    }

/** For a section that has nothing to show. */
@Composable
fun EmptyRow(icon: ImageVector, text: String) =
    MaterialTheme.colorScheme.onSurfaceVariant.let { IconLabel(icon, text, tint = it, color = it) }

@Composable
fun LabeledRow(label: String, value: String, bold: Boolean = false) = LabeledRow({
    Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = if (bold) FontWeight.Bold else null)
}) {
    Text(
        value, color = if (bold) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End,
        style = MaterialTheme.typography.bodyLarge, fontWeight = if (bold) FontWeight.Bold else null,
    )
}

@Composable
fun LabeledRow(label: @Composable () -> Unit, value: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    Box(Modifier.weight(1f)) { label() }
    value()
}

// MARK: Screens

private val titleHeight = 64.dp

/** A titled, scrolling, refreshable list. `placeholder` covers it while there is nothing to display. */
@Composable
fun ListScreen(
    title: String,
    onRefresh: (suspend () -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {},
    top: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    val navigator = LocalApp.current.navigator
    val isRoot = remember { navigator.current.depth == 0 }
    val background = MaterialTheme.colorScheme.background
    val backdrop = rememberBackdrop()
    val insets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    Scaffold(
        topBar = {
            CompositionLocalProvider(LocalBackdrop provides backdrop) {
                Column(Modifier.drawBehind {
                    // Rows disappear before they reach the title, but stay visible through the glass around it.
                    val solid = insets.getTop(this) + titleHeight.toPx() - 8.dp.toPx()
                    val end = size.height + 12.dp.toPx()
                    drawRect(Brush.verticalGradient(0f to background, solid / end to background, 1f to background.copy(alpha = 0f), endY = end), size = Size(size.width, end))
                }.windowInsetsPadding(insets)) {
                    Row(Modifier.fillMaxWidth().height(titleHeight).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        if (!isRoot) GlassButton(navigator::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") }
                        Text(
                            title, Modifier.weight(1f).padding(horizontal = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge,
                            fontWeight = if (isRoot) FontWeight.Bold else null, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        actions()
                    }
                    top?.invoke()
                }
            }
        },
    ) { padding ->
        val header = padding.calculateTopPadding()
        Refreshable(onRefresh, header, Modifier.fillMaxSize().recordedIn(backdrop, background)) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = header, bottom = 24.dp + LocalBottomSpace.current), content = content)
            if (placeholder != null) Box(Modifier.fillMaxSize().padding(top = header).padding(32.dp), Alignment.Center) { placeholder() }
        }
    }
}

/** `header` is the height of what covers the top of the content. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Refreshable(onRefresh: (suspend () -> Unit)?, header: Dp, modifier: Modifier, content: @Composable () -> Unit) {
    if (onRefresh == null) {
        Box(modifier) { content() }
        return
    }
    val scope = rememberCoroutineScope()
    val state = rememberPullToRefreshState()
    var isRefreshing by remember { mutableStateOf(false) }
    PullToRefreshBox(isRefreshing, onRefresh = {
        scope.launch {
            isRefreshing = true
            try { onRefresh() } finally { isRefreshing = false }
        }
    }, modifier, state, indicator = {
        PullToRefreshDefaults.Indicator(state, isRefreshing, Modifier.align(Alignment.TopCenter).padding(top = header))
    }) { content() }
}

/** A list backed by one page, with loading, error, empty and pull-to-refresh states. */
@Composable
fun <T> PageScreen(
    page: Page<T>,
    title: String,
    empty: Pair<ImageVector, String>? = null,
    isEmpty: (T) -> Boolean = { false },
    actions: @Composable RowScope.() -> Unit = {},
    top: (@Composable () -> Unit)? = null,
    content: LazyListScope.(T) -> Unit,
) {
    val app = LocalApp.current
    val resource = remember(page, app.phase) { app.resource(page) }
    LaunchedEffect(resource, app.reloadToken) { resource.load() }
    val snapshot = resource.snapshot
    val placeholder: (@Composable () -> Unit)? = when {
        snapshot == null -> {
            { PagePlaceholder(resource.error, page.site) { resource.load() } }
        }
        empty != null && isEmpty(snapshot.value) -> {
            { Notice(empty.first, empty.second) }
        }
        else -> null
    }
    ListScreen(title, { resource.load() }, actions, top, placeholder) {
        if (snapshot == null) return@ListScreen
        resource.error?.let { staleNotice(it, snapshot.date) }
        if (!isEmpty(snapshot.value)) content(snapshot.value)
    }
}

/** Shown while there is nothing to display yet. */
@Composable
fun PagePlaceholder(error: NinovaError?, site: Site = Site.NINOVA, retry: suspend () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    when (error) {
        null -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator()
            Secondary("Yükleniyor")
        }
        NinovaError.LoginRequired -> Notice(Icons.Outlined.AccountCircle, "Giriş gerekli") {
            Button({ app.requestLogin(site) }) { Text("Giriş yap") }
        }
        else -> Notice(Icons.Outlined.CloudOff, "Yüklenemedi", error.message) {
            OutlinedButton({ scope.launch { retry() } }) { Text("Tekrar dene") }
        }
    }
}

@Composable
fun Notice(icon: ImageVector, title: String, description: String? = null, action: (@Composable () -> Unit)? = null) = Column(
    Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally,
) {
    Icon(icon, null, Modifier.size(48.dp), MaterialTheme.colorScheme.outline)
    Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
    if (description != null) {
        Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    }
    action?.invoke()
}

fun LazyListScope.staleNotice(error: NinovaError, date: Instant) = section {
    row { Warning("Güncellenemedi, son veri: ${date.short()}", error.message) }
}

@Composable
fun Warning(text: String, details: String? = null) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Icon(Icons.Outlined.WarningAmber, null, tint = Color(0xFFE08600))
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text, style = MaterialTheme.typography.bodyMedium)
        if (details != null) Caption(details)
    }
}
