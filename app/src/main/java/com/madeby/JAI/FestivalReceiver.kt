package com.madeby.JAI

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.launch

class FestivalReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_CHECK_FESTIVAL = "com.madeby.JAI.ACTION_CHECK_FESTIVAL"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val appCtx = context.applicationContext
        val action = intent.action
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            try {
                when (action) {
                    Intent.ACTION_BOOT_COMPLETED -> {
                        FestivalScheduler.schedule(appCtx)
                        FestivalManager.checkAndNotify(appCtx)
                    }
                    ACTION_CHECK_FESTIVAL -> {
                        FestivalManager.checkAndNotify(appCtx)
                        FestivalScheduler.schedule(appCtx)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

