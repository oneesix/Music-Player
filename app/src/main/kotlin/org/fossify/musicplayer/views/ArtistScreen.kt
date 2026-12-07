package org.fossify.musicplayer.views

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.graphics.drawable.toBitmap
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import com.bumptech.glide.load.resource.bitmap.RoundedCorners
import com.bumptech.glide.request.RequestOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.fossify.commons.extensions.getFormattedDuration
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.musicplayer.R
import org.fossify.musicplayer.extensions.audioHelper
import org.fossify.musicplayer.extensions.getAlbumCoverArt
import org.fossify.musicplayer.extensions.getBiggerPlaceholder
import org.fossify.musicplayer.extensions.getSmallPlaceholder
import org.fossify.musicplayer.extensions.getTrackCoverArt
import org.fossify.musicplayer.helpers.ArtistPageStyle
import org.fossify.musicplayer.helpers.rememberAppFontFamily
import org.fossify.musicplayer.models.Album
import org.fossify.musicplayer.models.AlbumHeader
import org.fossify.musicplayer.models.Track
import kotlin.coroutines.resume

/** One line of the artist page: a heading, an album or a track. */
sealed class ArtistItem {
    class Header(val header: AlbumHeader) : ArtistItem()
    class Section(val title: String) : ArtistItem()
    class AlbumEntry(val album: Album) : ArtistItem()
    class TrackEntry(val track: Track) : ArtistItem()

    /** A row of a main tab list (an artist or a genre). */
    class Entity(
        val key: String,
        val title: String,
        val subtitle: String,
        val bigPlaceholder: Boolean,
        val payload: Any,
        val loadArt: ((Context, (Any?) -> Unit) -> Unit)? = null,
    ) : ArtistItem()

    /** Key used for the selection. Headings can not be selected. */
    fun selectionKey(): String? = when (this) {
        is Header -> null
        is Section -> null
        is Entity -> key
        is AlbumEntry -> "a${album.id}"
        is TrackEntry -> "t${track.mediaStoreId}"
    }
}

/** Everything the artist page shows. The page view fills it, the screen only reads it. */
class ArtistUiState {
    var items by mutableStateOf<List<ArtistItem>>(emptyList())
    var selected by mutableStateOf<Set<String>>(emptySet())
    var textColor by mutableIntStateOf(0xFF808080.toInt())
    var primaryColor by mutableIntStateOf(0xFF808080.toInt())
    var useSecondTextColor by mutableStateOf(false)
    var secondTextColor by mutableIntStateOf(0xFF808080.toInt())
    var topInset by mutableIntStateOf(0)
    var bottomInset by mutableIntStateOf(0)
    var animateEntrance by mutableStateOf(false)
    var style by mutableStateOf(ArtistPageStyle.DEFAULT)

    // Used by the track pages (album, playlist, folder, genre).
    var query by mutableStateOf("")
    var trackNumbers by mutableStateOf(false)
    var fullTrackInfo by mutableStateOf(false)
    var reorderable by mutableStateOf(false)
    var keyed = false
    var emptyMessage by mutableStateOf<String?>(null)
    var actionText by mutableStateOf<String?>(null)
    var onAction: () -> Unit = {}
    var onMove: (Int, Int) -> Unit = { _, _ -> }
    var onMoveEnd: () -> Unit = {}
    var bubble: ((ArtistItem) -> String)? = null
}

/** The row that is being dragged to a new place, and how far it is from where it was dropped last. */
class DragState {
    var key by mutableStateOf<Any?>(null)
    var offset by mutableFloatStateOf(0f)
}

private fun trackKeyOf(track: Track) = "t${track.id}_${track.mediaStoreId}"

private fun ArtistItem.stableKey(): Any = when (this) {
    is ArtistItem.Header -> "header"
    is ArtistItem.Section -> "s_$title"
    is ArtistItem.AlbumEntry -> "a${album.id}"
    is ArtistItem.TrackEntry -> trackKeyOf(track)
    is ArtistItem.Entity -> key
}

private fun ArtistUiState.bubbleFor(index: Int): String {
    val item = items.getOrNull(index) ?: return ""
    bubble?.let { return it(item) }
    return when (item) {
        is ArtistItem.Header -> item.header.title
        is ArtistItem.Section -> item.title
        is ArtistItem.AlbumEntry -> item.album.title
        is ArtistItem.TrackEntry -> item.track.title
        is ArtistItem.Entity -> item.title
    }
}

private val EnterEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

