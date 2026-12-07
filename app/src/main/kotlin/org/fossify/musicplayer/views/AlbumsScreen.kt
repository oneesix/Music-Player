package org.fossify.musicplayer.views

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import org.fossify.musicplayer.helpers.ArtistPageStyle
import org.fossify.musicplayer.helpers.rememberAppFontFamily
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import com.bumptech.glide.load.resource.bitmap.RoundedCorners
import com.bumptech.glide.request.RequestOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.fossify.musicplayer.R
import org.fossify.musicplayer.extensions.getAlbumCoverArt
import org.fossify.musicplayer.extensions.getBiggerPlaceholder
import org.fossify.musicplayer.models.Album
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/** Everything the Albums screen shows. The fragment fills it, the screen only reads it. */
class AlbumsUiState {
    var albums by mutableStateOf<List<Album>>(emptyList())
    var query by mutableStateOf("")
    var message by mutableStateOf("")
    var textColor by mutableIntStateOf(0xFF808080.toInt())
    var primaryColor by mutableIntStateOf(0xFF808080.toInt())
    var useSecondTextColor by mutableStateOf(false)
    var secondTextColor by mutableIntStateOf(0xFF808080.toInt())
    var topInset by mutableIntStateOf(0)
    var bottomInset by mutableIntStateOf(0)
    var sorting by mutableIntStateOf(0)
    var selected by mutableStateOf<Set<Long>>(emptySet())
    var animateEntrance by mutableStateOf(false)
    var style by mutableStateOf(ArtistPageStyle.DEFAULT)
    var loadedOnce = false
}

@Composable
fun AlbumsScreen(
    ui: AlbumsUiState,
    onClick: (Album) -> Unit,
    onLongClick: (Album) -> Unit,
) {
    val density = LocalDensity.current
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val topPadding = with(density) { ui.topInset.toDp() }
    val bottomPadding = with(density) { ui.bottomInset.toDp() }
    val messageSize = with(density) {
        context.resources.getDimension(org.fossify.commons.R.dimen.bigger_text_size).toSp()
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding)
        ) {
            itemsIndexed(ui.albums, key = { _, album -> album.id }) { index, album ->
                AlbumRow(
                    album = album,
                    index = index,
                    ui = ui,
                    selected = ui.selected.contains(album.id),
                    onClick = onClick,
                    onLongClick = onLongClick
                )
            }
        }

        if (ui.albums.isEmpty()) {
            BasicText(
                text = ui.message,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = topPadding)
                    .padding(dimensionResource(org.fossify.commons.R.dimen.activity_margin))
                    .graphicsLayer { alpha = 0.8f },
                style = TextStyle(
                    fontFamily = rememberAppFontFamily(),
                    color = Color(ui.textColor),
                    fontSize = messageSize,
                    fontStyle = FontStyle.Italic,
                    textAlign = TextAlign.Center
                )
            )
        }

        AlbumsFastScroller(listState, ui.albums.size, ui.primaryColor, topPadding, bottomPadding) { index ->
            ui.albums.getOrNull(index)?.getBubbleText(ui.sorting).orEmpty()
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumRow(
    album: Album,
    index: Int,
    ui: AlbumsUiState,
    selected: Boolean,
    onClick: (Album) -> Unit,
    onLongClick: (Album) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val margin = dimensionResource(org.fossify.commons.R.dimen.normal_margin)
    val activityMargin = dimensionResource(org.fossify.commons.R.dimen.activity_margin)
    val tinyMargin = dimensionResource(org.fossify.commons.R.dimen.tiny_margin)
    val imageSize = dimensionResource(R.dimen.artist_image_size)
    val titleSize = with(density) {
        context.resources.getDimension(org.fossify.commons.R.dimen.bigger_text_size).toSp()
    }
    val infoSize = with(density) {
        context.resources.getDimension(org.fossify.commons.R.dimen.normal_text_size).toSp()
    }
    val textColor = Color(ui.textColor)
    val primary = Color(ui.primaryColor)
    val secondColor = if (ui.useSecondTextColor) Color(ui.secondTextColor) else textColor.copy(alpha = 0.8f)

    // Fade in once, only while the list loads for the first time.
    val animate = remember { ui.animateEntrance }
    val entrance = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (animate) {
            delay(index.coerceAtMost(10) * ui.style.staggerMs.toLong())
            entrance.animateTo(1f, spring(dampingRatio = ui.style.entranceDamping, stiffness = ui.style.entranceStiffness))
        }
    }

    val title = remember(album.title, ui.query, ui.primaryColor) {
        val query = ui.query
        val start = if (query.isEmpty()) -1 else album.title.indexOf(query, ignoreCase = true)
        buildAnnotatedString {
            if (start < 0) {
                append(album.title)
            } else {
                append(album.title.substring(0, start))
                withStyle(SpanStyle(color = primary)) {
                    append(album.title.substring(start, start + query.length))
                }
                append(album.title.substring(start + query.length))
            }
        }
    }
    val tracks = context.resources.getQuantityString(R.plurals.tracks_plural, album.trackCnt, album.trackCnt)

    Box(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = entrance.value.coerceIn(0f, 1f)
                translationY = (1f - entrance.value) * ui.style.riseDp.dp.toPx()
            }
            .padding(bottom = tinyMargin)
            .background(if (selected) primary.copy(alpha = 0.25f) else Color.Transparent)
            .combinedClickable(onClick = { onClick(album) }, onLongClick = { onLongClick(album) })
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(margin)
        ) {
            AlbumCover(album, ui.textColor, imageSize)
            val appFont = rememberAppFontFamily()
            Column(
                Modifier
                    .weight(1f)
                    .height(imageSize)
                    .padding(start = activityMargin),
                verticalArrangement = Arrangement.Center
            ) {
                BasicText(
                    text = title,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = appFont, color = textColor, fontSize = titleSize)
                )
                BasicText(
                    text = tracks,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = appFont, color = secondColor, fontSize = infoSize)
                )
            }
        }
    }
}

