package com.ai.tinymodels.core.ui.tiny

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Little things that float around Tiny and say what the face alone cannot. */
enum class TinyEffect { NONE, SOUND, DOTS, SPARKS, CONFETTI, QUESTION, ZZZ, HEARTS, WEIGHTS, PAINT }

/**
 * How Tiny feels. [frameMs] is the shortest time between two drawings: calm moods look just as good
 * with fewer, and cost less battery.
 */
enum class TinyMood(val effect: TinyEffect, val frameMs: Long) {
    IDLE(TinyEffect.NONE, 40),
    LISTENING(TinyEffect.SOUND, 0),
    THINKING(TinyEffect.DOTS, 40),
    TALKING(TinyEffect.NONE, 0),
    HAPPY(TinyEffect.SPARKS, 0),
    CHEER(TinyEffect.CONFETTI, 0),
    CONFUSED(TinyEffect.QUESTION, 40),
    SLEEPY(TinyEffect.ZZZ, 80),
    CURIOUS(TinyEffect.NONE, 40),
    LOVE(TinyEffect.HEARTS, 0),
    READING(TinyEffect.WEIGHTS, 40),
    PAINTING(TinyEffect.PAINT, 40);
}

/** The moment shown when animations are switched off in the phone's settings. */
const val TINY_STILL_MS = 1_000L

/**
 * One moment of Tiny. Lengths are parts of the drawing's size, angles are degrees. Arms hang at 0 and
 * point straight up at 180. Every mood is only a different set of these numbers, so any two can be blended.
 */
data class TinyPose(
    val eyeOpen: Float = 1f,
    /** 0 is an open eye, 1 the upward arc of a smiling one. */
    val eyeArc: Float = 0f,
    val eyeScaleLeft: Float = 1f,
    val eyeScaleRight: Float = 1f,
    val lookX: Float = 0f,
    val lookY: Float = 0f,
    /** -1 is a frown, 1 a wide smile. */
    val mouthCurve: Float = .45f,
    val mouthOpen: Float = 0f,
    val mouthWidth: Float = 1f,
    val lift: Float = 0f,
    val lean: Float = 0f,
    /** Above 1 is wide and low, below 1 tall and thin. */
    val squash: Float = 1f,
    val armLeft: Float = 12f,
    val armRight: Float = 12f,
    val antenna: Float = 0f,
    val glow: Float = .5f,
    val blush: Float = 0f,
    /** How visible the eyebrows are, and how far the right one is raised above the left. */
    val brow: Float = 0f,
    val browLift: Float = 0f,
    /** 1 while Tiny holds a paintbrush. */
    val brush: Float = 0f
)

private fun wave(t: Long, period: Int, shift: Double = 0.0): Float = sin(t * 2 * PI / period + shift).toFloat()

/** 0 to 1 and back once per [period], resting at 0 for the part of it after [active]. */
private fun pulse(t: Long, period: Int, active: Int): Float {
    val at = Math.floorMod(t, period.toLong())
    return if (at >= active) 0f else ((1 - cos(at * 2 * PI / active)) / 2).toFloat()
}

/**
 * Openness of the eyes. The waits differ and some blinks come twice, because an even rhythm looks like a machine.
 */
fun tinyBlink(t: Long): Float {
    val at = Math.floorMod(t, BLINK_CYCLE)
    val nearest = BLINKS.minOf { abs(at - it) }
    return (nearest / BLINK_HALF).coerceIn(0f, 1f)
}

private const val BLINK_CYCLE = 17_300L
private const val BLINK_HALF = 85f
private val BLINKS = longArrayOf(2_900, 6_700, 6_950, 10_100, 14_900)