@Composable
fun ArtistScreen(
    ui: ArtistUiState,
    onClick: (ArtistItem) -> Unit,
    onLongClick: (ArtistItem) -> Unit,
) {
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    val drag = remember { DragState() }
    val topPadding = with(density) { ui.topInset.toDp() }
    val bottomPadding = with(density) { ui.bottomInset.toDp() }
    val keyFunction: ((Int, ArtistItem) -> Any)? = if (ui.keyed) ({ _, item -> item.stableKey() }) else null
    val showHandles = ui.reorderable && ui.selected.isNotEmpty()

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding)
        ) {
            itemsIndexed(ui.items, key = keyFunction) { index, item ->
                val selected = item.selectionKey()?.let { ui.selected.contains(it) } == true
                when (item) {
                    is ArtistItem.Header -> HeaderRow(item.header, index, ui)
                    is ArtistItem.Section -> SectionRow(item, index, ui)
                    is ArtistItem.Entity -> EntityRow(item, index, ui, selected, { onClick(item) }, { onLongClick(item) })
                    is ArtistItem.AlbumEntry -> AlbumEntryRow(item.album, index, ui, selected, { onClick(item) }, { onLongClick(item) })
                    is ArtistItem.TrackEntry -> TrackEntryRow(
                        track = item.track,
                        index = index,
                        ui = ui,
                        selected = selected,
                        showHandle = showHandles,
                        drag = drag,
                        listState = listState,
                        onClick = { onClick(item) },
                        onLongClick = { onLongClick(item) }
                    )
                }
            }
        }

        EmptyMessage(ui, topPadding)

        AlbumsFastScroller(listState, ui.items.size, ui.primaryColor, topPadding, bottomPadding) { index ->
            ui.bubbleFor(index)
        }
    }
}

@Composable
private fun EmptyMessage(ui: ArtistUiState, topPadding: Dp) {
    val message = ui.emptyMessage ?: return
    val activityMargin = dimensionResource(org.fossify.commons.R.dimen.activity_margin)
    val size = dimenSp(org.fossify.commons.R.dimen.bigger_text_size)
    val appFont = rememberAppFontFamily()
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = topPadding)
            .padding(activityMargin),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        BasicText(
            text = message,
            style = TextStyle(
                fontFamily = appFont,
                color = Color(ui.textColor).copy(alpha = 0.8f),
                fontSize = size,
                fontStyle = FontStyle.Italic,
                textAlign = TextAlign.Center
            )
        )

        val action = ui.actionText
        if (action != null) {
            BasicText(
                text = action,
                modifier = Modifier
                    .clickable { ui.onAction() }
                    .padding(activityMargin),
                style = TextStyle(
                    fontFamily = appFont,
                    color = Color(ui.primaryColor),
                    fontSize = size,
                    textDecoration = TextDecoration.Underline
                )
            )
        }
    }
}

@Composable
private fun dimenSp(id: Int): TextUnit {
    val context = LocalContext.current
    val density = LocalDensity.current
    return with(density) { context.resources.getDimension(id).toSp() }
}

private fun secondColor(ui: ArtistUiState, fade: Float): Color {
    return if (ui.useSecondTextColor) Color(ui.secondTextColor) else Color(ui.textColor).copy(alpha = fade)
}

/** Goes from 0 to 1 once when the row first appears while the page loads. Later it is 1 at once. */
@Composable
private fun rememberEntrance(ui: ArtistUiState, index: Int): State<Float> {
    val style = ui.style
    val animate = remember { ui.animateEntrance && style.animate }
    val entrance = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (animate) {
            delay(index.coerceAtMost(10) * style.staggerMs.toLong())
            entrance.animateTo(1f, spring(dampingRatio = style.entranceDamping, stiffness = style.entranceStiffness))
        }
    }
    return entrance.asState()
}

