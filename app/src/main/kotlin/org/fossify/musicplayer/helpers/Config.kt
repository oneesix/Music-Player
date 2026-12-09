package org.fossify.musicplayer.helpers

import android.content.Context
import org.fossify.commons.helpers.BaseConfig

class Config(context: Context) : BaseConfig(context) {
    companion object {
        fun newInstance(context: Context) = Config(context)
    }

    var isShuffleEnabled: Boolean
        get() = prefs.getBoolean(SHUFFLE, false)
        set(shuffle) = prefs.edit().putBoolean(SHUFFLE, shuffle).apply()

    var playbackSetting: PlaybackSetting
        get() = PlaybackSetting.values()[prefs.getInt(PLAYBACK_SETTING, PlaybackSetting.REPEAT_OFF.ordinal)]
        set(playbackSetting) = prefs.edit().putInt(PLAYBACK_SETTING, playbackSetting.ordinal).apply()

    var autoplay: Boolean
        get() = prefs.getBoolean(AUTOPLAY, true)
        set(autoplay) = prefs.edit().putBoolean(AUTOPLAY, autoplay).apply()

    var showFilename: Int
        get() = prefs.getInt(SHOW_FILENAME, SHOW_FILENAME_IF_UNAVAILABLE)
        set(showFilename) = prefs.edit().putInt(SHOW_FILENAME, showFilename).apply()

    var automixEnabled: Boolean
        get() = prefs.getBoolean(AUTOMIX_ENABLED, false)
        set(value) = prefs.edit().putBoolean(AUTOMIX_ENABLED, value).apply()

    var automixArtTransition: Boolean
        get() = prefs.getBoolean(AUTOMIX_ART_TRANSITION, true)
        set(value) = prefs.edit().putBoolean(AUTOMIX_ART_TRANSITION, value).apply()

    /** How the cover dissolves: [AUTOMIX_ART_WHOLE] over the whole blend, or [AUTOMIX_ART_AFTER] once the song switches. */
    var automixArtStyle: Int
        get() = prefs.getInt(AUTOMIX_ART_STYLE, AUTOMIX_ART_AFTER)
        set(value) = prefs.edit().putInt(AUTOMIX_ART_STYLE, value).apply()

    /** The progress bar mix indicator (kept under its old key so nobody has to switch it on again). */
    var automixMiniArtTransition: Boolean
        get() = prefs.getBoolean(AUTOMIX_MINI_ART_TRANSITION, true)
        set(value) = prefs.edit().putBoolean(AUTOMIX_MINI_ART_TRANSITION, value).apply()

    var automixPerformance: Int
        get() = prefs.getInt(AUTOMIX_PERFORMANCE, AUTOMIX_BALANCED)
        set(value) = prefs.edit().putInt(AUTOMIX_PERFORMANCE, value).apply()

    var swapPrevNext: Boolean
        get() = prefs.getBoolean(SWAP_PREV_NEXT, false)
        set(swapPrevNext) = prefs.edit().putBoolean(SWAP_PREV_NEXT, swapPrevNext).apply()

    var lastSleepTimerSeconds: Int
        get() = prefs.getInt(LAST_SLEEP_TIMER_SECONDS, 30 * 60)
        set(lastSleepTimerSeconds) = prefs.edit().putInt(LAST_SLEEP_TIMER_SECONDS, lastSleepTimerSeconds).apply()

    var sleepInTS: Long
        get() = prefs.getLong(SLEEP_IN_TS, 0)
        set(sleepInTS) = prefs.edit().putLong(SLEEP_IN_TS, sleepInTS).apply()

    var playlistSorting: Int
        get() = prefs.getInt(PLAYLIST_SORTING, PLAYER_SORT_BY_TITLE)
        set(playlistSorting) = prefs.edit().putInt(PLAYLIST_SORTING, playlistSorting).apply()

