package yy.daniel.yyplayerforandroid.ui

import androidx.compose.foundation.background
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.menu.WindowIconDropdownMenu
import top.yukonga.miuix.kmp.theme.MiuixTheme
import yy.daniel.yyplayerforandroid.playback.*

internal enum class MusicBatchAction { PLAY, FAVORITE, UNFAVORITE, REMOVE }

/**
 * Multi-select state shared by the hoisted header action and one library page.
 *
 * The header sits above the pager, so the exit-management action and the page content must read the
 * same state; keeping it here avoids duplicating a second source of truth in [YYPlayerApp].
 */
@Stable
internal class LibraryPageController {
    var managing by mutableStateOf(false)
        internal set
    var selectedKeys by mutableStateOf<List<String>>(emptyList())
        internal set
    var confirmRemove by mutableStateOf(false)
        internal set

    fun start(item: LocalMedia) { managing = true; selectedKeys = listOf(item.identity) }
    fun toggle(item: LocalMedia) {
        selectedKeys = if (item.identity in selectedKeys) selectedKeys - item.identity else selectedKeys + item.identity
    }
    internal fun add(keys: List<String>) { selectedKeys = (selectedKeys + keys).distinct() }
    internal fun retain(available: List<LocalMedia>) { selectedKeys = selectedKeys.filter { key -> available.any { it.identity == key } } }
    fun finish() { managing = false; selectedKeys = emptyList(); confirmRemove = false }

    companion object {
        val Saver: Saver<LibraryPageController, Any> = listSaver(
            save = { listOf(it.managing, it.selectedKeys, it.confirmRemove) },
            restore = { saved ->
                @Suppress("UNCHECKED_CAST")
                val keys = saved[1] as List<String>
                LibraryPageController().apply {
                    managing = saved[0] as Boolean; selectedKeys = keys; confirmRemove = saved[2] as Boolean
                }
            })
    }
}

@Composable
internal fun rememberLibraryPageController(): LibraryPageController =
    rememberSaveable(saver = LibraryPageController.Saver) { LibraryPageController() }

internal val LocalLibraryTabState = staticCompositionLocalOf<TopAppBarState?> { null }

/** Slide the full-size row behind the title and release its visible height to the list. */
@Composable
internal fun LibraryTabStrip(state: TopAppBarState?, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.clipToBounds().layout { measurable, constraints ->
        val row = measurable.measure(constraints)
        val visible = (row.height * (1f - (state?.collapsedFraction ?: 0f))).roundToInt()
        layout(row.width, visible) { if (visible > 0) row.placeRelative(0, visible - row.height) }
    }) { content() }
}

@Composable
internal fun LibraryTabs(selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    HyperTabs(listOf("音乐", "视频"), selected, onSelect,
        modifier.fillMaxWidth().testTag("library-tabs").padding(horizontal = PageGutter, vertical = 8.dp), heavy = true)
}

/** Header actions of the active library page; the caller draws them inside the shared top bar. */
@Composable
internal fun LibraryHeaderActions(isMusic: Boolean, managing: Boolean, onSearch: () -> Unit,
    onOnline: (() -> Unit)?, onSettings: (() -> Unit)?, onImport: () -> Unit, onExitManagement: () -> Unit) {
    // Both paged titles must see the same available width. Otherwise the RC top bar can
    // re-center its collapsed title when the music-only action disappears.
    if (!isMusic && onOnline != null) Spacer(Modifier.width(48.dp))
    HyperIconButton(PlayerIcons.Search, "搜索本地媒体", onSearch)
    if (isMusic && onOnline != null) HyperIconButton(PlayerIcons.Online, "在线搜索", onOnline)
    if (onSettings != null) HyperIconButton(PlayerIcons.Tune, "设置", onSettings)
    if (managing) HyperIconButton(PlayerIcons.Close, "退出多选", onExitManagement)
    else HyperIconButton(PlayerIcons.Add, if (isMusic) "添加音乐" else "添加视频", onImport)
    Spacer(Modifier.width(10.dp))
}