@Composable
private fun SectionRow(item: ArtistItem.Section, index: Int, ui: ArtistUiState) {
    val entrance = rememberEntrance(ui, index)
    val rise = ui.style.riseDp
    BasicText(
        text = item.title,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = entrance.value.coerceIn(0f, 1f)
                translationY = (1f - entrance.value) * rise.dp.toPx()
            }
            .padding(dimensionResource(org.fossify.commons.R.dimen.activity_margin)),
        style = TextStyle(
            fontFamily = rememberAppFontFamily(),
            color = Color(ui.textColor),
            fontSize = dimenSp(org.fossify.commons.R.dimen.bigger_text_size)
        )
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RowFrame(
    ui: ArtistUiState,
    index: Int,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    dragging: Boolean = false,
    dragOffset: () -> Float = { 0f },
    content: @Composable () -> Unit,
) {
    val style = ui.style
    val entrance = rememberEntrance(ui, index)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        if (pressed && style.press) style.pressScale else 1f,
        spring(dampingRatio = style.pressDamping, stiffness = style.pressStiffness),
        label = "artist_row_press"
    )
    val tinyMargin = dimensionResource(org.fossify.commons.R.dimen.tiny_margin)
    val primary = Color(ui.primaryColor)

    Box(
        Modifier
            .fillMaxWidth()
            .zIndex(if (dragging) 1f else 0f)
            .graphicsLayer {
                val e = entrance.value
                val s = pressScale
                alpha = e.coerceIn(0f, 1f)
                translationY = (1f - e) * style.riseDp.dp.toPx() + dragOffset()
                scaleX = s
                scaleY = s
            }
            .padding(bottom = tinyMargin)
            .background(if (selected) primary.copy(alpha = 0.25f) else Color.Transparent)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        content()
    }
}

@Composable
private fun AlbumEntryRow(
    album: Album,
    index: Int,
    ui: ArtistUiState,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val context = LocalContext.current
    val margin = dimensionResource(org.fossify.commons.R.dimen.normal_margin)
    val activityMargin = dimensionResource(org.fossify.commons.R.dimen.activity_margin)
    val imageSize = dimensionResource(R.dimen.artist_image_size)
    val titleSize = dimenSp(org.fossify.commons.R.dimen.bigger_text_size)
    val infoSize = dimenSp(org.fossify.commons.R.dimen.normal_text_size)
    val appFont = rememberAppFontFamily()
    val tracks = context.resources.getQuantityString(R.plurals.tracks_plural, album.trackCnt, album.trackCnt)

    RowFrame(ui, index, selected, onClick, onLongClick) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(margin)
        ) {
            ArtistCover(album.id, imageSize, ui, true) { ctx, callback -> ctx.getAlbumCoverArt(album, callback) }
            Column(
                Modifier
                    .weight(1f)
                    .height(imageSize)
                    .padding(start = activityMargin),
                verticalArrangement = Arrangement.Center
            ) {
                BasicText(
                    text = album.title,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = appFont, color = Color(ui.textColor), fontSize = titleSize)
                )
                BasicText(
                    text = tracks,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = appFont, color = secondColor(ui, 0.8f), fontSize = infoSize)
                )
            }
        }
    }
}

@Composable
private fun EntityRow(
    item: ArtistItem.Entity,
    index: Int,
    ui: ArtistUiState,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val margin = dimensionResource(org.fossify.commons.R.dimen.normal_margin)
    val activityMargin = dimensionResource(org.fossify.commons.R.dimen.activity_margin)
    val imageSize = dimensionResource(R.dimen.artist_image_size)
    val titleSize = dimenSp(org.fossify.commons.R.dimen.bigger_text_size)
    val infoSize = dimenSp(org.fossify.commons.R.dimen.normal_text_size)
    val appFont = rememberAppFontFamily()
    val primary = Color(ui.primaryColor)
    val query = ui.query
    val title = remember(item.title, query, ui.primaryColor) { highlightText(item.title, query, primary) }
    val loadArt = item.loadArt
    val hasCover = loadArt != null

    RowFrame(ui, index, selected, onClick, onLongClick) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(
                    start = margin,
                    top = if (hasCover) margin else activityMargin,
                    end = if (hasCover) margin else activityMargin,
                    bottom = if (hasCover) margin else activityMargin
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (loadArt != null) {
                ArtistCover(item.key, imageSize, ui, item.bigPlaceholder, loadArt)
            }
            Column(
                (if (hasCover) Modifier.weight(1f).height(imageSize) else Modifier.weight(1f))
                    .padding(start = if (hasCover) activityMargin else margin),
                verticalArrangement = Arrangement.Center
            ) {
                BasicText(
                    text = title,
                    maxLines = if (hasCover) 3 else 2,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = appFont, color = Color(ui.textColor), fontSize = titleSize)
                )
                BasicText(
                    text = item.subtitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = appFont, color = secondColor(ui, 0.8f), fontSize = infoSize)
                )
            }
        }
    }
}

private fun highlightText(text: String, query: String, color: Color): AnnotatedString = buildAnnotatedString {
    val start = if (query.isEmpty()) -1 else text.indexOf(query, ignoreCase = true)
    if (start < 0) {
        append(text)
    } else {
        append(text.substring(0, start))
        withStyle(SpanStyle(color = color)) {
            append(text.substring(start, start + query.length))
        }
        append(text.substring(start + query.length))
    }
}

