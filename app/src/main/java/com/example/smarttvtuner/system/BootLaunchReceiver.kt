package com.example.smarttvtuner.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.smarttvtuner.MainActivity
import com.example.smarttvtuner.VoiceButtonService

class BootLaunchReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != "android.intent.action.QUICKBOOT_POWERON") {
            return
        }
        com.example.smarttvtuner.WifiStartupDiagnosticsProbe.onBootCompleted(context)
        if (!VoiceButtonService.isHomeOverrideEnabled(context)) return

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            this.action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        runCatching { context.startActivity(launchIntent) }
    }
}
