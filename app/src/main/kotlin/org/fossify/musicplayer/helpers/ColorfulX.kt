package org.fossify.musicplayer.helpers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.util.Size
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toBitmap
import com.bumptech.glide.request.RequestOptions
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.extensions.getTrackCoverArt
import org.fossify.musicplayer.extensions.loadGlideResource
import org.fossify.musicplayer.models.Track
import org.fossify.musicplayer.views.MeshBackground
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Engine settings that are shared by every song. */
class CxSettings(
    val speed: Float,
    val bias: Float,
    val noise: Float,
    val transition: Float,
    val scale: Float,
    val frameLimit: Int,
    val repeat: Boolean,
    val freeze: Boolean,
    /** Blend sharpness from the original (distance power). 4 is the original value. */
    val power: Float = 4f,
    /** 0 = random targets, 1 = rounded rectangle path. */
    val motion: Int = 0,
    val inset: Float = 0.1f,
    val radius: Float = 0.18f,
    /** 1 = clockwise, -1 = counter-clockwise. */
    val direction: Int = 1,
    val move: Float = 0.25f,
    val response: Float = 0.5f,
    /** Draw the Mesh (AMLL) background instead of the color points. */
    val meshOn: Boolean = false,
    /** -1 = random preset for every cover. */
    val meshPreset: Int = -1,
    val meshFlow: Float = 1f
) {
    companion object {
        fun from(config: Config) = CxSettings(
            speed = config.getCx("speed", 1f),
            bias = config.getCx("bias", 0.01f),
            noise = config.getCx("noise", 1f),
            transition = config.getCx("transition", 3.5f),
            scale = config.getCx("scale", 1f),
            frameLimit = config.cxFrameLimit,
            repeat = config.cxRepeat,
            freeze = config.cxFreeze,
            power = config.getCx("power", 4f),
            motion = config.cxMotion,
            inset = config.getCx("inset", 0.1f),
            radius = config.getCx("radius", 0.18f),
            direction = config.cxDirection,
            move = config.getCx("move", 0.25f),
            response = config.getCx("response", 0.5f),
            meshOn = config.meshEnabled,
            meshPreset = config.meshPreset,
            meshFlow = config.meshFlow
        )
    }
}

/** Light, saturation, vibrancy, contrast and hue shift. */
class CxAdjust(val values: FloatArray) {
    val light get() = values[0]
    val saturation get() = values[1]
    val vibrancy get() = values[2]
    val contrast get() = values[3]
    val hue get() = values[4]
}

class CxTheme(val text: Int, val primary: Int, val second: Int)

class CxResolved(val palette: List<Int>, val theme: CxTheme)

/** What was changed by hand for one song. A null value means "automatic". */
class CxSong(
    var title: String,
    var artist: String,
    val palette: Array<Int?> = arrayOfNulls(5),
    var text: Int? = null,
    var primary: Int? = null,
    var second: Int? = null,
    var adj: FloatArray? = null
) {
    fun isEmpty() = palette.all { it == null } && text == null && primary == null && second == null && adj == null

    fun summary(): String {
        val parts = ArrayList<String>()
        val colors = palette.count { it != null }
        if (colors > 0) parts.add("$colors colors")
        if (text != null || primary != null) parts.add("primary")
        if (second != null) parts.add("second text")
        if (adj != null) parts.add("adjustments")
        return parts.joinToString(", ")
    }
}

object ColorfulX {
    val DEFAULT_ADJ = floatArrayOf(0f, 1f, 0f, 1f, 0f)
    val ADJ_KEYS = arrayOf("adj_light", "adj_sat", "adj_vib", "adj_con", "adj_hue")

    private fun c(vararg v: Int) = IntArray(v.size / 3) { Color.rgb(v[it * 3], v[it * 3 + 1], v[it * 3 + 2]) }