@Composable
private fun TrackEntryRow(
    track: Track,
    index: Int,
    ui: ArtistUiState,
    selected: Boolean,
    showHandle: Boolean,
    drag: DragState,
    listState: LazyListState,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val context = LocalContext.current
    val margin = dimensionResource(org.fossify.commons.R.dimen.normal_margin)
    val activityMargin = dimensionResource(org.fossify.commons.R.dimen.activity_margin)
    val imageSize = dimensionResource(R.dimen.song_image_size)
    val titleSize = dimenSp(org.fossify.commons.R.dimen.bigger_text_size)
    val infoSize = dimenSp(org.fossify.commons.R.dimen.normal_text_size)
    val appFont = rememberAppFontFamily()
    val textColor = Color(ui.textColor)
    val primary = Color(ui.primaryColor)
    val trackKey = trackKeyOf(track)
    val query = ui.query
    val title = remember(track.title, query, ui.primaryColor) { highlightText(track.title, query, primary) }
    val infoText = if (ui.fullTrackInfo) "${track.artist} • ${track.album}" else track.album
    val info = remember(infoText, query, ui.primaryColor) { highlightText(infoText, query, primary) }
    val number = remember(track.discNumber, track.trackId) {
        if (track.discNumber != null) {
            val trackNumber = if (track.trackId != null) track.trackId.toString().padStart(2, '0') else ""
            context.getString(R.string.track_on_disk, track.discNumber, trackNumber)
        } else {
            if (track.trackId != null) track.trackId.toString() else ""
        }
    }

    RowFrame(
        ui = ui,
        index = index,
        selected = selected,
        onClick = onClick,
        onLongClick = onLongClick,
        dragging = drag.key == trackKey,
        dragOffset = { if (drag.key == trackKey) drag.offset else 0f }
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = margin, end = margin, top = activityMargin, bottom = activityMargin),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (ui.trackNumbers) {
                BasicText(
                    text = number,
                    modifier = Modifier.width(40.dp),
                    maxLines = 1,
                    style = TextStyle(fontFamily = appFont, color = textColor, fontSize = titleSize, textAlign = TextAlign.End)
                )
            } else {
                ArtistCover(track.mediaStoreId, imageSize, ui, ui.fullTrackInfo) { ctx, callback -> ctx.getTrackCoverArt(track, callback) }
            }
            Column(
                Modifier
                    .weight(1f)
                    .padding(horizontal = margin)
            ) {
                BasicText(
                    text = title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = appFont, color = textColor, fontSize = titleSize)
                )
                if (!ui.trackNumbers) {
                    BasicText(
                        text = info,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = appFont, color = secondColor(ui, 0.6f), fontSize = infoSize)
                    )
                }
            }
            BasicText(
                text = track.duration.getFormattedDuration(),
                maxLines = 1,
                style = TextStyle(fontFamily = appFont, color = textColor, fontSize = titleSize)
            )
            if (showHandle) {
                DragHandle(trackKey, ui, drag, listState, imageSize)
            }
        }
    }
}

/** The handle at the right of a playlist track. Dragging it moves the track, the neighbours swap as it passes them. */
@Composable
private fun DragHandle(trackKey: Any, ui: ArtistUiState, drag: DragState, listState: LazyListState, size: Dp) {
    Image(
        painter = painterResource(org.fossify.commons.R.drawable.ic_drag_handle_vector),
        contentDescription = null,
        colorFilter = ColorFilter.tint(Color(ui.textColor)),
        modifier = Modifier
            .size(size)
            .padding(dimensionResource(org.fossify.commons.R.dimen.normal_margin))
            .pointerInput(trackKey) {
                detectDragGestures(
                    onDragStart = {
                        drag.key = trackKey
                        drag.offset = 0f
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        drag.offset += amount.y
                        val infos = listState.layoutInfo.visibleItemsInfo
                        val current = infos.firstOrNull { it.key == drag.key }
                        if (current != null) {
                            val center = current.offset + drag.offset + current.size / 2f
                            val target = infos.firstOrNull {
                                it.index != current.index &&
                                    center >= it.offset &&
                                    center <= it.offset + it.size &&
                                    ui.items.getOrNull(it.index) is ArtistItem.TrackEntry
                            }
                            if (target != null) {
                                val newOffset = if (target.index > current.index) {
                                    target.offset + target.size - current.size
                                } else {
                                    target.offset
                                }
                                ui.onMove(current.index, target.index)
                                drag.offset -= (newOffset - current.offset).toFloat()
                            }
                        }
                    },
                    onDragEnd = {
                        drag.key = null
                        drag.offset = 0f
                        ui.onMoveEnd()
                    },
                    onDragCancel = {
                        drag.key = null
                        drag.offset = 0f
                        ui.onMoveEnd()
                    }
                )
            }
    )
}

