package com.zira.assistant

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** Visible preview plus explicit local frame analysis. No storage, network connection, or audio. */
class ZiraCameraActivity : Activity(), TextureView.SurfaceTextureListener {
    private val handler = Handler(Looper.getMainLooper())
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var surface: Surface? = null
    private lateinit var view: TextureView
    private lateinit var notice: TextView
    private var resumed = false
    private var analysisEpoch=0L
    private var analysing=false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!InteractionGuard.unlocked(this) || checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            finish(); return
        }
        view = TextureView(this).apply { surfaceTextureListener = this@ZiraCameraActivity }
        notice = TextView(this).apply {
            text = "LIVE CAMERA • tap Analyse frame • nothing saved or uploaded"
            setTextColor(Color.WHITE); gravity = Gravity.CENTER; setPadding(12,16,12,16)
        }
        val analyse = Button(this).apply { text = "Analyse frame on this phone"; setOnClickListener { analyseFrame() } }
        val close = Button(this).apply { text = "Close camera"; setOnClickListener { finish() } }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.rgb(4,19,35))
            addView(notice,LinearLayout.LayoutParams(-1,-2))
            addView(view,LinearLayout.LayoutParams(-1,0,1f)); addView(analyse,LinearLayout.LayoutParams(-1,-2)); addView(close,LinearLayout.LayoutParams(-1,-2))
        }
        setContentView(layout)
    }
    override fun onResume() {
        super.onResume()
        resumed = true
        if (!InteractionGuard.unlocked(this)) { finish(); return }
        if (::view.isInitialized && view.isAvailable) open(view.surfaceTexture!!)
        handler.post(lockCheck)
    }
    private val lockCheck = object : Runnable {
        override fun run() {
            if (!resumed) return
            if (!InteractionGuard.unlocked(this@ZiraCameraActivity)) { closeCamera(); finish(); return }
            handler.postDelayed(this,200L)
        }
    }
    private fun open(texture: SurfaceTexture) {
        if (!resumed || !InteractionGuard.unlocked(this) || device != null || surface != null ||
            checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return
        try {
            val manager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = manager.cameraIdList.firstOrNull {
                manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: error("Back camera unavailable")
            val sizes = manager.getCameraCharacteristics(id).get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                ?.getOutputSizes(SurfaceTexture::class.java)
            val size = sizes?.filter { it.width <= 1920 && it.height <= 1080 }?.maxByOrNull { it.width.toLong()*it.height }
                ?: sizes?.minByOrNull { it.width.toLong()*it.height }
            if (size != null) texture.setDefaultBufferSize(size.width,size.height)
            val output = Surface(texture)
            surface = output
            manager.openCamera(id,object:CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    if (!resumed || !InteractionGuard.unlocked(this@ZiraCameraActivity) || surface !== output) { camera.close(); return }
                    device = camera
                    try {
                        @Suppress("DEPRECATION")
                        camera.createCaptureSession(listOf(output),object:CameraCaptureSession.StateCallback() {
                            override fun onConfigured(s:CameraCaptureSession) {
                                if (!resumed || !InteractionGuard.unlocked(this@ZiraCameraActivity) || device !== camera) { s.close(); return }
                                session=s
                                val req=camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                    addTarget(output); set(CaptureRequest.CONTROL_MODE,CaptureRequest.CONTROL_MODE_AUTO)
                                }.build()
                                runCatching { s.setRepeatingRequest(req,null,handler) }.onFailure { cameraError() }
                            }
                            override fun onConfigureFailed(s:CameraCaptureSession) { s.close(); cameraError() }
                        },handler)
                    } catch (_:Exception) { cameraError() }
                }
                override fun onDisconnected(camera:CameraDevice) { camera.close(); cameraError() }
                override fun onError(camera:CameraDevice,error:Int) { camera.close(); cameraError() }
            },handler)
        } catch (_:Exception) { cameraError() }
    }
    private fun analyseFrame() {
        if(!resumed || !InteractionGuard.unlocked(this) || !view.isAvailable || session==null || analysing) return
        val bitmap = view.getBitmap(640,640) ?: return
        val epoch=++analysisEpoch
        analysing=true
        notice.text="Analysing one frame locally…"
        val labeler=ImageLabeling.getClient(ImageLabelerOptions.Builder().setConfidenceThreshold(.55f).build())
        labeler.process(InputImage.fromBitmap(bitmap,0)).addOnSuccessListener { labels ->
            if(resumed && epoch==analysisEpoch && InteractionGuard.unlocked(this)) {
                val visible=labels.sortedByDescending { it.confidence }.take(5).filterNot { ZiraPolicy.privateContent(it.text) }
                notice.text=if(visible.isEmpty()) "No confident labels, sir." else "Possible contents, sir (not full visual understanding): "+visible.joinToString(", "){it.text}
            }
        }.addOnFailureListener {
            if(resumed && epoch==analysisEpoch && InteractionGuard.unlocked(this)) notice.text="Couldn't analyse this frame, sir."
        }.addOnCompleteListener {
            labeler.close(); bitmap.recycle()
            if(epoch==analysisEpoch)analysing=false
        }
    }
    private fun cameraError() {
        closeCamera()
        if (::notice.isInitialized) notice.text="Camera unavailable. Close this screen and try again."
    }
    private fun closeCamera() {
        runCatching { session?.stopRepeating() }; runCatching { session?.close() }; session=null
        runCatching { device?.close() }; device=null
        runCatching { surface?.release() }; surface=null
    }
    override fun onPause() {
        resumed=false; analysisEpoch++; analysing=false; if(::notice.isInitialized)notice.text="Camera closed"; handler.removeCallbacks(lockCheck); closeCamera(); super.onPause(); finish()
    }
    override fun onSurfaceTextureAvailable(surface:SurfaceTexture,width:Int,height:Int) { open(surface) }
    override fun onSurfaceTextureSizeChanged(surface:SurfaceTexture,width:Int,height:Int) {}
    override fun onSurfaceTextureUpdated(surface:SurfaceTexture) {}
    override fun onSurfaceTextureDestroyed(surface:SurfaceTexture):Boolean { closeCamera(); return true }
}