private class CoverResult(val bitmap: Bitmap?)

@Composable
private fun AlbumCover(album: Album, textColor: Int, size: androidx.compose.ui.unit.Dp) {
    val context = LocalContext.current
    val sizePx = with(LocalDensity.current) { size.roundToPx() }
    val radiusPx = remember {
        context.resources.getDimension(org.fossify.commons.R.dimen.rounded_corner_radius_small).toInt()
    }
    val result by produceState<CoverResult?>(initialValue = null, album.id, album.coverArt, sizePx) {
        value = loadAlbumCover(context, album, sizePx, radiusPx)
    }
    val placeholder = remember(textColor, sizePx) {
        context.resources.getBiggerPlaceholder(textColor).toBitmap(sizePx, sizePx).asImageBitmap()
    }

    val loaded = result
    when {
        loaded == null -> Box(Modifier.size(size))
        loaded.bitmap != null -> Image(
            bitmap = loaded.bitmap.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier.size(size)
        )

        else -> Image(bitmap = placeholder, contentDescription = null, modifier = Modifier.size(size))
    }
}

private suspend fun loadAlbumCover(context: Context, album: Album, sizePx: Int, radiusPx: Int): CoverResult {
    val art: Any? = suspendCancellableCoroutine { continuation ->
        context.getAlbumCoverArt(album) { coverArt ->
            if (continuation.isActive) {
                continuation.resume(coverArt)
            }
        }
    }
    if (art == null) {
        return CoverResult(null)
    }

    return withContext(Dispatchers.IO) {
        try {
            val bitmap = Glide.with(context.applicationContext)
                .asBitmap()
                .load(art)
                .apply(RequestOptions().transform(CenterCrop(), RoundedCorners(radiusPx)))
                .submit(sizePx, sizePx)
                .get()
            CoverResult(bitmap)
        } catch (e: Exception) {
            CoverResult(null)
        }
    }
}

/** The handle on the right edge. It shows while scrolling and can be dragged, with a bubble of the current letter. */
@Composable
internal fun AlbumsFastScroller(
    listState: LazyListState,
    count: Int,
    primaryColor: Int,
    topPadding: androidx.compose.ui.unit.Dp,
    bottomPadding: androidx.compose.ui.unit.Dp,
    bubbleText: (Int) -> String,
) {
    if (count < 2) {
        return
    }

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val handleHeight = 44.dp
    val handleHeightPx = with(density) { handleHeight.toPx() }
    var trackPx by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var shown by remember { mutableStateOf(false) }

    val scrolling = listState.isScrollInProgress
    LaunchedEffect(scrolling, dragging) {
        if (scrolling || dragging) {
            shown = true
        } else {
            delay(1200)
            shown = false
        }
    }

    val visibleCount = listState.layoutInfo.visibleItemsInfo.size
    val maxFirst = (count - visibleCount).coerceAtLeast(1)
    val listFraction = (listState.firstVisibleItemIndex.toFloat() / maxFirst).coerceIn(0f, 1f)
    val currentListFraction by rememberUpdatedState(listFraction)
    val fraction = if (dragging) dragFraction else listFraction
    val travel = (trackPx - handleHeightPx).coerceAtLeast(1f)
    val currentTravel by rememberUpdatedState(travel)
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(200), label = "fast_scroller_alpha")
    val handleY = (fraction * travel).roundToInt()
    val primary = Color(primaryColor)

    Box(
        Modifier
            .fillMaxSize()
            .padding(top = topPadding, bottom = bottomPadding)
            .onSizeChanged { trackPx = it.height.toFloat() }
    ) {
        if (alpha > 0f) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(0, handleY) }
                    .width(32.dp)
                    .height(handleHeight)
                    .graphicsLayer { this.alpha = alpha }
                    .pointerInput(count) {
                        detectVerticalDragGestures(
                            onDragStart = {
                                dragging = true
                                dragFraction = currentListFraction
                            },
                            onDragEnd = { dragging = false },
                            onDragCancel = { dragging = false }
                        ) { change, dragAmount ->
                            change.consume()
                            dragFraction = (dragFraction + dragAmount / currentTravel).coerceIn(0f, 1f)
                            val target = (dragFraction * (count - 1)).roundToInt().coerceIn(0, count - 1)
                            scope.launch { listState.scrollToItem(target) }
                        }
                    },
                contentAlignment = Alignment.CenterEnd
            ) {
                Box(
                    Modifier
                        .padding(end = 2.dp)
                        .width(10.dp)
                        .height(handleHeight)
                        .background(primary, RoundedCornerShape(5.dp))
                )
            }
        }

        if (dragging) {
            val index = (dragFraction * (count - 1)).roundToInt().coerceIn(0, count - 1)
            val text = bubbleText(index)
            val bubbleOffset = with(density) { 44.dp.roundToPx() }
            if (text.isNotEmpty()) {
                BasicText(
                    text = text,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset { IntOffset(-bubbleOffset, handleY) }
                        .background(primary, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    style = TextStyle(fontFamily = rememberAppFontFamily(), color = if (primary.luminance() > 0.5f) Color.Black else Color.White)
                )
            }
        }
    }
}