    val presets: LinkedHashMap<String, IntArray> = linkedMapOf(
        "sunrise" to c(186, 143, 181, 231, 157, 175, 248, 181, 169, 254, 227, 169),
        "sunset" to c(233, 129, 28, 244, 172, 86, 169, 31, 43, 208, 63, 29),
        "love" to c(254, 116, 97, 243, 8, 32, 250, 193, 208, 193, 123, 126),
        "ocean" to c(224, 244, 233, 128, 193, 184, 14, 179, 171, 3, 144, 150),
        "barbie" to c(254, 143, 229, 255, 126, 179, 254, 144, 195, 230, 96, 160),
        "starry" to c(244, 245, 168, 108, 137, 198, 44, 59, 108, 22, 30, 45),
        "jelly" to c(54, 151, 174, 19, 49, 75, 178, 133, 193, 237, 210, 233),
        "lavandula" to c(164, 149, 211, 190, 138, 198, 67, 15, 129, 168, 144, 181),
        "watermelon" to c(203, 18, 25, 255, 103, 112, 233, 167, 80, 162, 183, 4),
        "dandelion" to c(227, 213, 186, 240, 242, 230, 181, 230, 220, 104, 154, 141),
        "lemon" to c(233, 227, 140, 207, 217, 187, 212, 231, 238, 127, 186, 216),
        "spring" to c(254, 109, 170, 254, 169, 199, 252, 250, 246, 99, 147, 164),
        "summer" to c(65, 71, 42, 232, 222, 106, 105, 129, 70, 79, 100, 52),
        "autumn" to c(251, 176, 57, 239, 122, 51, 231, 82, 44, 189, 60, 43),
        "winter" to c(190, 212, 240, 129, 152, 205, 196, 181, 215, 243, 243, 243),
        "neon" to c(22, 4, 74, 240, 54, 248, 79, 216, 248, 74, 0, 217),
        "aurora" to c(0, 209, 172, 0, 150, 150, 4, 76, 112, 23, 38, 69),
        "ai" to c(239, 176, 76, 233, 128, 86, 234, 75, 107, 230, 97, 165, 223, 138, 233, 192, 160, 245, 100, 181, 245, 126, 201, 238),
        "colorful" to c(244, 168, 215, 222, 184, 238, 190, 200, 252, 112, 228, 250, 89, 238, 231, 142, 249, 176)
    )

    fun presetLabel(key: String) = if (key == "ai") "AI" else key.replaceFirstChar { it.uppercase() }

    fun lum(color: Int) = 0.299f * Color.red(color) + 0.587f * Color.green(color) + 0.114f * Color.blue(color)

    private fun dist(a: Int, b: Int): Float {
        val dr = (Color.red(a) - Color.red(b)).toFloat()
        val dg = (Color.green(a) - Color.green(b)).toFloat()
        val db = (Color.blue(a) - Color.blue(b)).toFloat()
        return kotlin.math.sqrt(dr * dr + dg * dg + db * db)
    }

    /** Returns [count] colors (3 or 4). The bitmap has to be a software bitmap. */
    fun extractPalette(source: Bitmap, count: Int = 3): List<Int> {
        val small = Bitmap.createScaledBitmap(source, 24, 24, true)
        val buckets = HashMap<Int, IntArray>()
        for (y in 0 until 24) {
            for (x in 0 until 24) {
                val p = small.getPixel(x, y)
                val key = ((Color.red(p) shr 5) shl 6) or ((Color.green(p) shr 5) shl 3) or (Color.blue(p) shr 5)
                val a = buckets.getOrPut(key) { IntArray(4) }
                a[0] += Color.red(p)
                a[1] += Color.green(p)
                a[2] += Color.blue(p)
                a[3]++
            }
        }
        if (small !== source) small.recycle()

        val sorted = buckets.values.sortedByDescending { it[3] }.map { Color.rgb(it[0] / it[3], it[1] / it[3], it[2] / it[3]) }
        val out = ArrayList<Int>()
        for (threshold in intArrayOf(60, 40, 25, 0)) {
            for (color in sorted) {
                if (out.size < count && out.none { it == color } && out.all { dist(it, color) > threshold }) {
                    out.add(color)
                }
            }
        }
        if (out.isEmpty()) {
            return presets.getValue("aurora").toList().take(count)
        }
        var i = 0
        while (out.size < count) {
            out.add(out[i % out.size])
            i++
        }
        return out
    }

    /** 9 shades from light (0) to dark (8). Shade 4 is the color itself. */
    fun shade(color: Int, index: Int): Int {
        val f = (index - 4) / 4f
        return if (f < 0f) ColorUtils.blendARGB(color, Color.WHITE, -f * 0.85f) else ColorUtils.blendARGB(color, Color.BLACK, f * 0.75f)
    }