    var playlistTracksSorting: Int
        get() = prefs.getInt(PLAYLIST_TRACKS_SORTING, PLAYER_SORT_BY_TITLE)
        set(playlistTracksSorting) = prefs.edit().putInt(PLAYLIST_TRACKS_SORTING, playlistTracksSorting).apply()

    fun saveCustomPlaylistSorting(playlistId: Int, value: Int) {
        prefs.edit().putInt(SORT_PLAYLIST_PREFIX + playlistId, value).apply()
    }

    fun getCustomPlaylistSorting(playlistId: Int) = prefs.getInt(SORT_PLAYLIST_PREFIX + playlistId, sorting)

    fun removeCustomPlaylistSorting(playlistId: Int) {
        prefs.edit().remove(SORT_PLAYLIST_PREFIX + playlistId).apply()
    }

    fun hasCustomPlaylistSorting(playlistId: Int) = prefs.contains(SORT_PLAYLIST_PREFIX + playlistId)

    fun getProperPlaylistSorting(playlistId: Int) = if (hasCustomPlaylistSorting(playlistId)) {
        getCustomPlaylistSorting(playlistId)
    } else {
        playlistTracksSorting
    }

    fun getProperFolderSorting(path: String) = if (hasCustomSorting(path)) {
        getFolderSorting(path)
    } else {
        playlistTracksSorting
    }

    var folderSorting: Int
        get() = prefs.getInt(FOLDER_SORTING, PLAYER_SORT_BY_TITLE)
        set(folderSorting) = prefs.edit().putInt(FOLDER_SORTING, folderSorting).apply()

    var artistSorting: Int
        get() = prefs.getInt(ARTIST_SORTING, PLAYER_SORT_BY_TITLE)
        set(artistSorting) = prefs.edit().putInt(ARTIST_SORTING, artistSorting).apply()

    var albumSorting: Int
        get() = prefs.getInt(ALBUM_SORTING, PLAYER_SORT_BY_TITLE)
        set(albumSorting) = prefs.edit().putInt(ALBUM_SORTING, albumSorting).apply()

    var trackSorting: Int
        get() = prefs.getInt(TRACK_SORTING, PLAYER_SORT_BY_TITLE)
        set(trackSorting) = prefs.edit().putInt(TRACK_SORTING, trackSorting).apply()

    var genreSorting: Int
        get() = prefs.getInt(GENRE_SORTING, PLAYER_SORT_BY_TITLE)
        set(genreSorting) = prefs.edit().putInt(GENRE_SORTING, genreSorting).apply()

    var equalizerPreset: Int
        get() = prefs.getInt(EQUALIZER_PRESET, 0)
        set(equalizerPreset) = prefs.edit().putInt(EQUALIZER_PRESET, equalizerPreset).apply()

    var equalizerBands: String
        get() = prefs.getString(EQUALIZER_BANDS, "")!!
        set(equalizerBands) = prefs.edit().putString(EQUALIZER_BANDS, equalizerBands).apply()

    var playbackSpeed: Float
        get() = prefs.getFloat(PLAYBACK_SPEED, 1f)
        set(playbackSpeed) = prefs.edit().putFloat(PLAYBACK_SPEED, playbackSpeed).apply()

    var playbackSpeedProgress: Int
        get() = prefs.getInt(PLAYBACK_SPEED_PROGRESS, -1)
        set(playbackSpeedProgress) = prefs.edit().putInt(PLAYBACK_SPEED_PROGRESS, playbackSpeedProgress).apply()

    var wasAllTracksPlaylistCreated: Boolean
        get() = prefs.getBoolean(WAS_ALL_TRACKS_PLAYLIST_CREATED, false)
        set(wasAllTracksPlaylistCreated) = prefs.edit().putBoolean(WAS_ALL_TRACKS_PLAYLIST_CREATED, wasAllTracksPlaylistCreated).apply()