/** Scrolling body of one library page; the title, tabs and actions live in the shared header. */
@Composable
internal fun LibraryContent(kind: MediaKind, controller: LibraryPageController, listState: LazyListState,
    gridState: LazyGridState, padding: PaddingValues, media: List<LocalMedia>, snapshot: PlaybackSnapshot,
    favorites: Set<String>, loading: Boolean, searching: Boolean, query: String, onQuery: (String) -> Unit,
    onCloseSearch: () -> Unit, onImport: () -> Unit, onPlay: (LocalMedia) -> Unit, onFavorite: (LocalMedia) -> Unit,
    onRemove: (LocalMedia) -> Unit, bottomSpace: Dp,
    onBatch: (List<LocalMedia>, MusicBatchAction) -> Unit = { _, _ -> }, isActive: Boolean = true,
    collections: MusicCollectionRepository? = null,
    onPlayQueue: (List<LocalMedia>, Int) -> Unit = { items, index -> items.getOrNull(index)?.let(onPlay) },
    onEnqueue: (List<LocalMedia>, Boolean) -> Unit = { _, _ -> }) {
    if (kind == MediaKind.AUDIO) {
        MusicLibraryBrowser(media, snapshot, favorites, controller, listState, padding, bottomSpace, loading, searching, query,
            onQuery, onCloseSearch, onImport, onFavorite, onRemove, onBatch, isActive, collections, onPlayQueue, onEnqueue)
        return
    }
    var menuMedia by remember { mutableStateOf<LocalMedia?>(null) }
    var menuVisible by remember { mutableStateOf(false) }
    LaunchedEffect(isActive) { if (!isActive) controller.finish() }
    val filtered = media.filter { listOfNotNull(it.title, it.songTitle, it.artist, it.album).any { text -> text.contains(query, ignoreCase = true) } }
    run {
        LazyVerticalGrid(GridCells.Adaptive(160.dp), Modifier.fillMaxSize(), state = gridState,
            contentPadding = PaddingValues(start = PageGutter, end = PageGutter, top = padding.calculateTopPadding(), bottom = bottomSpace),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            if (searching) item(span = { GridItemSpan(maxLineSpan) }) { SearchInput(query, onQuery, onCloseSearch, Modifier) }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("本地视频", fontSize = 15.sp, color = Muted, modifier = Modifier.weight(1f))
                    Text("${media.size} 项", fontSize = 14.sp, color = Muted)
                }
            }
            if (loading) item(span = { GridItemSpan(maxLineSpan) }) { Text("正在读取媒体…", Modifier.padding(16.dp), color = Muted) }
            if (filtered.isEmpty() && !loading) item(span = { GridItemSpan(maxLineSpan) }) {
                LibraryEmpty(if (query.isNotBlank()) "没有找到相关视频" else "把精彩留在这里", "从设备选择本地视频，随时打开观看", query.isBlank(), onImport)
            }
            items(filtered, key = { it.uri.toString() }) { item -> VideoTile(item, snapshot.current?.uri == item.uri, { onPlay(item) }, { menuMedia = item; menuVisible = true }) }
        }
    }
    val selected = menuMedia
    HyperDialog("媒体选项", { menuVisible = false }, show = menuVisible) {
        if (selected != null) {
        Text(selected.title, Modifier.padding(horizontal = DialogContentInset, vertical = 14.dp), color = Muted, fontSize = 14.sp)
        HyperSettingRow(if (selected.uri.toString() in favorites) "取消收藏" else "收藏", onClick = { onFavorite(selected); menuVisible = false })
        HyperSettingRow("播放", onClick = { onPlay(selected); menuVisible = false })
        HyperSettingRow("从媒体库移除", "不会删除设备中的原文件", onClick = { onRemove(selected); menuVisible = false })
        }
    }
}

@Composable
internal fun CollectionTile(title: String, count: String, icon: ImageVector, color: Color, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    HyperCard(modifier.clip(RoundedCornerShape(24.dp)).clickable(onClick = onClick)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(13.dp), color = color, modifier = Modifier.size(40.dp)) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(24.dp), tint = Color.White) }
            }
            Column(Modifier.padding(start = 14.dp).weight(1f)) {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
                Text(count, color = Muted, fontSize = 13.sp)
            }
            if (selected) Box(Modifier.size(5.dp).background(MiuixTheme.colorScheme.primary, RoundedCornerShape(5.dp)))
        }
    }
}