    fun adjust(color: Int, a: CxAdjust): Int {
        var r = Color.red(color) / 255f
        var g = Color.green(color) / 255f
        var b = Color.blue(color) / 255f
        val gray = 0.299f * r + 0.587f * g + 0.114f * b

        r = gray + (r - gray) * a.saturation
        g = gray + (g - gray) * a.saturation
        b = gray + (b - gray) * a.saturation

        val chroma = max(r, max(g, b)) - min(r, min(g, b))
        val vib = 1f + a.vibrancy * (1f - chroma)
        r = gray + (r - gray) * vib
        g = gray + (g - gray) * vib
        b = gray + (b - gray) * vib

        val angle = Math.toRadians(a.hue.toDouble())
        val cs = cos(angle).toFloat()
        val sn = sin(angle).toFloat()
        val nr = r * (0.299f + 0.701f * cs + 0.168f * sn) + g * (0.587f - 0.587f * cs + 0.330f * sn) + b * (0.114f - 0.114f * cs - 0.497f * sn)
        val ng = r * (0.299f - 0.299f * cs - 0.328f * sn) + g * (0.587f + 0.413f * cs + 0.035f * sn) + b * (0.114f - 0.114f * cs + 0.292f * sn)
        val nb = r * (0.299f - 0.300f * cs + 1.250f * sn) + g * (0.587f - 0.588f * cs - 1.050f * sn) + b * (0.114f + 0.886f * cs - 0.203f * sn)

        fun finish(v: Float): Int {
            var x = (v - 0.5f) * a.contrast + 0.5f
            x = if (a.light > 0f) x + (1f - x) * a.light else x * (1f + a.light)
            return (x.coerceIn(0f, 1f) * 255f).roundToInt()
        }
        return Color.rgb(finish(nr), finish(ng), finish(nb))
    }

    fun autoTheme(palette: List<Int>, autoText: Boolean): CxTheme {
        var r = 0
        var g = 0
        var b = 0
        palette.forEach { r += Color.red(it); g += Color.green(it); b += Color.blue(it) }
        val n = max(1, palette.size)
        val avg = Color.rgb(r / n, g / n, b / n)
        val dark = palette.minByOrNull { lum(it) } ?: avg
        val light = palette.maxByOrNull { lum(it) } ?: avg
        val vivid = palette.maxByOrNull { max(Color.red(it), max(Color.green(it), Color.blue(it))) - min(Color.red(it), min(Color.green(it), Color.blue(it))) } ?: avg
        val isDark = lum(avg) < 140f
        val text = if (autoText) {
            if (isDark) ColorUtils.blendARGB(light, Color.WHITE, 0.75f) else ColorUtils.blendARGB(dark, Color.BLACK, 0.65f)
        } else {
            light
        }
        val accent = if (isDark) {
            ColorUtils.blendARGB(vivid, Color.WHITE, if (lum(vivid) < 150f) 0.55f else 0.2f)
        } else {
            ColorUtils.blendARGB(vivid, Color.BLACK, if (lum(vivid) > 110f) 0.5f else 0.15f)
        }
        // text = title, primary = buttons, icons and progress bar, second = artist
        return CxTheme(text, ColorUtils.blendARGB(text, accent, 0.55f), accent)
    }

    fun globalAdjust(context: Context): FloatArray {
        val cfg = context.config
        return FloatArray(5) { cfg.getCx(ADJ_KEYS[it], DEFAULT_ADJ[it]) }
    }

    /** The colors a song starts from, before any hand edit. */
    fun basePalette(context: Context, extracted: List<Int>?): List<Int> {
        val cfg = context.config
        val count = cfg.cxColorCount
        return if (cfg.cxSourcePreset || extracted == null) {
            (presets[cfg.cxPreset]?.toList() ?: presets.getValue("aurora").toList()).take(count)
        } else {
            extracted.take(count)
        }
    }

    fun resolve(context: Context, extracted: List<Int>?, song: CxSong?): CxResolved {
        val cfg = context.config
        val base = basePalette(context, extracted)
        val edited = base.mapIndexed { i, color -> if (i < 5) song?.palette?.get(i) ?: color else color }
        val adj = CxAdjust(song?.adj ?: globalAdjust(context))
        val shown = edited.map { adjust(it, adj) }
        val auto = autoTheme(shown, cfg.cxAutoText)
        // Text and primary are one color now. Old saved text colors are used if no primary was saved.
        val primary = song?.primary ?: song?.text
            ?: cfg.getCxColor("primary") ?: cfg.getCxColor("text")
            ?: auto.text
        val theme = CxTheme(
            primary,
            primary,
            song?.second ?: cfg.getCxColor("second") ?: auto.second
        )
        return CxResolved(shown, theme)
    }