    var tracksRemovedFromAllTracksPlaylist: MutableSet<String>
        get() = prefs.getStringSet(TRACKS_REMOVED_FROM_ALL_TRACKS_PLAYLIST, HashSet())!!
        set(tracksRemovedFromAllTracksPlaylist) = prefs.edit().remove(TRACKS_REMOVED_FROM_ALL_TRACKS_PLAYLIST)
            .putStringSet(TRACKS_REMOVED_FROM_ALL_TRACKS_PLAYLIST, tracksRemovedFromAllTracksPlaylist)
            .apply()

    var showTabs: Int
        get() = prefs.getInt(SHOW_TABS, ALL_TABS_MASK)
        set(showTabs) = prefs.edit().putInt(SHOW_TABS, showTabs).apply()

    var excludedFolders: MutableSet<String>
        get() = prefs.getStringSet(EXCLUDED_FOLDERS, HashSet())!!
        set(excludedFolders) = prefs.edit().remove(EXCLUDED_FOLDERS).putStringSet(EXCLUDED_FOLDERS, excludedFolders).apply()

    fun addExcludedFolder(path: String) {
        addExcludedFolders(HashSet(listOf(path)))
    }

    fun addExcludedFolders(paths: Set<String>) {
        val currExcludedFolders = HashSet(excludedFolders)
        currExcludedFolders.addAll(paths.map { it.removeSuffix("/") })
        excludedFolders = currExcludedFolders.filter { it.isNotEmpty() }.toHashSet()
    }

    fun removeExcludedFolder(path: String) {
        val currExcludedFolders = HashSet(excludedFolders)
        currExcludedFolders.remove(path)
        excludedFolders = currExcludedFolders
    }

    var tintCustomIcons: Boolean
        get() = prefs.getBoolean("bottom_bar_tint_custom_icons", true)
        set(value) = prefs.edit().putBoolean("bottom_bar_tint_custom_icons", value).apply()

    var barLayout: String
        get() = prefs.getString("bottom_bar_layout", BarLayout.DEFAULT) ?: BarLayout.DEFAULT
        set(value) = prefs.edit().putString("bottom_bar_layout", value).apply()

    fun getBarValue(key: String, default: Int) = prefs.getInt("bottom_bar_$key", default)

    fun setBarValue(key: String, value: Int) {
        prefs.edit().putInt("bottom_bar_$key", value).apply()
    }

    fun getTopValue(key: String, default: Int) = prefs.getInt("top_bar_$key", default)

    fun setTopValue(key: String, value: Int) {
        prefs.edit().putInt("top_bar_$key", value).apply()
    }

    var topSortIcon: Int
        get() = prefs.getInt("top_bar_sort_icon", 0)
        set(value) = prefs.edit().putInt("top_bar_sort_icon", value).apply()

    fun resetTopValues() {
        val editor = prefs.edit()
        TopBarStyle.settings.forEach { editor.remove("top_bar_${it.key}") }
        editor.remove("top_bar_sort_icon")
        editor.apply()
    }

    fun getAikuValue(key: String, default: Int) = prefs.getInt("aiku_$key", default)

    fun setAikuValue(key: String, value: Int) {
        prefs.edit().putInt("aiku_$key", value).apply()
    }

    /** The words Aiku says in the player, one list per kind ("play" or "pause"), one word per line. */
    fun getAikuVocab(kind: String): List<String> =
        prefs.getString("aiku_vocab_$kind", null)?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()

    fun setAikuVocab(kind: String, words: List<String>) {
        prefs.edit().putString("aiku_vocab_$kind", words.joinToString("\n")).apply()
    }

    fun resetAikuVocab() {
        prefs.edit().remove("aiku_vocab_play").remove("aiku_vocab_pause").apply()
    }

    fun resetAikuValues(player: Boolean = false) {
        val editor = prefs.edit()
        AikuStyle.allKeys.forEach { editor.remove("aiku_${AikuStyle.key(it, player)}") }
        editor.apply()
    }

    fun getGlassValue(key: String, default: Int) = prefs.getInt("liquid_glass_$key", default)

    fun setGlassValue(key: String, value: Int) {
        prefs.edit().putInt("liquid_glass_$key", value).apply()
    }

