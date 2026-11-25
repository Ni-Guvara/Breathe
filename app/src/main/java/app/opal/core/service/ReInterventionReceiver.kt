package app.opal.core.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import app.opal.AppGraph

/** Alarm fallback for the persisted deadline; the bound service verifies focus before display. */
class ReInterventionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pkg = intent.getStringExtra(EXTRA_PKG) ?: return
        AppGraph.init(context)
        val deadline = AppGraph.repository.reInterventionDeadline(pkg)
        if (deadline == null || System.currentTimeMillis() < deadline ||
            AppGraph.repository.appFor(pkg)?.enabled != true) return
        OpalAccessibilityService.instance?.let {
            it.fireReIntervention(pkg)
            return
        }
        // Without a connected accessibility service foreground ownership is unverified.
        // Keep the persisted deadline; the next service bind/app entry will enforce it.
        Log.w(TAG, "Service disconnected; keeping re-intervention pending for $pkg")
    }

    companion object {
        private const val TAG = "OpalReIntervention"
        const val EXTRA_PKG = "pkg"
    }
}

object ReInterventionScheduler {

    private const val TAG = "OpalReIntervention"

    fun schedule(context: Context, pkg: String, atEpochMs: Long) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = pendingIntent(context, pkg)
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        runCatching {
            if (canExact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atEpochMs, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atEpochMs, pi)
            }
            Log.d(TAG, "Scheduled $pkg at $atEpochMs (exact=$canExact)")
        }.onFailure { Log.e(TAG, "Could not schedule alarm", it) }
    }

    fun cancel(context: Context, pkg: String) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        runCatching { am.cancel(pendingIntent(context, pkg)) }
    }

    private fun pendingIntent(context: Context, pkg: String): PendingIntent {
        val intent = Intent(context, ReInterventionReceiver::class.java)
            .putExtra(ReInterventionReceiver.EXTRA_PKG, pkg)
        return PendingIntent.getBroadcast(
            context,
            pkg.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
