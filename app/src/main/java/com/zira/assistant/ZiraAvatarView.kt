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
    private var requestedPose = ZiraPose.STAND
    private var activePose = ZiraPose.STAND
    private var activeIndex = -1
    private var previousIndex = -1
    private var activeTime = 0f
    private var previousTime = 0f
    private var previousLooping = true
    private var destination:ZiraPose? = null
    private var reversed = false
    private var blendTime = 0f
    private var blendDuration = .65f
    private var animationIndices: Map<String,Int> = emptyMap()

    /** Called from Compose updates, on the UI thread. No renderer access until a frame. */
    fun setPose(pose: ZiraPose) { requestedPose = if(pose==ZiraPose.AUTO) ZiraPose.STAND else pose }
    /** A user-requested picture of the displayed model, not a generated AI image. */
    fun capturePicture(): android.graphics.Bitmap? {
        if(!InteractionGuard.unlocked(context) || !isAttachedToWindow) return null
        return texture?.takeIf { it.isAvailable }?.bitmap
    }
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
            activeIndex = -1
            previousIndex = -1
            activeTime = 0f
            previousTime = 0f
            destination = null
            reversed = false
            animationIndices = emptyMap()
            model.animator?.let { a ->
                animationIndices = (0 until a.animationCount).associateBy { a.getAnimationName(it) }
            }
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
        lastNanos = 0L
        choreographer.removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        val model = viewer ?: return
        if (!running || !isAttachedToWindow) return
        if (!InteractionGuard.unlocked(context)) {
            lastNanos = 0L
            if (running) choreographer.postFrameCallback(this)
            return
        }
        try {
            // 30 fps to reduce thermal and battery load on a foldable.
            if (lastNanos == 0L || frameTimeNanos - lastNanos >= (if (InteractionGuard.conserve(context)) 100_000_000L else 33_000_000L)) {
                val dt = if(lastNanos == 0L) 0f else ((frameTimeNanos-lastNanos)/1_000_000_000f).coerceIn(0f,.12f)
                lastNanos = frameTimeNanos
                model.animator?.let { animator ->
                    if (animator.animationCount > 0) {
                        fun loopTime(index:Int,time:Float):Float {
                            val duration=animator.getAnimationDuration(index)
                            return if(duration>0f)time%duration else 0f
                        }
                        fun begin(index:Int,time:Float,duration:Float) {
                            previousIndex=activeIndex
                            previousTime=activeTime
                            previousLooping=destination==null
                            activeIndex=index
                            activeTime=time
                            blendTime=0f
                            blendDuration=duration
                        }
                        fun loop(pose:ZiraPose,duration:Float) {
                            val index=animationIndices[pose.clip] ?: animationIndices[ZiraPose.STAND.clip] ?: 0
                            begin(index,0f,duration)
                            activePose=pose
                            destination=null
                        }
                        fun transition(pose:ZiraPose,enter:Boolean):Boolean {
                            val key=when(pose) {
                                ZiraPose.SEATED->"Zira_To_Seated"
                                ZiraPose.KNEEL->"Zira_To_Kneeling"
                                ZiraPose.CROUCH->"Zira_To_Crouch"
                                else->return false
                            }
                            val index=animationIndices[key] ?: return false
                            val duration=animator.getAnimationDuration(index)
                            if(duration<=0f)return false
                            begin(index,if(enter)0f else duration,.18f)
                            destination=if(enter)pose else ZiraPose.STAND
                            reversed=!enter
                            return true
                        }
                        if(activeIndex < 0) {
                            // Always start standing, even if a retained manual floor pose is selected.
                            activeIndex=animationIndices[ZiraPose.STAND.clip] ?: 0
                            activePose=ZiraPose.STAND
                        }
                        // Queue changes until the prior blend/grounded transition completes.
                        if(destination==null && previousIndex<0 && requestedPose!=activePose) {
                            when {
                                activePose.floorPose -> {
                                    if(!transition(activePose,false))loop(ZiraPose.STAND,1.35f)
                                }
                                requestedPose.floorPose && activePose!=ZiraPose.STAND -> loop(ZiraPose.STAND,.65f)
                                requestedPose.floorPose -> {
                                    if(!transition(requestedPose,true))loop(requestedPose,1.35f)
                                }
                                else -> loop(requestedPose,ZiraPose.fadeSeconds(activePose,requestedPose))
                            }
                        }
                        val targetPose=destination
                        val duration=animator.getAnimationDuration(activeIndex)
                        var finished=false
                        if(targetPose!=null) {
                            activeTime=(activeTime + (if(reversed) -dt else dt)).coerceIn(0f,duration)
                            finished=if(reversed)activeTime<=0f else activeTime>=duration
                        } else activeTime=loopTime(activeIndex,activeTime+dt)
                        animator.applyAnimation(activeIndex,activeTime)
                        if(previousIndex >= 0) {
                            if(previousLooping)previousTime=loopTime(previousIndex,previousTime+dt)
                            blendTime += dt
                            val t=(blendTime/blendDuration).coerceIn(0f,1f)
                            val eased=t*t*(3f-2f*t)
                            animator.applyCrossFade(previousIndex,previousTime,eased)
                            if(t>=1f)previousIndex=-1
                        }
                        // Hold the exact end frame when cross-fading from the transition into a loop.
                        if(finished && targetPose!=null && previousIndex<0)loop(targetPose,.18f)
                        animator.updateBoneMatrices()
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