    fun resetGlassValues() {
        val editor = prefs.edit()
        LiquidGlass.settings.forEach { editor.remove("liquid_glass_${it.key}") }
        editor.apply()
    }

    fun getAikuGlassValue(key: String, default: Int) = prefs.getInt("aiku_glass_$key", default)

    fun setAikuGlassValue(key: String, value: Int) {
        prefs.edit().putInt("aiku_glass_$key", value).apply()
    }

    fun resetAikuGlassValues() {
        val editor = prefs.edit()
        AikuGlass.settings.forEach { editor.remove("aiku_glass_${it.key}") }
        editor.apply()
    }

    fun getHazeValue(key: String, default: Int) = prefs.getInt("haze_bottom_$key", default)

    fun setHazeValue(key: String, value: Int) {
        prefs.edit().putInt("haze_bottom_$key", value).apply()
    }

    fun getHazeTopValue(key: String, default: Int) = prefs.getInt("haze_top_$key", default)

    fun setHazeTopValue(key: String, value: Int) {
        prefs.edit().putInt("haze_top_$key", value).apply()
    }

    fun getWindowAnimValue(key: String, default: Int) = prefs.getInt("wanim_$key", default)

    fun setWindowAnimValue(key: String, value: Int) {
        prefs.edit().putInt("wanim_$key", value).apply()
    }

