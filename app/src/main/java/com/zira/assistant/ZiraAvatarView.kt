package com.zira.assistant

import android.content.Context
import android.view.Choreographer
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import com.google.android.filament.Renderer
import com.google.android.filament.utils.ModelViewer
import com.google.android.filament.utils.Utils
import java.nio.ByteBuffer

/** Owns one Filament viewer per attachment. ModelViewer destroys its engine on texture detach. */
class ZiraAvatarView(context: Context, private val onError: (String) -> Unit) :
    FrameLayout(context), Choreographer.FrameCallback {
    private var viewer: ModelViewer? = null
    private var texture: TextureView? = null
    private var running = false
    private var startNanos = 0L
    private var lastNanos = 0L
    private val choreographer = Choreographer.getInstance()

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (viewer != null) return
        try {
            Utils.init()
            val surface = TextureView(context)
            texture = surface
            addView(surface, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            val model = ModelViewer(surface)
            viewer = model
            surface.setOnTouchListener(model)
            model.renderer.clearOptions = Renderer.ClearOptions().apply {
                clear = true
                clearColor = floatArrayOf(0.004f, 0.012f, 0.025f, 1.0f)
            }
            // Bring the default directional light towards the avatar's front.
            val lights = model.engine.lightManager
            lights.setDirection(lights.getInstance(model.light), -0.3f, -0.6f, -0.7f)
            val bytes = context.assets.open("zira.glb").use { it.readBytes() }
            val buffer = ByteBuffer.allocateDirect(bytes.size)
            buffer.put(bytes)
            buffer.flip()
            model.loadModelGlb(buffer)
            check(model.asset != null) { "Filament could not load the Zira asset" }
            model.transformToUnitCube()
            startNanos = 0L
            lastNanos = 0L
            updateRunning()
        } catch (error: Exception) {
            stopFrames()
            onError("3D preview unavailable: ${error.message ?: error.javaClass.simpleName}")
        } catch (error: LinkageError) {
            stopFrames()
            onError("3D renderer unavailable on this device.")
        }
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (viewer != null) updateRunning()
    }

    private fun updateRunning() {
        val shouldRun = isAttachedToWindow && windowVisibility == View.VISIBLE && viewer != null
        if (shouldRun && !running) {
            running = true
            choreographer.postFrameCallback(this)
        } else if (!shouldRun) stopFrames()
    }

    private fun stopFrames() {
        running = false
        choreographer.removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        val model = viewer ?: return
        if (!running || !isAttachedToWindow) return
        if (!InteractionGuard.unlocked(context)) {
            if (running) choreographer.postFrameCallback(this)
            return
        }
        try {
            // 30 fps to reduce thermal and battery load on a foldable.
            if (lastNanos == 0L || frameTimeNanos - lastNanos >= (if (InteractionGuard.conserve(context)) 100_000_000L else 33_000_000L)) {
                if (startNanos == 0L) startNanos = frameTimeNanos
                lastNanos = frameTimeNanos
                model.animator?.let { animator ->
                    if (animator.animationCount > 0) {
                        val duration = animator.getAnimationDuration(0)
                        if (duration > 0f) {
                            val seconds = (frameTimeNanos - startNanos) / 1_000_000_000f
                            animator.applyAnimation(0, seconds % duration)
                            animator.updateBoneMatrices()
                        }
                    }
                }
                model.render(frameTimeNanos)
            }
            if (running) choreographer.postFrameCallback(this)
        } catch (error: Exception) {
            stopFrames()
            onError("3D rendering stopped: ${error.message ?: error.javaClass.simpleName}")
        }
    }

    override fun onDetachedFromWindow() {
        stopFrames()
        // TextureView's own detach listener releases Filament; never destroy twice.
        viewer = null
        texture?.let(::removeView)
        texture = null
        super.onDetachedFromWindow()
    }
}
