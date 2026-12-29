package com.ai.tinymodels.core.ui.tiny

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Little things that float around Tiny and say what the face alone cannot. */
enum class TinyEffect { NONE, SOUND, DOTS, SPARKS, CONFETTI, QUESTION, ZZZ, HEARTS, WEIGHTS, PAINT, ALERT, SWEAT, BULB }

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
    PAINTING(TinyEffect.PAINT, 40),
    WAVING(TinyEffect.NONE, 0),
    SURPRISED(TinyEffect.ALERT, 0),
    WORRIED(TinyEffect.SWEAT, 40),
    POINTING(TinyEffect.BULB, 40);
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
    val brush: Float = 0f,
    /** 0 is a wide smile, 1 a round "oh". */
    val mouthRound: Float = 0f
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

private class Sound(val open: Float, val width: Float, val round: Float)

/** ah, ee, oh, m, eh, oo, ee, aw: enough for a mouth that seems to say words. The order never lines up with a real one, and nobody notices. */
private val SOUNDS = listOf(
    Sound(.95f, 1.15f, 0f), Sound(.45f, 1.4f, 0f), Sound(.85f, .75f, 1f), Sound(.1f, 1.05f, 0f),
    Sound(.7f, 1.25f, 0f), Sound(.6f, .65f, 1f), Sound(.35f, 1.35f, 0f), Sound(.9f, 1f, .35f)
)
private const val SOUND_MS = 165L

private fun tinySound(t: Long): Sound {
    val at = Math.floorMod(t, SOUND_MS * SOUNDS.size)
    val index = (at / SOUND_MS).toInt()
    val part = (at % SOUND_MS).toFloat() / SOUND_MS
    val ease = part * part * (3 - 2 * part)
    val a = SOUNDS[index]; val b = SOUNDS[(index + 1) % SOUNDS.size]
    return Sound(a.open + (b.open - a.open) * ease, a.width + (b.width - a.width) * ease, a.round + (b.round - a.round) * ease)
}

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
            // A pause in the voice still measures a little, and there the mouth has to be shut.
            val loud = ((energy - .15f) / .5f).coerceIn(0f, 1f)
            val sound = tinySound(t)
            // One hand explains, then the other. Two at once look like flapping.
            val right = pulse(t, 4_600, 2_300); val left = pulse(t + 2_300, 4_600, 2_300)
            val beat = 7f * wave(t, 520)
            calm.copy(
                mouthOpen = sound.open * loud, mouthRound = sound.round * loud, mouthWidth = 1.12f + (sound.width - 1.12f) * loud, mouthCurve = .65f,
                lookX = .28f * (right - left), lookY = -.12f + .2f * wave(t, 1_150) * loud, lean = 2.6f * (right - left) + .8f * wave(t, 1_300),
                armRight = 14f + (90f + beat) * right, armLeft = 14f + (90f + beat) * left, antenna = 5f * wave(t, 1_300), glow = .5f + .5f * loud, blush = .45f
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
        TinyMood.WAVING -> calm.copy(
            eyeArc = .9f * pulse(t, 2_400, 1_100), mouthCurve = 1f, mouthOpen = .3f, mouthWidth = 1.1f, blush = .7f, lean = 3f * wave(t, 1_100),
            armRight = 148f + 22f * wave(t, 550), armLeft = 16f, antenna = 9f * wave(t, 1_100), glow = .9f, lift = .012f * abs(wave(t, 1_100))
        )
        // One start, and then smaller ones as the news sinks in.
        TinyMood.SURPRISED -> {
            val start = pulse(t, 1_500, 420)
            calm.copy(
                eyeOpen = 1.17f + .1f * start, lookY = .25f, mouthOpen = .6f, mouthRound = 1f, mouthWidth = .7f, lift = .075f * start, squash = 1f - .07f * start,
                armLeft = 78f + 26f * start, armRight = 78f + 26f * start, antenna = -16f * start + 3f * wave(t, 700), glow = .6f + .4f * start, brow = 1f, browLift = .2f
            )
        }
        // Both hands at the head, eyes going back and forth over the board.
        TinyMood.WORRIED -> calm.copy(
            lookX = .55f * wave(t, 1_900), lookY = .45f, mouthCurve = -.35f, mouthWidth = .6f, lean = 2.5f * wave(t, 1_900), antenna = 14f + 3f * wave(t, 420),
            glow = .35f + .2f * wave(t, 640), armLeft = 156f + 4f * wave(t, 420), armRight = 156f - 4f * wave(t, 420), brow = 1f, browLift = -.25f
        )
        // The board is below and to the left, on a phone held either way.
        TinyMood.POINTING -> {
            val poke = pulse(t, 1_300, 700)
            calm.copy(
                lookX = -.6f, lookY = .55f, mouthCurve = .9f, mouthOpen = .15f, lean = -5f - 2.5f * poke, armLeft = 48f + 16f * poke, armRight = 26f,
                antenna = -8f + 6f * wave(t, 900), glow = .7f + .3f * poke, brow = .8f, browLift = .5f, lift = .01f * poke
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
        mix(from.brow, to.brow).coerceIn(0f, 1f), mix(from.browLift, to.browLift), mix(from.brush, to.brush).coerceIn(0f, 1f),
        mix(from.mouthRound, to.mouthRound).coerceIn(0f, 1f)
    )
}

/** The same feeling with a third of the movement; blinking and talking stay as they are. */
internal fun calmer(pose: TinyPose, mood: TinyMood): TinyPose =
    blend(tinyPose(mood, TINY_STILL_MS), pose, .34f)
        .copy(eyeOpen = pose.eyeOpen, mouthOpen = pose.mouthOpen, mouthRound = pose.mouthRound, mouthWidth = pose.mouthWidth)

private val REACTIONS = listOf(TinyMood.HAPPY, TinyMood.CURIOUS, TinyMood.LOVE, TinyMood.CHEER)

/** What Tiny does when touched for the [count]th time. */
fun tinyReaction(count: Int): TinyMood = REACTIONS[Math.floorMod(count, REACTIONS.size)]
