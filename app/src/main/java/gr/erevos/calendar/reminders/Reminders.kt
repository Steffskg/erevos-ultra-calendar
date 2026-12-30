package gr.erevos.calendar.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import gr.erevos.calendar.Graph
import gr.erevos.calendar.MainActivity
import gr.erevos.calendar.R
import gr.erevos.calendar.data.AgendaData
import gr.erevos.calendar.data.Fmt
import gr.erevos.calendar.data.Recurrence
import gr.erevos.calendar.data.Repeat
import gr.erevos.calendar.data.parseDate
import gr.erevos.calendar.data.parseTime
import gr.erevos.calendar.sync.SyncService
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * One alarm at a time: the earliest upcoming reminder. When it fires we notify everything
 * that is due and schedule the next one. Data that arrives by sync is picked up too, so a
 * doctor's appointment added on one phone reminds the right person on their own phone.
 */
object Reminders {
    private const val REQ = 4711
    private const val DAY = 86_400_000L

    data class Rem(val key: String, val at: Long, val title: String, val text: String)

    fun compute(d: AgendaData, meId: String?, fromMs: Long, toMs: Long): List<Rem> {
        if (toMs <= fromMs) return emptyList()
        val zone = ZoneId.systemDefault()
        val fromD = Instant.ofEpochMilli(fromMs).atZone(zone).toLocalDate().minusDays(1)
        val toD = Instant.ofEpochMilli(toMs).atZone(zone).toLocalDate().plusDays(8)
        fun ms(date: LocalDate, t: LocalTime): Long = date.atTime(t).atZone(zone).toInstant().toEpochMilli()
        fun mine(ids: List<String>): Boolean = meId == null || ids.isEmpty() || meId in ids
        fun inWindow(at: Long) = at > fromMs && at <= toMs
        val out = ArrayList<Rem>()

        for (e in d.events) {
            if (e.reminderMin < 0 || !mine(e.memberIds)) continue
            val base = parseDate(e.date) ?: continue
            val t = if (e.allDay) LocalTime.of(9, 0) else parseTime(e.start) ?: LocalTime.of(9, 0)
            for (day in Recurrence.occurrences(base, e.repeat, parseDate(e.repeatUntil), fromD, toD)) {
                val at = ms(day, t) - e.reminderMin * 60_000L
                if (!inWindow(at)) continue
                val whenTxt = Fmt.dayLong(day) + if (!e.allDay && e.start != null) " στις ${e.start}" else ""
                val where = if (e.location.isNotBlank()) " • ${e.location}" else ""
                out.add(Rem("ev:${e.id}:$day:${e.reminderMin}", at, "${e.category.emoji} ${e.title.ifBlank { e.category.label }}", whenTxt + where))
            }
        }

        for (b in d.bills) {
            if (b.paid || b.reminderDays < 0 || !mine(listOfNotNull(b.memberId))) continue
            val due = parseDate(b.dueDate) ?: continue
            val at = ms(due.minusDays(b.reminderDays.toLong()), LocalTime.of(10, 0))
            if (!inWindow(at)) continue
            val txt = if (b.reminderDays == 0) "Λήγει σήμερα" else "Λήγει ${Fmt.dayLong(due)}"
            out.add(Rem("bill:${b.id}:${b.reminderDays}", at, "${b.type.emoji} ${b.title.ifBlank { b.type.label }} • ${Fmt.money(b.amountCents)}", txt))
        }

        for (t in d.todos) {
            if (t.done || !t.remind || !mine(listOfNotNull(t.assigneeId))) continue
            val due = parseDate(t.due) ?: continue
            val at = ms(due, LocalTime.of(9, 0))
            if (!inWindow(at)) continue
            out.add(Rem("todo:${t.id}", at, "☑️ ${t.title}", "Εργασία για σήμερα"))
        }

        for (m in d.members) {
            val bd = parseDate(m.birthday) ?: continue
            for (day in Recurrence.occurrences(bd, Repeat.YEARLY, null, fromD, toD)) {
                val at = ms(day, LocalTime.of(9, 0))
                if (!inWindow(at)) continue
                out.add(Rem("bd:${m.id}:$day", at, "🎂 Γενέθλια: ${m.name}", "Σήμερα! Μην ξεχάσετε τις ευχές."))
            }
        }
        return out.sortedBy { it.at }
    }

    /**
     * Schedules the alarm for the next reminder after the last check.
     * [catchUpMs] limits how far back missed reminders are still shown (e.g. after a reboot).
     */
    fun reschedule(ctx: Context, catchUpMs: Long = 5 * 60_000L) {
        val now = System.currentTimeMillis()
        var last = Graph.prefs.lastReminderCheck
        if (last == 0L || last > now + 60_000L) {
            last = now
            Graph.prefs.lastReminderCheck = now
        }
        val from = maxOf(last, now - catchUpMs)
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = PendingIntent.getBroadcast(
            ctx, REQ, Intent(ctx, ReminderReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (Graph.prefs.family.value == null) {
            am.cancel(pi)
            return
        }
        val next = compute(Graph.repo.agenda.value, Graph.prefs.meId.value, from, now + 40 * DAY).firstOrNull()
        if (next == null) {
            am.cancel(pi)
            return
        }
        if (from > last) Graph.prefs.lastReminderCheck = from
        val at = maxOf(next.at, now + 1_000L)
        try {
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun fire(ctx: Context) {
        val now = System.currentTimeMillis()
        val stored = Graph.prefs.lastReminderCheck
        val last = if (stored == 0L) now - 60_000L else stored
        val from = maxOf(last, now - DAY)
        val due = compute(Graph.repo.agenda.value, Graph.prefs.meId.value, from, now + 30_000L)
        for (r in due) Notifs.reminder(ctx, r)
        Graph.prefs.lastReminderCheck = now + 30_000L
        reschedule(ctx)
    }
}

object Notifs {
    const val CH_REM = "reminders"
    const val CH_SYNC = "sync"

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CH_REM, "Υπενθυμίσεις", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Ραντεβού, λογαριασμοί, εργασίες, γενέθλια"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_SYNC, "Συγχρονισμός", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Ένδειξη όταν ο τοπικός συγχρονισμός τρέχει στο παρασκήνιο"
            }
        )
    }

    fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0,
        Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun canNotify(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun reminder(ctx: Context, r: Reminders.Rem) {
        if (!canNotify(ctx)) return
        val n = NotificationCompat.Builder(ctx, CH_REM)
            .setSmallIcon(R.drawable.ic_stat_erevos)
            .setContentTitle(r.title)
            .setContentText(r.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(r.text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx))
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(r.key.hashCode(), n)
        } catch (e: SecurityException) {
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try {
            Reminders.fire(context)
        } catch (e: Exception) {
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        try {
            Reminders.reschedule(context, catchUpMs = 12 * 3_600_000L)
        } catch (e: Exception) {
        }
        if (Graph.prefs.bgSync.value && Graph.prefs.family.value != null) {
            SyncService.setEnabled(context, true)
        }
    }
}