/** [energy] is how loud the voice is right now, 0 to 1. Only [TinyMood.TALKING] uses it. */
fun tinyPose(mood: TinyMood, t: Long, energy: Float = 0f): TinyPose {
    val breath = wave(t, 3_600)
    val blink = tinyBlink(t)
    val calm = TinyPose(eyeOpen = blink, squash = 1f + .012f * breath, antenna = 4f * wave(t, 4_200), lift = .004f * (1 + breath))
    return when (mood) {
        TinyMood.IDLE -> {
            // Now and then the eyes wander, and the body follows a little later.
            val left = pulse(t, 9_000, 2_400); val right = pulse(t + 4_300, 9_000, 2_000)
            calm.copy(lookX = .7f * (right - left), lean = 2f * (right - left), armLeft = 12f + 2 * breath, armRight = 12f - 2 * breath)
        }
        TinyMood.LISTENING -> calm.copy(
            eyeOpen = 1.12f * blink, lookY = -.15f, lean = 6f + 1.5f * wave(t, 2_600), antenna = -10f + 5f * wave(t, 900),
            glow = .75f + .25f * wave(t, 900), mouthCurve = .3f, mouthWidth = .7f, armRight = 118f, armLeft = 14f
        )
        TinyMood.THINKING -> calm.copy(
            lookX = .55f + .2f * wave(t, 3_000), lookY = -.7f, eyeScaleLeft = .86f, mouthCurve = -.05f, mouthWidth = .6f,
            lean = -4f + 1.5f * wave(t, 2_800), antenna = 9f * wave(t, 1_500), glow = .6f + .4f * wave(t, 620), armRight = 128f + 3 * wave(t, 700),
            brow = 1f, browLift = .5f
        )
        TinyMood.TALKING -> {
            val loud = energy.coerceIn(0f, 1f)
            calm.copy(
                mouthOpen = (.12f + .78f * loud).coerceIn(0f, 1f), mouthCurve = .6f, mouthWidth = 1f - .15f * loud,
                lift = .006f + .018f * loud, lean = 3f * wave(t, 2_300), armLeft = 30f + 16f * wave(t, 1_500), armRight = 34f + 18f * wave(t, 1_900, 1.2),
                glow = .5f + .5f * loud
            )
        }
        TinyMood.HAPPY -> {
            val bounce = abs(wave(t, 1_300))
            calm.copy(
                eyeArc = 1f, mouthCurve = 1f, mouthOpen = .25f, mouthWidth = 1.1f, blush = .9f, lift = .035f * bounce,
                squash = 1.04f - .07f * bounce, lean = 3f * wave(t, 2_600), armLeft = 52f + 14f * wave(t, 650), armRight = 52f - 14f * wave(t, 650),
                antenna = 9f * wave(t, 1_300), glow = .9f
            )
        }
        TinyMood.CHEER -> {
            // A crouch before each jump makes it feel like effort.
            val jump = max(0f, wave(t, 900)); val crouch = max(0f, -wave(t, 900))
            calm.copy(
                eyeArc = 1f, mouthCurve = 1f, mouthOpen = .75f, mouthWidth = 1.15f, blush = 1f, lift = .13f * jump,
                squash = 1f - .1f * jump + .1f * crouch, armLeft = 142f + 20f * wave(t, 450), armRight = 142f - 20f * wave(t, 450),
                antenna = 14f * wave(t, 450), glow = 1f
            )
        }
        TinyMood.CONFUSED -> calm.copy(
            eyeScaleLeft = 1.15f, eyeScaleRight = .78f, lookX = -.2f, mouthCurve = -.45f, mouthWidth = .7f, lean = 9f + 1.5f * wave(t, 3_200),
            antenna = 20f + 3f * wave(t, 2_400), glow = .3f, armRight = 136f + 6f * wave(t, 900), armLeft = 8f,
            brow = 1f, browLift = -1f
        )
        TinyMood.SLEEPY -> calm.copy(
            eyeOpen = .13f + .07f * wave(t, 5_200), mouthCurve = .15f, mouthWidth = .5f, mouthOpen = .14f * max(0f, breath), lift = 0f,
            squash = 1.03f + .025f * breath, lean = 5f * wave(t, 5_200), antenna = 26f + 4f * wave(t, 5_200), glow = .15f, armLeft = 4f, armRight = 4f
        )
        TinyMood.CURIOUS -> {
            val hop = pulse(t, 2_800, 420)
            calm.copy(
                eyeOpen = 1.2f * blink, lookX = .5f * wave(t, 2_800), lookY = -.2f, mouthCurve = .35f, mouthWidth = .75f, mouthOpen = .12f,
                lean = 5f * wave(t, 2_800), lift = .035f * hop, antenna = -6f + 8f * wave(t, 700), glow = .8f, armLeft = 24f, armRight = 24f
            )
        }
        TinyMood.LOVE -> calm.copy(
            eyeArc = 1f, mouthCurve = .9f, blush = 1f, lean = 7f * wave(t, 1_900), lift = .012f * abs(wave(t, 950)), glow = .9f,
            antenna = 10f * wave(t, 950), armLeft = 78f + 5f * wave(t, 950), armRight = 78f + 5f * wave(t, 950)
        )
        // Eyes run along lines of a page.
        TinyMood.READING -> calm.copy(
            lookX = .8f * wave(t, 2_640), lookY = .35f, mouthCurve = .2f, mouthWidth = .7f, antenna = 6f * wave(t, 1_400), glow = .7f,
            armLeft = 40f, armRight = 40f
        )
        TinyMood.PAINTING -> {
            val stroke = wave(t, 1_100)
            calm.copy(
                lookX = .6f + .25f * stroke, lookY = .1f, mouthCurve = .5f, mouthWidth = .7f, mouthOpen = .1f, lean = 4f + 2f * stroke,
                armRight = 92f + 20f * stroke, armLeft = 34f, antenna = 7f * stroke, glow = .8f, brush = 1f
            )
        }
    }
}

