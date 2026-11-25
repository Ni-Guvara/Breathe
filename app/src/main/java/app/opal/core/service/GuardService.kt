package app.opal.core.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder

/** Legacy component retained for upgrades. Protection is provided by the system-bound service. */
class GuardService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        stopSelf()
        return START_NOT_STICKY
    }

    companion object {
        fun start(context: Context) {
            // Stop a legacy instance after an upgrade; no polling or background-service starts.
            context.stopService(Intent(context, GuardService::class.java))
        }
    }
}