    fun resetWindowAnimValues() {
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith("wanim_") }.forEach { editor.remove(it) }
        editor.apply()
    }

    fun getArtistPageValue(key: String, default: Int) = prefs.getInt("artistpage_$key", default)

    fun setArtistPageValue(key: String, value: Int) {
        prefs.edit().putInt("artistpage_$key", value).apply()
    }

    fun resetArtistPageValues() {
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith("artistpage_") }.forEach { editor.remove(it) }
        editor.apply()
    }

    fun resetHazeValues() {
        val editor = prefs.edit()
        HazeBlur.settings.forEach { editor.remove("haze_bottom_${it.key}") }
        HazeBlur.topSettings.forEach { editor.remove("haze_top_${it.key}") }
        editor.apply()
    }

    fun resetBarValues() {
        val editor = prefs.edit()
        BottomBarStyle.settings.forEach { editor.remove("bottom_bar_${it.key}") }
        editor.remove("bottom_bar_layout")
        editor.apply()
    }

    fun getPlayerValue(key: String, default: Int) = prefs.getInt("player_$key", default)

    fun setPlayerValue(key: String, value: Int) {
        prefs.edit().putInt("player_$key", value).apply()
    }

    var useSecondTextColor: Boolean
        get() = prefs.getBoolean("use_second_text_color", false)
        set(value) = prefs.edit().putBoolean("use_second_text_color", value).apply()

    var secondTextColor: Int
        get() = prefs.getInt("second_text_color", 0xFFB45309.toInt())
        set(value) = prefs.edit().putInt("second_text_color", value).apply()

    // Blend effect of the player's primary color (title, buttons, progress) and second text color (artist)
    var blendPrimary: Boolean
        get() = prefs.getBoolean("blend_primary", false)
        set(value) = prefs.edit().putBoolean("blend_primary", value).apply()

    var blendPrimaryDodge: Boolean
        get() = prefs.getBoolean("blend_primary_dodge", false)
        set(value) = prefs.edit().putBoolean("blend_primary_dodge", value).apply()

    var blendPrimaryAlpha: Float
        get() = prefs.getFloat("blend_primary_alpha", 0.78f)
        set(value) = prefs.edit().putFloat("blend_primary_alpha", value).apply()

    var blendPrimaryLevel: Int
        get() = prefs.getInt("blend_primary_level", 170)
        set(value) = prefs.edit().putInt("blend_primary_level", value).apply()

    var blendSecond: Boolean
        get() = prefs.getBoolean("blend_second", false)
        set(value) = prefs.edit().putBoolean("blend_second", value).apply()

    var blendSecondDodge: Boolean
        get() = prefs.getBoolean("blend_second_dodge", false)
        set(value) = prefs.edit().putBoolean("blend_second_dodge", value).apply()

    var blendSecondAlpha: Float
        get() = prefs.getFloat("blend_second_alpha", 0.5f)
        set(value) = prefs.edit().putFloat("blend_second_alpha", value).apply()

    var blendSecondLevel: Int
        get() = prefs.getInt("blend_second_level", 170)
        set(value) = prefs.edit().putInt("blend_second_level", value).apply()

    var playerTintIcons: Boolean
        get() = prefs.getBoolean("player_tint_custom_icons", true)
        set(value) = prefs.edit().putBoolean("player_tint_custom_icons", value).apply()

    var playerIconOrder: String
        get() = prefs.getString("player_icon_order", PlayerStyle.DEFAULT_ORDER) ?: PlayerStyle.DEFAULT_ORDER
        set(value) = prefs.edit().putString("player_icon_order", value).apply()

    var likedTrackIds: Set<String>
        get() = prefs.getStringSet("liked_track_ids", emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet("liked_track_ids", HashSet(value)).apply()

    fun resetPlayerValues() {
        val editor = prefs.edit()
        PlayerStyle.settings.forEach { editor.remove("player_${it.key}") }
        editor.remove("player_icon_order")
        editor.apply()
    }

    fun getCx(key: String, default: Float) = prefs.getFloat("cx_$key", default)

    fun setCx(key: String, value: Float) {
        prefs.edit().putFloat("cx_$key", value).apply()
    }

    fun getCxColor(key: String): Int? = if (prefs.contains("cx_c_$key")) prefs.getInt("cx_c_$key", 0) else null

    fun setCxColor(key: String, value: Int?) {
        val editor = prefs.edit()
        if (value == null) editor.remove("cx_c_$key") else editor.putInt("cx_c_$key", value)
        editor.apply()
    }

    var colorfulXEnabled: Boolean
        get() = prefs.getBoolean("cx_enabled", false)
        set(value) = prefs.edit().putBoolean("cx_enabled", value).apply()

    var cxSourcePreset: Boolean
        get() = prefs.getBoolean("cx_source_preset", false)
        set(value) = prefs.edit().putBoolean("cx_source_preset", value).apply()

    var cxPreset: String
        get() = prefs.getString("cx_preset", "aurora") ?: "aurora"
        set(value) = prefs.edit().putString("cx_preset", value).apply()

    var cxRepeat: Boolean
        get() = prefs.getBoolean("cx_repeat", true)
        set(value) = prefs.edit().putBoolean("cx_repeat", value).apply()

    var cxMotion: Int
        get() = prefs.getInt("cx_motion", 0).coerceIn(0, 1)
        set(value) = prefs.edit().putInt("cx_motion", value).apply()

    var cxDirection: Int
        get() = if (prefs.getInt("cx_direction", 1) < 0) -1 else 1
        set(value) = prefs.edit().putInt("cx_direction", value).apply()

    var cxColorCount: Int
        get() = prefs.getInt("cx_color_count", 3).coerceIn(3, 4)
        set(value) = prefs.edit().putInt("cx_color_count", value.coerceIn(3, 4)).apply()

    var cxFreeze: Boolean
        get() = prefs.getBoolean("cx_freeze", false)
        set(value) = prefs.edit().putBoolean("cx_freeze", value).apply()

    var cxAutoText: Boolean
        get() = prefs.getBoolean("cx_auto_text", true)
        set(value) = prefs.edit().putBoolean("cx_auto_text", value).apply()

    var cxFrameLimit: Int
        get() = prefs.getInt("cx_frame_limit", 60)
        set(value) = prefs.edit().putInt("cx_frame_limit", value).apply()

    var cxSongs: String
        get() = prefs.getString("cx_songs", "{}") ?: "{}"
        set(value) = prefs.edit().putString("cx_songs", value).apply()

    /** Mesh (AMLL) background instead of the ColorfulX one. Not touched by [resetColorfulX]. */
    var meshEnabled: Boolean
        get() = prefs.getBoolean("mesh_enabled", false)
        set(value) = prefs.edit().putBoolean("mesh_enabled", value).apply()

    /** -1 = a random preset for every cover, 0 and up = that one preset. */
    var meshPreset: Int
        get() = prefs.getInt("mesh_preset", -1)
        set(value) = prefs.edit().putInt("mesh_preset", value).apply()

    var meshFlow: Float
        get() = prefs.getFloat("mesh_flow", 1f)
        set(value) = prefs.edit().putFloat("mesh_flow", value).apply()

    /** True when the player takes its colors from an engine: ColorfulX or Mesh. */
    val playerThemeOn: Boolean
        get() = colorfulXEnabled || meshEnabled

    /** Mesh primary color (title, buttons, progress) and second text color (artist). Null = from the cover. */
    var meshPrimaryColor: Int?
        get() = if (prefs.contains("mesh_c_primary")) prefs.getInt("mesh_c_primary", 0) else null
        set(value) = prefs.edit().apply { if (value == null) remove("mesh_c_primary") else putInt("mesh_c_primary", value) }.apply()

    var meshSecondColor: Int?
        get() = if (prefs.contains("mesh_c_second")) prefs.getInt("mesh_c_second", 0) else null
        set(value) = prefs.edit().apply { if (value == null) remove("mesh_c_second") else putInt("mesh_c_second", value) }.apply()

    // Blend effects of the player while Mesh is on. Same meaning as the blend_* settings of ColorfulX.
    var meshBlendPrimary: Boolean
        get() = prefs.getBoolean("mesh_blend_primary", false)
        set(value) = prefs.edit().putBoolean("mesh_blend_primary", value).apply()

    var meshBlendPrimaryDodge: Boolean
        get() = prefs.getBoolean("mesh_blend_primary_dodge", false)
        set(value) = prefs.edit().putBoolean("mesh_blend_primary_dodge", value).apply()

    var meshBlendPrimaryAlpha: Float
        get() = prefs.getFloat("mesh_blend_primary_alpha", 0.78f)
        set(value) = prefs.edit().putFloat("mesh_blend_primary_alpha", value).apply()

    var meshBlendPrimaryLevel: Int
        get() = prefs.getInt("mesh_blend_primary_level", 170)
        set(value) = prefs.edit().putInt("mesh_blend_primary_level", value).apply()

    var meshBlendSecond: Boolean
        get() = prefs.getBoolean("mesh_blend_second", false)
        set(value) = prefs.edit().putBoolean("mesh_blend_second", value).apply()

    var meshBlendSecondDodge: Boolean
        get() = prefs.getBoolean("mesh_blend_second_dodge", false)
        set(value) = prefs.edit().putBoolean("mesh_blend_second_dodge", value).apply()

    var meshBlendSecondAlpha: Float
        get() = prefs.getFloat("mesh_blend_second_alpha", 0.5f)
        set(value) = prefs.edit().putFloat("mesh_blend_second_alpha", value).apply()

    var meshBlendSecondLevel: Int
        get() = prefs.getInt("mesh_blend_second_level", 170)
        set(value) = prefs.edit().putInt("mesh_blend_second_level", value).apply()

    /** Resets the Mesh settings. The enabled switch is kept. */
    fun resetMesh() {
        val editor = prefs.edit()
        prefs.all.keys
            .filter { it.startsWith("mesh_") && it != "mesh_enabled" }
            .forEach { editor.remove(it) }
        editor.apply()
    }

    /** Resets the ColorfulX defaults. The enabled switch and the saved songs are kept. */
    fun resetColorfulX() {
        val editor = prefs.edit()
        prefs.all.keys
            .filter { it.startsWith("cx_") && it != "cx_enabled" && it != "cx_songs" }
            .forEach { editor.remove(it) }
        editor.apply()
    }
}