/** Halfway between two moments. [progress] may pass 1 for a moment: that is the bounce of a spring. */
fun blend(from: TinyPose, to: TinyPose, progress: Float): TinyPose {
    if (progress == 0f) return from
    if (progress == 1f) return to
    fun mix(a: Float, b: Float) = a + (b - a) * progress
    return TinyPose(
        mix(from.eyeOpen, to.eyeOpen).coerceAtLeast(0f), mix(from.eyeArc, to.eyeArc).coerceIn(0f, 1f),
        mix(from.eyeScaleLeft, to.eyeScaleLeft), mix(from.eyeScaleRight, to.eyeScaleRight), mix(from.lookX, to.lookX), mix(from.lookY, to.lookY),
        mix(from.mouthCurve, to.mouthCurve), mix(from.mouthOpen, to.mouthOpen).coerceIn(0f, 1f), mix(from.mouthWidth, to.mouthWidth),
        mix(from.lift, to.lift), mix(from.lean, to.lean), mix(from.squash, to.squash), mix(from.armLeft, to.armLeft), mix(from.armRight, to.armRight),
        mix(from.antenna, to.antenna), mix(from.glow, to.glow).coerceIn(0f, 1f), mix(from.blush, to.blush).coerceIn(0f, 1f),
        mix(from.brow, to.brow).coerceIn(0f, 1f), mix(from.browLift, to.browLift), mix(from.brush, to.brush).coerceIn(0f, 1f)
    )
}

/** The same feeling with a third of the movement; blinking and talking stay as they are. */
internal fun calmer(pose: TinyPose, mood: TinyMood): TinyPose =
    blend(tinyPose(mood, TINY_STILL_MS), pose, .34f).copy(eyeOpen = pose.eyeOpen, mouthOpen = pose.mouthOpen)

private val REACTIONS = listOf(TinyMood.HAPPY, TinyMood.CURIOUS, TinyMood.LOVE, TinyMood.CHEER)

/** What Tiny does when touched for the [count]th time. */
fun tinyReaction(count: Int): TinyMood = REACTIONS[Math.floorMod(count, REACTIONS.size)]
