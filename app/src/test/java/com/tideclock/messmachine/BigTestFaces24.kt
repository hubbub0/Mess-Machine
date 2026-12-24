package com.tideclock.messmachine

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.tideclock.messmachine.ui.FaceLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * MM-P234 (Dec 24): the four Face skins are Tyler's approved drawings. Each skin is opened, photographed (compare
 * dec24-face-<skin> with tools/faces' PNGs), and every part is touched in the middle of its touch area: it must be the
 * part that answers (the right drum, row, eye, octave, Hold, Rec, Play, strum and so on).
 */
class BigTestFaces24 : BigTestBase() {

    private val skins = listOf("shed", "runny", "door", "root")

    private fun openFace() {
        tab("Pads")
        rule.runOnUiThread { state.face.show(true) }; settle()
        rule.onNodeWithTag("face").assertExists()
        waitFor("the face's sounds on pads") { FaceState.SOUNDS.all { state.face.padOf(it.id) >= 0 } }
    }

    private fun wear(id: String) {
        at("face-skin").performClick(); settle()
        at("face-skin-$id").performClick(); settle()
        assertEquals(id, state.face.skin)
    }

    private fun press(z: String, slide: Offset = Offset.Zero, check: () -> Unit) {
        val p = facePos(z)
        rule.onNodeWithTag("face").performTouchInput { down(p); if (slide != Offset.Zero) { advanceEventTime(30); moveBy(slide) } }
        settle()
        check()
        rule.onNodeWithTag("face").performTouchInput { advanceEventTime(40); up() }
        settle()
    }

    private fun hitAt(id: String) = state.face.hitAt[id] ?: 0L

    /** Every part on the skin on screen answers a touch in the middle of its area. */
    private fun everyPartAnswers(skin: String) {
        val f = state.face
        val n = f.teethNotes().size
        val zs = FaceLayout.zonesFor(skin, n)
        assertEquals("$skin keeps every part", FaceLayout.zones(n).map { it.id }.toSet(), zs.map { it.id }.toSet())
        // each area's middle belongs to that part (no other part is tried first there)
        for (z in zs) assertEquals("$skin: the middle of ${z.id} is ${z.id}", z.id, FaceLayout.hit(zs, z.center.x, z.center.y)?.id)

        // Rec, Play, the eye gadgets and the fillings switch, and switch back
        val rec = state.live.rec
        faceTap("rec"); assertNotEquals("$skin: Rec", rec, state.live.rec); faceTap("rec"); assertEquals(rec, state.live.rec)
        val playing = state.playing
        faceTap("play"); assertNotEquals("$skin: Play", playing, state.playing); faceTap("play"); waitFor("the loop to stop") { state.playing == playing }
        for ((e, z) in listOf(0 to "gadget-l", 1 to "gadget-r")) {
            val was = f.eyeHold[e].value
            faceTap(z); assertNotEquals("$skin: $z holds its eye", was, f.eyeHold[e].value); faceTap(z); assertEquals(was, f.eyeHold[e].value)
        }
        for ((row, z) in listOf(0 to "fill-up", 1 to "fill-low")) {
            val was = f.rowHold[row].value
            faceTap(z); assertNotEquals("$skin: $z holds its row", was, f.rowHold[row].value); faceTap(z); assertEquals(was, f.rowHold[row].value)
        }
        // the teeth: the right row sounds while held
        press("teeth-up") { assertTrue("$skin: teeth-up plays the upper row (${f.teethDown.toList()})", f.teethDown.isNotEmpty() && f.teethDown.all { it / 100 == 0 }) }
        press("teeth-low") { assertTrue("$skin: teeth-low plays the lower row (${f.teethDown.toList()})", f.teethDown.isNotEmpty() && f.teethDown.all { it / 100 == 1 }) }
        // the eyes: each sounds while touched (Hold keeps it), a quick tap stops it; the bag is an octave down, the lid up
        for ((e, s) in listOf(0 to "l", 1 to "r")) {
            press("eye-$s") { assertTrue("$skin: eye-$s sounds", f.eyeOn[e].value) }
            if (f.eyeOn[e].value) { faceTap("eye-$s") }
            assertTrue("$skin: a quick tap stops eye-$s", !f.eyeOn[e].value)
            val oct = f.eyeOct[e].intValue
            faceTap("bag-$s"); assertEquals("$skin: bag-$s is an octave down", (oct - 1).coerceAtLeast(-2), f.eyeOct[e].intValue)
            faceTap("lid-$s"); assertEquals("$skin: lid-$s is an octave up", oct, f.eyeOct[e].intValue)
        }
        // the drums and the five strands play their own sound
        for (z in listOf("nose", "nostril-l", "nostril-r", "cheek-l", "cheek-r") + (0 until 5).map { "hair-$it" }) {
            val t = hitAt(z)
            hushEngine(); faceTap(z)
            assertTrue("$skin: $z plays", hitAt(z) > t && loudest(4096) > .0005f)
        }
        // the mustache: halves an octave while held, the middle bends
        press("stache-l") { assertTrue("$skin: stache-l", f.octHeld[0].value && !f.octHeld[1].value) }
        press("stache-r") { assertTrue("$skin: stache-r", f.octHeld[1].value && !f.octHeld[0].value) }
        press("stache-m", slide = Offset(40f, 0f)) { assertTrue("$skin: stache-m bends (${f.bend})", f.bend > 0f) }
        // the brows
        press("brow-l") { assertTrue("$skin: brow-l", f.brow[0].value != null && f.brow[1].value == null) }
        press("brow-r") { assertTrue("$skin: brow-r", f.brow[1].value != null && f.brow[0].value == null) }
        // the beard (cables, drool, tongue, roots) strums
        run { val t = hitAt("beard"); faceTap("beard"); assertTrue("$skin: the beard strums", hitAt("beard") > t) }
        // the ears: the right one plays back the left one's take (none yet, so it says so); the left one starts a take
        run {
            val t = hitAt("ear-r"); val said = state.toastId; faceTap("ear-r")
            assertTrue("$skin: ear-r answers", hitAt("ear-r") > t || state.toastId > said)
            val said2 = state.toastId
            press("ear-l") { assertTrue("$skin: ear-l starts a take", state.askMicFor >= 0 || f.earRecording() || state.toastId > said2) }
            rule.runOnUiThread { state.stopAnyTake(); state.askMicFor = -1 }; settle()
        }
        // the lips (hold areas for the rows' sounds): in Edit a tap picks the row's sound
        at("face-edit").performClick(); settle()
        for (z in listOf("lip-up", "lip-up-r", "lip-up-m", "lip-low", "lip-low-r", "lip-low-m")) {
            faceTap(z)
            assertEquals("$skin: $z picks its row's sound", if (z.startsWith("lip-up")) "teeth-up" else "teeth-low", f.picking)
            rule.runOnUiThread { f.picking = null }; settle()
        }
        at("face-edit").performClick(); settle()
        rule.runOnUiThread { f.letGoAll() }; settle()
    }