@Composable
internal fun SongActionsMenu(title: String, actions: List<DropdownItem>) {
    if (glassAvailable) {
        Api33Glass.SongMenu(title, actions)
        return
    }
    WindowIconDropdownMenu(entry = DropdownEntry(actions), backgroundColor = Color.Transparent,
        minHeight = 48.dp, minWidth = 48.dp) {
        Icon(PlayerIcons.More, "$title 的选项", Modifier.size(24.dp))
    }
}

@Composable
internal fun MusicRow(media: LocalMedia, current: Boolean, onClick: () -> Unit,
    onLongClick: () -> Unit, managing: Boolean, selected: Boolean, more: @Composable () -> Unit) {
    val details = rememberMediaDetails(media)
    Row(Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick,
        onLongClickLabel = "多选管理")
        .then(if (managing) Modifier.semantics { this.selected = selected; role = Role.Checkbox } else Modifier)
        .padding(start = 14.dp, end = 6.dp, top = 14.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        MediaArtwork(media, Modifier.size(52.dp), 16.dp)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(details.title ?: media.musicTitle, fontSize = 16.sp, fontWeight = FontWeight.Medium,
                color = if (current) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(5.dp))
            Text(listOf(details.artist ?: media.artist ?: "未知歌手", details.album ?: media.album ?: "未知专辑").joinToString(" · "),
                fontSize = 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text((details.durationMs ?: media.durationMs)?.let(::formatTime) ?: "—:—", fontSize = 12.sp, color = Muted,
            modifier = Modifier.padding(end = 4.dp), maxLines = 1)
        if (managing) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            Checkbox(if (selected) androidx.compose.ui.state.ToggleableState.On else androidx.compose.ui.state.ToggleableState.Off, { onClick() }, Modifier.size(24.dp))
        } else more()
    }
}

@Composable
private fun VideoTile(media: LocalMedia, current: Boolean, onPlay: () -> Unit, onMenu: () -> Unit) {
    val details = rememberMediaDetails(media)
    Column(Modifier.clickable(onClick = onPlay)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.5f)) {
            MediaArtwork(media, Modifier.fillMaxSize(), 22.dp)
            if (details.durationMs != null) Surface(shape = RoundedCornerShape(6.dp), color = Color.Black.copy(alpha = .55f),
                modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp)) { Text(formatTime(details.durationMs), Modifier.padding(horizontal = 6.dp, vertical = 3.dp), fontSize = 11.sp, color = Color.White) }
        }
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(displayTitle(media.title), fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (current) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface)
                Spacer(Modifier.height(3.dp))
                Text(if (details.width != null && details.height != null) "${details.width} × ${details.height}" else "本地视频", fontSize = 12.sp, color = Muted)
            }
            HyperIconButton(PlayerIcons.More, "${media.title} 的选项", onMenu)
        }
    }
}

@Composable
private fun LibraryEmpty(title: String, summary: String, canImport: Boolean, onImport: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 30.dp, vertical = 70.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(PlayerIcons.Add, null, Modifier.size(50.dp), tint = Muted.copy(alpha = .5f))
        Spacer(Modifier.height(20.dp)); Text(title, fontSize = 21.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(10.dp)); Text(summary, color = Muted, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, lineHeight = 21.sp)
        if (canImport) { Spacer(Modifier.height(24.dp)); HyperActionButton("选择文件", onClick = onImport) }
    }
}

@Composable
internal fun SearchInput(query: String, onQuery: (String) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    HyperInput(query, onQuery, "搜索本地媒体", modifier.fillMaxWidth().padding(vertical = 8.dp).focusRequester(focus),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        leading = { Icon(PlayerIcons.Search, null, Modifier.size(22.dp), tint = Muted) },
        trailing = { HyperIconButton(PlayerIcons.Close, "结束搜索", { keyboard?.hide(); onClose() }) })
}
