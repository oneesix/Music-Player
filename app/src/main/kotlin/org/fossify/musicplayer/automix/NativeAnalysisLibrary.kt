package org.fossify.musicplayer.automix

/** Loads the analyser's native library once. A missing library switches Automix off rather than crashing. */
object NativeAnalysisLibrary {

    const val LIBRARY_NAME = "automix_analysis"

    val available: Boolean by lazy {
        runCatching { System.loadLibrary(LIBRARY_NAME) }
            .onFailure { AnalysisLog.warn("Analysis library unavailable; Automix will not run", it) }
            .isSuccess
    }
}
