package com.zira.assistant

import android.app.Activity
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.Settings

/** Only invoked after an explicit command and an on-screen review while unlocked. */
object PhoneActions {
    fun open(activity: Activity, action: ZiraCommand.Action): String {
        check(InteractionGuard.unlocked(activity)) { "Unlock the phone first, sir." }
        val intent = when(action.type) {
            ActionType.DIAL -> Intent(Intent.ACTION_DIAL,Uri.fromParts("tel",action.value,null))
            ActionType.SMS -> Intent(Intent.ACTION_SENDTO,Uri.fromParts("smsto",action.value,null))
                .putExtra("sms_body", action.extra)
            ActionType.ALARM -> Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR,action.value.toInt())
                .putExtra(AlarmClock.EXTRA_MINUTES,action.extra.toInt())
                .putExtra(AlarmClock.EXTRA_SKIP_UI,false)
            ActionType.TIMER -> Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH,action.value.toInt())
                .putExtra(AlarmClock.EXTRA_SKIP_UI,false)
            ActionType.WIFI -> if (android.os.Build.VERSION.SDK_INT >= 29)
                Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) else Intent(Settings.ACTION_WIFI_SETTINGS)
            ActionType.BLUETOOTH -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            ActionType.SOUND -> Intent(Settings.ACTION_SOUND_SETTINGS)
            ActionType.MUSIC -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN,Intent.CATEGORY_APP_MUSIC)
            ActionType.WEB,ActionType.SHOP,ActionType.PUBLIC_PROFILE -> browser(
                "https://www.google.com/search", if(action.type==ActionType.SHOP) action.value+" price UK" else action.value)
            ActionType.STORE -> browser("https://play.google.com/store/search",action.value).apply {
                data=data?.buildUpon()?.appendQueryParameter("c","apps")?.build()
            }
            ActionType.UNINSTALL -> Intent(Settings.ACTION_APPLICATION_SETTINGS)
            ActionType.CAMERA -> Intent(activity,ZiraCameraActivity::class.java)
            else -> error("This action requires an in-app control.")
        }
        check(InteractionGuard.unlocked(activity)) { "Phone locked; action cancelled, sir." }
        activity.startActivity(intent)
        return when(action.type) {
            ActionType.DIAL -> "Dialler opened. Press Call to place the call, sir."
            ActionType.SMS -> "Your reviewed message is in the SMS composer. Press Send there, sir."
            ActionType.WEB,ActionType.PUBLIC_PROFILE,ActionType.SHOP -> "I opened the public search. I have not read the results or signed into any account, sir."
            ActionType.ALARM,ActionType.TIMER -> "Clock opened to review and set it, sir."
            ActionType.STORE -> "App-store search opened. Review the app and install it yourself if you approve, sir."
            ActionType.UNINSTALL -> "Android app settings opened. Select and review the app yourself, sir."
            ActionType.CAMERA -> "Camera preview opened; no recording or upload, sir."
            else -> "Android controls opened, sir."
        }
    }
    private fun browser(base:String, query:String):Intent = Intent(Intent.ACTION_VIEW,
        Uri.parse(base).buildUpon().appendQueryParameter("q",query).build()).addCategory(Intent.CATEGORY_BROWSABLE)
    fun torch(activity:Activity, enabled:Boolean):String {
        check(!enabled || InteractionGuard.unlocked(activity)) { "Phone locked, sir." }
        val cm = activity.getSystemService(CameraManager::class.java) ?: error("Torch unavailable")
        val id=cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE)==true }
            ?: error("No flash available")
        cm.setTorchMode(id,enabled)
        return if(enabled) "Torch switched on, sir." else "Torch switched off, sir."
    }
    fun brightness(activity:Activity, percentage:Int):String {
        check(InteractionGuard.unlocked(activity)) { "Phone locked, sir." }
        activity.window.attributes=activity.window.attributes.apply { screenBrightness=(percentage/100f).coerceIn(0.01f,1f) }
        return "Zira's screen brightness set to $percentage%, sir. Other apps are unchanged."
    }
    fun description(action:ZiraCommand.Action):String = when(action.type) {
        ActionType.DIAL -> "Open the dialler for ${action.value}. You press Call."
        ActionType.SMS -> "To: ${action.value}\n\n${action.extra}\n\nOpen the default SMS composer. You press Send."
        ActionType.WEB, ActionType.SHOP, ActionType.PUBLIC_PROFILE -> "Send this query to an external public search engine:\n\n${action.value}\n\nZira does not sign in, access accounts or perform transactions."
        ActionType.STORE -> "Look for ${action.value} in the public app store. No automatic installation or payment."
        ActionType.UNINSTALL -> "Open Android app settings. Choose ${action.value} yourself; nothing is removed automatically."
        ActionType.CAMERA -> "Open a visible live camera preview. No image capture, analysis, recording, saving or uploading."
        ActionType.PICK_FILE -> "Select a single file using Android's system picker. Zira cannot browse the rest of your storage."
        ActionType.PICK_IMAGE -> "Select a single image to display locally. Nothing will be uploaded or saved by Zira."
        ActionType.ALARM -> "Open the clock for ${action.value.padStart(2,'0')}:${action.extra.padStart(2,'0')}."
        ActionType.TIMER -> "Open a timer for ${action.value} seconds."
        ActionType.BRIGHTNESS -> "Set Zira's own window brightness to ${action.value}%."
        ActionType.TORCH_ON -> "Turn on the torch, without capturing an image. It will switch off when you leave Zira."
        ActionType.TORCH_OFF -> "Turn off the torch."
        else -> "Open Android's ${action.type.name.lowercase()} controls."
    }
}