    @Test fun dec24FacesDrawn() {
        openFace()
        for (id in skins) {
            wear(id)
            shot("dec24-face-$id")
            everyPartAnswers(id)
        }
        // every reaction at once, frozen at its brightest (hit times set ahead of the clock), on each drawing:
        // a tooth lit lime, drums, a strand, a strum, a brow up, an octave held, the octave taps, an eye's octave, Rec
        val f = state.face
        for (id in skins) {
            wear(id)
            rule.runOnUiThread {
                val later = state.nanoTime() + 30_000_000_000L
                for (k in listOf("cheek-r", "cheek-l", "nose", "nostril-l", "hair-1", "beard", "lidUp0", "lidLow1")) f.hitAt[k] = later
                f.strumTier = 2; f.brow[0].value = .95f; f.octHeld[1].value = true; f.eyeOct[1].intValue = 1; f.rec(); f.wake()
            }
            settle()
            press("teeth-up") { shot("dec24-face-$id-lit") }
            rule.runOnUiThread { f.hitAt.clear(); f.strumTier = -1; f.brow[0].value = null; f.octHeld[1].value = false; f.eyeOct[1].intValue = 0; f.rec() }
            settle()
        }
    }

    /** The folded Fold's cover screen. */
    @Config(qualifiers = "w344dp-h882dp-xhdpi")
    @Test fun dec24FacesFolded() {
        openFace()
        for (id in skins) { wear(id); shot("dec24-face-$id-344") }
        val n = state.face.teethNotes().size
        for (id in skins) for (z in FaceLayout.zonesFor(id, n)) rule.onNodeWithTag("face-${z.id}").assertExists()
    }

    /** A wide screen: the face keeps its shape, centred. */
    @Config(qualifiers = "w840dp-h900dp-xhdpi")
    @Test fun dec24FacesWide() {
        openFace()
        for (id in skins) { wear(id); shot("dec24-face-$id-wide") }
        wear("root")
        hushEngine(); faceTap("nose"); assertTrue("the nose plays on a wide screen", loudest(4096) > .0005f)
    }
}
