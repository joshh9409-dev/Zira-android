package com.nexoron.zira.avatar

import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.max
import kotlin.math.min

/**
 * Engine-neutral animation controller for Zira's GLB.
 * Connect ZiraAvatarRig to the bone/morph APIs of the Android 3D renderer.
 * The current GLB has a Head bone but no facial morph targets. Configure morph
 * indices only after blink and mouth-shape targets have been added to the mesh.
 */
interface ZiraAvatarRig {
    fun setBoneRotationEulerDegrees(boneName: String, x: Float, y: Float, z: Float)
    fun setMorphWeight(index: Int, weight: Float)
    fun hasMorph(index: Int): Boolean
}

data class ZiraFaceMorphs(
    val blinkLeft: Int? = null,
    val blinkRight: Int? = null,
    val mouthOpen: Int? = null
)

class ZiraAvatarController(
    private val rig: ZiraAvatarRig,
    private val morphs: ZiraFaceMorphs = ZiraFaceMorphs()
) {
    private var elapsed = 0f
    private var blinkPhase = 0f
    private var blinkActive = false
    private var nextBlinkAt = 3.2f

    /** Call once per rendered frame. speechLevel must be 0..1 from audio RMS/viseme analysis. */
    fun update(deltaSeconds: Float, speechLevel: Float = 0f, isSpeaking: Boolean = false) {
        val dt = deltaSeconds.coerceIn(0f, 0.05f)
        elapsed += dt

        // Restrained idle motion. Existing GLB idle clip can run alongside this only
        // if the renderer blends bone tracks rather than replacing them.
        val breath = sin((elapsed * 2.0f).toDouble()).toFloat()
        val headTurn = sin((elapsed * 0.42f).toDouble()).toFloat()
        rig.setBoneRotationEulerDegrees(
            boneName = "Head",
            x = breath * 0.7f,
            y = headTurn * 3.0f,
            z = sin((elapsed * 0.31f).toDouble()).toFloat() * 0.6f
        )

        updateBlink(dt)
        val mouth = if (isSpeaking) speechLevel.coerceIn(0f, 1f) else 0f
        morphs.mouthOpen?.takeIf(rig::hasMorph)?.let { rig.setMorphWeight(it, mouth) }
    }

    private fun updateBlink(dt: Float) {
        if (!blinkActive && elapsed >= nextBlinkAt) {
            blinkActive = true
            blinkPhase = 0f
        }
        if (!blinkActive) return

        blinkPhase += dt
        // 160 ms close + 180 ms reopen, smooth triangular envelope.
        val t = (blinkPhase / 0.34f).coerceIn(0f, 1f)
        val amount = if (t < 0.47f) t / 0.47f else (1f - t) / 0.53f
        val weight = amount.coerceIn(0f, 1f)
        morphs.blinkLeft?.takeIf(rig::hasMorph)?.let { rig.setMorphWeight(it, weight) }
        morphs.blinkRight?.takeIf(rig::hasMorph)?.let { rig.setMorphWeight(it, weight) }
        if (blinkPhase >= 0.34f) {
            blinkActive = false
            nextBlinkAt = elapsed + 2.4f + (sin((elapsed * 1.7f).toDouble()).toFloat() + 1f) * 1.3f
            morphs.blinkLeft?.takeIf(rig::hasMorph)?.let { rig.setMorphWeight(it, 0f) }
            morphs.blinkRight?.takeIf(rig::hasMorph)?.let { rig.setMorphWeight(it, 0f) }
        }
    }

    fun reset() {
        elapsed = 0f
        blinkPhase = 0f
        blinkActive = false
        nextBlinkAt = 3.2f
        listOfNotNull(morphs.blinkLeft, morphs.blinkRight, morphs.mouthOpen)
            .filter(rig::hasMorph).forEach { rig.setMorphWeight(it, 0f) }
        rig.setBoneRotationEulerDegrees("Head", 0f, 0f, 0f)
    }
}
