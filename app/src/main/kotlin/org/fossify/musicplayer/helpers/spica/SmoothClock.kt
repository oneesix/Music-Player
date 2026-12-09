/*
 * Lyrics clock ported from SPICaMusic (ui/player/LyricsPanel.kt).
 *
 * MIT License
 *
 * Copyright (c) 2024 杨为智
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */
package org.fossify.musicplayer.helpers.spica

import kotlin.math.abs

/**
 * Keeps running between player updates and is gently pulled to the real position, so animations
 * don't step. A big jump (seek) snaps.
 */
class SmoothClock {
    private var smoothMs = 0.0
    private var lastNanos = 0L
    private var pendingMs = -1L
    private var pendingUntilNanos = 0L

    /**
     * A seek was just requested. The player reports the old position for a moment, so until it gets
     * near the target (or a short timeout) the clock runs on its own from the target.
     */
    fun expectSeek(targetMs: Long) {
        smoothMs = targetMs.toDouble()
        pendingMs = targetMs
        pendingUntilNanos = System.nanoTime() + PENDING_NANOS
        lastNanos = 0L
    }

    fun time(rawSampleMs: Long, playing: Boolean, speed: Float): Long {
        val nanos = System.nanoTime()
        val sampleMs = rawSampleMs
        if (pendingMs >= 0) {
            if (abs(rawSampleMs - pendingMs) < ARRIVED_MS || nanos > pendingUntilNanos) {
                pendingMs = -1L
            } else {
                // Stale sample: follow our own clock instead.
                if (playing && lastNanos != 0L) {
                    smoothMs += ((nanos - lastNanos) / 1_000_000.0).coerceAtMost(MAX_FRAME_MS) * speed
                }
                lastNanos = if (playing) nanos else 0L
                return smoothMs.toLong()
            }
        }
        // Several reads within one frame get the same value.
        if (playing && lastNanos != 0L && nanos - lastNanos < SAME_FRAME_NANOS) return smoothMs.toLong()
        if (playing) {
            val frameMs = if (lastNanos == 0L) 0.0 else (nanos - lastNanos) / 1_000_000.0
            smoothMs += frameMs.coerceAtMost(MAX_FRAME_MS) * speed
            val error = sampleMs - smoothMs
            smoothMs = if (abs(error) > SNAP_MS) sampleMs.toDouble() else smoothMs + error * PULL
            lastNanos = nanos
        } else {
            smoothMs = sampleMs.toDouble()
            lastNanos = 0L
        }
        return smoothMs.toLong()
    }

    private companion object {
        const val SAME_FRAME_NANOS = 4_000_000L
        const val MAX_FRAME_MS = 100.0
        const val SNAP_MS = 250.0
        // Gentle: the real player position moves in small steps, a strong pull would pass them on.
        const val PULL = 0.06
        const val PENDING_NANOS = 1_000_000_000L
        const val ARRIVED_MS = 500L
    }
}