@Composable
private fun HeaderRow(header: AlbumHeader, index: Int, ui: ArtistUiState) {
    val context = LocalContext.current
    val entrance = rememberEntrance(ui, index)
    val rise = ui.style.riseDp
    val margin = dimensionResource(org.fossify.commons.R.dimen.normal_margin)
    val activityMargin = dimensionResource(org.fossify.commons.R.dimen.activity_margin)
    val imageSize = dimensionResource(R.dimen.album_image_size)
    val titleSize = dimenSp(org.fossify.commons.R.dimen.bigger_text_size)
    val infoSize = dimenSp(org.fossify.commons.R.dimen.normal_text_size)
    val appFont = rememberAppFontFamily()
    val tracks = context.resources.getQuantityString(R.plurals.tracks_plural, header.trackCnt, header.trackCnt)
    val year = if (header.year != 0) "${header.year} • " else ""
    val meta = "$year$tracks • ${header.duration.getFormattedDuration(true)}"

    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = entrance.value
                translationY = (1f - entrance.value) * rise.dp.toPx()
            }
            .padding(activityMargin)
    ) {
        ArtistCover(header.id, imageSize, ui, true) { ctx, callback ->
            ensureBackgroundThread {
                val album = ctx.audioHelper.getAlbum(header.id)
                if (album != null) {
                    ctx.getAlbumCoverArt(album, callback)
                } else {
                    callback(null)
                }
            }
        }
        Column(
            Modifier
                .weight(1f)
                .height(imageSize)
                .padding(start = margin),
            verticalArrangement = Arrangement.Center
        ) {
            BasicText(
                text = header.title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = appFont, color = Color(ui.textColor), fontSize = titleSize)
            )
            BasicText(
                text = header.artist,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = margin),
                style = TextStyle(fontFamily = appFont, color = secondColor(ui, 0.8f), fontSize = titleSize)
            )
            BasicText(
                text = meta,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = margin),
                style = TextStyle(fontFamily = appFont, color = secondColor(ui, 0.8f), fontSize = infoSize)
            )
        }
    }
}

private class ArtistCoverResult(val bitmap: Bitmap?)

@Composable
private fun ArtistCover(
    key: Any,
    size: Dp,
    ui: ArtistUiState,
    big: Boolean,
    loadArt: (Context, (Any?) -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val sizePx = with(density) { size.roundToPx() }
    val radiusPx = with(density) { ui.style.cornersDp.dp.roundToPx() }
    val result by produceState<ArtistCoverResult?>(initialValue = null, key, sizePx, radiusPx) {
        value = loadArtistCover(context, sizePx, radiusPx, loadArt)
    }
    val textColor = ui.textColor
    val placeholder = remember(textColor, sizePx, big) {
        val drawable = if (big) {
            context.resources.getBiggerPlaceholder(textColor)
        } else {
            context.resources.getSmallPlaceholder(textColor)
        }
        drawable.toBitmap(sizePx, sizePx).asImageBitmap()
    }

    val loaded = result
    when {
        loaded == null -> Box(Modifier.size(size))
        loaded.bitmap != null -> Image(bitmap = loaded.bitmap.asImageBitmap(), contentDescription = null, modifier = Modifier.size(size))
        else -> Image(bitmap = placeholder, contentDescription = null, modifier = Modifier.size(size))
    }
}

private suspend fun loadArtistCover(
    context: Context,
    sizePx: Int,
    radiusPx: Int,
    loadArt: (Context, (Any?) -> Unit) -> Unit,
): ArtistCoverResult {
    val art: Any? = suspendCancellableCoroutine { continuation ->
        loadArt(context) { coverArt ->
            if (continuation.isActive) {
                continuation.resume(coverArt)
            }
        }
    }
    if (art == null) {
        return ArtistCoverResult(null)
    }

    return withContext(Dispatchers.IO) {
        try {
            val options = if (radiusPx > 0) {
                RequestOptions().transform(CenterCrop(), RoundedCorners(radiusPx))
            } else {
                RequestOptions().transform(CenterCrop())
            }
            val bitmap = Glide.with(context.applicationContext)
                .asBitmap()
                .load(art)
                .apply(options)
                .submit(sizePx, sizePx)
                .get()
            ArtistCoverResult(bitmap)
        } catch (e: Exception) {
            ArtistCoverResult(null)
        }
    }
}
