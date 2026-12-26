package com.ai.tinymodels.core.ui.tiny

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TinyPoseTest {
    private val times = 0L..12_000L step 23

    @Test
    fun `every mood stays inside its canvas at any moment`() {
        for (mood in TinyMood.entries) for (t in times) {
            val pose = tinyPose(mood, t, energy = (t % 100) / 100f)
            assertTrue("$mood eyes ${pose.eyeOpen}", pose.eyeOpen in 0f..1.3f)
            assertTrue("$mood mouth ${pose.mouthOpen}", pose.mouthOpen in 0f..1f)
            assertTrue("$mood lift ${pose.lift}", pose.lift in -.02f..0.16f)
            assertTrue("$mood lean ${pose.lean}", abs(pose.lean) <= 14f)
            assertTrue("$mood look", abs(pose.lookX) <= 1f && abs(pose.lookY) <= 1f)
            assertTrue("$mood squash ${pose.squash}", pose.squash in .85f..1.15f)
        }
    }

    @Test
    fun `movement has no jumps`() {
        for (mood in TinyMood.entries) for (t in 0L..12_000L step 16) {
            val a = tinyPose(mood, t); val b = tinyPose(mood, t + 16)
            assertTrue("$mood lift at $t", abs(a.lift - b.lift) < .02f)
            assertTrue("$mood arms at $t", abs(a.armRight - b.armRight) < 14f && abs(a.armLeft - b.armLeft) < 14f)
            assertTrue("$mood lean at $t", abs(a.lean - b.lean) < 3f)
            assertTrue("$mood look at $t", abs(a.lookX - b.lookX) < .35f)
        }
    }

    @Test
    fun `each mood can be told from the others in a still picture`() {
        val still = TinyMood.entries.associateWith { tinyPose(it, TINY_STILL_MS).copy(lift = 0f, lean = 0f) }
        for ((mood, pose) in still) for ((other, otherPose) in still) {
            if (mood == other) continue
            val different = pose != otherPose || mood.effect != other.effect
            assertTrue("$mood looks like $other", different)
        }
        assertEquals("Eyes must be open in the still picture", 1f, still.getValue(TinyMood.IDLE).eyeOpen, .05f)
    }

    @Test
    fun `happy eyes are arcs, sleepy eyes are nearly shut and curious eyes are wide`() {
        assertTrue(tinyPose(TinyMood.HAPPY, 500).eyeArc > .9f)
        assertTrue(times.all { tinyPose(TinyMood.SLEEPY, it).eyeOpen < .3f })
        assertTrue(tinyPose(TinyMood.CURIOUS, 500).eyeOpen > 1.05f)
        assertTrue(tinyPose(TinyMood.CONFUSED, 500).run { eyeScaleLeft != eyeScaleRight && mouthCurve < 0f })
    }

    @Test
    fun `the mouth follows the voice`() {
        assertTrue("open in silence", talk(0f).all { it.mouthOpen < .06f })
        assertTrue(talk(1f).maxOf { it.mouthOpen } > talk(.35f).maxOf { it.mouthOpen } + .2f)
        // Only talking listens to it.
        assertEquals(tinyPose(TinyMood.IDLE, 400, 0f), tinyPose(TinyMood.IDLE, 400, 1f))
    }

    private fun talk(energy: Float) = (0L..6_000L step 16).map { tinyPose(TinyMood.TALKING, it, energy) }

    @Test
    fun `talking forms different sounds and closes between them`() {
        val second = talk(.6f).take(90)
        assertTrue("never closes", second.any { it.mouthOpen < .2f })
        assertTrue("never opens", second.any { it.mouthOpen > .6f })
        assertTrue("no round sound", second.any { it.mouthRound > .8f })
        assertTrue("no wide sound", second.any { it.mouthRound < .1f && it.mouthWidth > 1.2f })
        assertTrue("jumps", talk(.6f).zipWithNext().all { (a, b) -> abs(a.mouthOpen - b.mouthOpen) < .2f && abs(a.mouthRound - b.mouthRound) < .25f })
    }

    @Test
    fun `talking uses one hand at a time, and both of them in turn`() {
        val poses = talk(.6f)
        assertTrue(poses.none { it.armLeft > 45f && it.armRight > 45f })
        assertTrue(poses.any { it.armLeft > 80f } && poses.any { it.armRight > 80f })
    }

    @Test
    fun `a calmer Tiny still forms its words`() {
        val pose = tinyPose(TinyMood.TALKING, 330, .7f); val calm = calmer(pose, TinyMood.TALKING)
        assertEquals(listOf(pose.mouthOpen, pose.mouthRound, pose.mouthWidth), listOf(calm.mouthOpen, calm.mouthRound, calm.mouthWidth))
    }

    @Test
    fun `blinks are short, uneven and sometimes double`() {
        val shut = (0L..60_000L).filter { tinyBlink(it) < .1f }
        assertTrue("never blinks", shut.isNotEmpty())
        val starts = shut.filterIndexed { index, t -> index == 0 || t - shut[index - 1] > 1 }
        val gaps = starts.zipWithNext { a, b -> b - a }
        assertTrue("too often: ${gaps.min()}", gaps.count { it < 600 } in 1..gaps.size / 2)
        assertTrue("clockwork", gaps.filter { it > 600 }.toSet().size > 2)
        assertTrue("closed for ${shut.size} of 60000 ms", shut.size < 1_200)
    }

    @Test
    fun `changing the mood blends from one pose to the next`() {
        val from = tinyPose(TinyMood.IDLE, 100); val to = tinyPose(TinyMood.CHEER, 100)
        assertEquals(from, blend(from, to, 0f))
        assertEquals(to, blend(from, to, 1f))
        val half = blend(from, to, .5f)
        assertEquals((from.armLeft + to.armLeft) / 2, half.armLeft, .01f)
        assertNotEquals(from, half)
    }

    @Test
    fun `calm moods redraw less often to save battery`() {
        assertTrue(TinyMood.IDLE.frameMs >= 32)
        assertTrue(TinyMood.SLEEPY.frameMs >= 50)
        assertEquals(0L, TinyMood.CHEER.frameMs)
        assertEquals(0L, TinyMood.TALKING.frameMs)
    }

    @Test
    fun `touching Tiny gives a different short reaction each time`() {
        val reactions = (0 until 8).map { tinyReaction(it) }
        assertTrue(reactions.zipWithNext().all { (a, b) -> a != b })
        assertTrue(reactions.toSet().size >= 3)
        assertTrue(TinyMood.SLEEPY !in reactions && TinyMood.CONFUSED !in reactions)
    }
}
