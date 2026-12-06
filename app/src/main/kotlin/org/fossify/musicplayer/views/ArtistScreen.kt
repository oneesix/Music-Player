package org.fossify.musicplayer.views

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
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
import org.fossify.musicplayer.R
import org.fossify.musicplayer.extensions.getAlbumCoverArt
import org.fossify.musicplayer.extensions.getBiggerPlaceholder
import org.fossify.musicplayer.extensions.getSmallPlaceholder
import org.fossify.musicplayer.extensions.getTrackCoverArt
import org.fossify.musicplayer.helpers.ArtistPageStyle
import org.fossify.musicplayer.helpers.rememberAppFontFamily
import org.fossify.musicplayer.models.Album
import org.fossify.musicplayer.models.Track
import kotlin.coroutines.resume

/** One line of the artist page: a heading, an album or a track. */
sealed class ArtistItem {
    class Section(val title: String) : ArtistItem()
    class AlbumEntry(val album: Album) : ArtistItem()
    class TrackEntry(val track: Track) : ArtistItem()

    /** Key used for the selection. Headings can not be selected. */
    fun selectionKey(): String? = when (this) {
        is Section -> null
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
    val topPadding = with(density) { ui.topInset.toDp() }
    val bottomPadding = with(density) { ui.bottomInset.toDp() }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding)
        ) {
            itemsIndexed(ui.items) { index, item ->
                val selected = item.selectionKey()?.let { ui.selected.contains(it) } == true
                when (item) {
                    is ArtistItem.Section -> SectionRow(item, index, ui)
                    is ArtistItem.AlbumEntry -> AlbumEntryRow(item.album, index, ui, selected, { onClick(item) }, { onLongClick(item) })
                    is ArtistItem.TrackEntry -> TrackEntryRow(item.track, index, ui, selected, { onClick(item) }, { onLongClick(item) })
                }
            }
        }

        AlbumsFastScroller(listState, ui.items.size, ui.primaryColor, topPadding, bottomPadding) { index ->
            when (val item = ui.items.getOrNull(index)) {
                is ArtistItem.Section -> item.title
                is ArtistItem.AlbumEntry -> item.album.title
                is ArtistItem.TrackEntry -> item.track.title
                null -> ""
            }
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
            delay(style.delayMs + index.coerceAtMost(12) * style.staggerMs.toLong())
            entrance.animateTo(1f, tween(style.enterMs, easing = EnterEasing))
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
                alpha = entrance.value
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
    content: @Composable () -> Unit,
) {
    val style = ui.style
    val entrance = rememberEntrance(ui, index)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(if (pressed && style.press) 0.97f else 1f, tween(120), label = "artist_row_press")
    val tinyMargin = dimensionResource(org.fossify.commons.R.dimen.tiny_margin)
    val primary = Color(ui.primaryColor)

    Box(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val e = entrance.value
                val s = pressScale * (0.97f + 0.03f * e)
                alpha = e
                translationY = (1f - e) * style.riseDp.dp.toPx()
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
private fun TrackEntryRow(
    track: Track,
    index: Int,
    ui: ArtistUiState,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val margin = dimensionResource(org.fossify.commons.R.dimen.normal_margin)
    val activityMargin = dimensionResource(org.fossify.commons.R.dimen.activity_margin)
    val imageSize = dimensionResource(R.dimen.song_image_size)
    val titleSize = dimenSp(org.fossify.commons.R.dimen.bigger_text_size)
    val infoSize = dimenSp(org.fossify.commons.R.dimen.normal_text_size)
    val appFont = rememberAppFontFamily()
    val textColor = Color(ui.textColor)

    RowFrame(ui, index, selected, onClick, onLongClick) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = margin, end = margin, top = activityMargin, bottom = activityMargin),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ArtistCover(track.mediaStoreId, imageSize, ui, false) { ctx, callback -> ctx.getTrackCoverArt(track, callback) }
            Column(
                Modifier
                    .weight(1f)
                    .padding(horizontal = margin)
            ) {
                BasicText(
                    text = track.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = appFont, color = textColor, fontSize = titleSize)
                )
                BasicText(
                    text = track.album,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = appFont, color = secondColor(ui, 0.6f), fontSize = infoSize)
                )
            }
            BasicText(
                text = track.duration.getFormattedDuration(),
                maxLines = 1,
                style = TextStyle(fontFamily = appFont, color = textColor, fontSize = titleSize)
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
