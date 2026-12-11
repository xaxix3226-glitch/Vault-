package com.example.data.ai

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Re-enqueues any queued/running or scheduled daily-paused AI import jobs after a device reboot
 * or app update so background jobs resume seamlessly from Room state.
 */
class AiImportBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == "android.intent.action.QUICKBOOT_POWERON"
        ) {
            AiImportQueueManager.ensureEnqueuedIfPending(context.applicationContext)
        }
    }
}
