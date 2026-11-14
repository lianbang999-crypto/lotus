package org.foyue.lotus.ui

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween

/*
 * The app's one beat: Android's short animation time, which Lifebear uses for every page (200 ms, decelerating).
 * Pages move on it, and so does whatever answers a touch on a page (a tag turning over, a word coming up, a coin
 * leaving the purse), so that the whole app keeps one time. Longer movements are a whole number of beats.
 */

const val BEAT_MS = 200

/**
 * A place in a game is walked to, not paged to: the 放生池's market and map open out of what was touched (the pail,
 * the jar, the signpost, the stall) and fold back into it at a breath, slower than the beat, as a scene changes.
 */
const val BREATH_MS = 360

/** Lifebear's decelerate_cubic: quick away, settling at the end. */
val Decelerate = Easing { t -> 1f - (1f - t) * (1f - t) * (1f - t) }

/** [beats] of the app's beat, settling as Lifebear's pages do. */
fun <T> beat(beats: Int = 1): TweenSpec<T> = tween(BEAT_MS * beats, easing = Decelerate)