    /**
     * Colors of the Mesh background for one cover: the 4 main colors of the cover as the mesh shows
     * it (same shrinking, contrast and blur), and the title, button and artist colors made from them.
     * The primary and second colors chosen in the Mesh settings win over the automatic ones.
     */
    fun resolveMesh(context: Context, cover: Bitmap?): CxResolved {
        val cfg = context.config
        val palette = if (cover != null) {
            val shaded = MeshBackground.makeTexture(cover)
            try {
                extractPalette(shaded, 4)
            } finally {
                shaded.recycle()
            }
        } else {
            presets.getValue("aurora").toList().take(4)
        }
        val auto = autoTheme(palette, true)
        val primary = cfg.meshPrimaryColor ?: auto.text
        return CxResolved(palette, CxTheme(primary, primary, cfg.meshSecondColor ?: auto.second))
    }

    /** Loads the cover of a track as a software bitmap and calls back on the main thread. */
    fun loadCover(context: Context, track: Track, callback: (Bitmap?) -> Unit) {
        val main = Handler(Looper.getMainLooper())
        context.getTrackCoverArt(track) { art ->
            if (art == null) {
                callback(null)
                return@getTrackCoverArt
            }
            context.loadGlideResource(
                model = art,
                options = RequestOptions().centerCrop(),
                size = Size(512, 512),
                onLoadFailed = { main.post { callback(null) } },
                onResourceReady = { drawable ->
                    val bitmap = try {
                        drawable.toBitmap(512, 512, Bitmap.Config.ARGB_8888)
                    } catch (e: Exception) {
                        null
                    }
                    main.post { callback(bitmap) }
                }
            )
        }
    }
}

/** Songs whose colors were changed by hand. Saved as one JSON text in the settings. */
object CxSongs {
    fun key(track: Track) = track.mediaStoreId.toString()

    fun all(context: Context): LinkedHashMap<String, CxSong> {
        val out = LinkedHashMap<String, CxSong>()
        try {
            val root = JSONObject(context.config.cxSongs)
            val keys = root.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                out[k] = read(root.getJSONObject(k))
            }
        } catch (ignored: Exception) {
        }
        return out
    }

    fun get(context: Context, key: String): CxSong? = all(context)[key]

    fun put(context: Context, key: String, song: CxSong) {
        val map = all(context)
        if (song.isEmpty()) map.remove(key) else map[key] = song
        save(context, map)
    }

    fun remove(context: Context, key: String) {
        val map = all(context)
        map.remove(key)
        save(context, map)
    }

    private fun save(context: Context, map: Map<String, CxSong>) {
        val root = JSONObject()
        map.forEach { (k, song) -> root.put(k, write(song)) }
        context.config.cxSongs = root.toString()
    }

    private fun write(song: CxSong): JSONObject {
        val o = JSONObject()
        o.put("t", song.title)
        o.put("a", song.artist)
        val p = JSONArray()
        song.palette.forEach { p.put(it ?: JSONObject.NULL) }
        o.put("p", p)
        o.put("x", song.text ?: JSONObject.NULL)
        o.put("y", song.primary ?: JSONObject.NULL)
        o.put("z", song.second ?: JSONObject.NULL)
        val adj = song.adj
        if (adj == null) {
            o.put("j", JSONObject.NULL)
        } else {
            val j = JSONArray()
            adj.forEach { j.put(it.toDouble()) }
            o.put("j", j)
        }
        return o
    }

    private fun read(o: JSONObject): CxSong {
        val song = CxSong(o.optString("t"), o.optString("a"))
        val p = o.optJSONArray("p")
        if (p != null) {
            for (i in 0 until min(5, p.length())) {
                song.palette[i] = if (p.isNull(i)) null else p.getInt(i)
            }
        }
        song.text = if (o.isNull("x")) null else o.getInt("x")
        song.primary = if (o.isNull("y")) null else o.getInt("y")
        song.second = if (o.isNull("z")) null else o.getInt("z")
        val j = o.optJSONArray("j")
        if (j != null && j.length() == 5) {
            song.adj = FloatArray(5) { j.getDouble(it).toFloat() }
        }
        return song
    }
}

/** Used by the engine view. Kept here so the view stays small. */
internal fun cxLab(color: Int): FloatArray {
    val tmp = DoubleArray(3)
    ColorUtils.colorToLAB(color, tmp)
    return floatArrayOf(tmp[0].toFloat(), tmp[1].toFloat(), tmp[2].toFloat())
}

internal fun cxFromLab(lab: FloatArray): Int = ColorUtils.LABToColor(lab[0].toDouble(), lab[1].toDouble(), lab[2].toDouble())

internal fun cxClose(a: Float, b: Float) = abs(a - b) < 0.125f
