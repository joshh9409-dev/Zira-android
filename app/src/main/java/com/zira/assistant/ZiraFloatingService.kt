package com.zira.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView

/** Explicit opt-in only. No accessibility, screen inspection, calls, mic or camera. Stops on lock. */
class ZiraFloatingService: Service() {
    private val handler=Handler(Looper.getMainLooper())
    private var bubble:TextView?=null
    private var registered=false
    private val manager by lazy { getSystemService(WINDOW_SERVICE) as WindowManager }
    private val receiver=object:BroadcastReceiver(){
        override fun onReceive(context:Context?,intent:Intent?){if(intent?.action==Intent.ACTION_SCREEN_OFF) stopSelf()}
    }
    private val lockCheck=object:Runnable{
        override fun run(){
            if(!InteractionGuard.unlocked(this@ZiraFloatingService)||!Settings.canDrawOverlays(this@ZiraFloatingService)){
                stopSelf();return
            }
            handler.postDelayed(this,250L)
        }
    }
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
        if(intent?.action=="STOP"||!InteractionGuard.unlocked(this)||!Settings.canDrawOverlays(this)){stopSelf();return START_NOT_STICKY}
        if(bubble!=null)return START_NOT_STICKY
        try{
            val notifications=getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            notifications.createNotificationChannel(NotificationChannel("zira_floating","Zira floating shortcut",NotificationManager.IMPORTANCE_LOW))
            val stop=PendingIntent.getService(this,0,Intent(this,ZiraFloatingService::class.java).setAction("STOP"),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val note=Notification.Builder(this,"zira_floating").setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Zira shortcut active").setContentText("Tap Stop or lock your phone to close.").setOngoing(true)
                .addAction(Notification.Action.Builder(null,"Stop",stop).build()).build()
            startForeground(802,note)
            val filter=IntentFilter(Intent.ACTION_SCREEN_OFF)
            if(Build.VERSION.SDK_INT>=33)registerReceiver(receiver,filter,Context.RECEIVER_NOT_EXPORTED)
            else @Suppress("DEPRECATION") registerReceiver(receiver,filter)
            registered=true
            val dp=(resources.displayMetrics.density*54).toInt()
            val button=TextView(this).apply{
                text="Z";textSize=25f;gravity=Gravity.CENTER;setTextColor(Color.rgb(101,216,255))
                contentDescription="Open Zira. Long press to close shortcut."
                background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.rgb(4,19,35));setStroke(3,Color.rgb(101,216,255))}
                setOnClickListener{
                    if(InteractionGuard.unlocked(this@ZiraFloatingService)){
                        runCatching{startActivity(Intent(this@ZiraFloatingService,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))}
                    }
                    stopSelf()
                }
                setOnLongClickListener{stopSelf();true}
            }
            val params=WindowManager.LayoutParams(dp,dp,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT).apply{
                gravity=Gravity.END or Gravity.CENTER_VERTICAL;x=8
            }
            manager.addView(button,params);bubble=button
            handler.post(lockCheck)
        }catch(_:Exception){stopSelf()}
        return START_NOT_STICKY
    }
    override fun onDestroy(){
        handler.removeCallbacks(lockCheck)
        bubble?.let{runCatching{manager.removeView(it)}};bubble=null
        if(registered){runCatching{unregisterReceiver(receiver)};registered=false}
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
