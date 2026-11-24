package app.opal.core.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import app.opal.AppGraph
import app.opal.core.model.BlockKind
import app.opal.feature.intervention.InterventionActivity

/**
 * The re-intervention must survive app switches and background freezing, so it is an
 * exact alarm rather than an in-memory Handler. The alarm wakes the process and shows the
 * pause screen again.
 */
class ReInterventionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pkg = intent.getStringExtra(EXTRA_PKG) ?: return
        AppGraph.init(context)
        val deadline = AppGraph.repository.reInterventionDeadline(pkg)
        Log.d(TAG, "Alarm for $pkg (deadline=$deadline)")
        if (deadline == null) {
            // the foreground check already fired the pause; nothing to do
            return
        }
        InstantCover.show(context, pkg, AppGraph.catalog.labelOf(pkg) ?: pkg)
        val launch = Intent(context, InterventionActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION
            )
            putExtra(InterventionActivity.EXTRA_PACKAGE, pkg)
            putExtra(InterventionActivity.EXTRA_KIND, BlockKind.RE_INTERVENTION_SHIELD.name)
            putExtra(InterventionActivity.EXTRA_DURATION_MS, 10_000)
        }
        runCatching { context.startActivity(launch) }
            .onFailure {
                Log.e(TAG, "Could not show re-intervention", it)
                InstantCover.hide()
            }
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
