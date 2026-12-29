package com.since.timetracker.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.since.timetracker.BuildConfig
import com.since.timetracker.MainActivity
import com.since.timetracker.R
import com.since.timetracker.data.DateMath
import com.since.timetracker.data.DisplayConfig
import com.since.timetracker.data.Moment
import com.since.timetracker.data.MomentRepository
import com.since.timetracker.data.TimeUnitName
import com.since.timetracker.data.NotifFrequency
import com.since.timetracker.data.Occasions
import com.since.timetracker.data.Ymd
import com.since.timetracker.data.tr
import java.util.Calendar
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** [source] says which alert of which date this is. */
data class ScheduledOccurrence(
    val source: String,
    val atMillis: Long,
    val title: String,
    val body: String,
    val channelId: String = ReminderScheduler.CHANNEL_ID
) {
    /** Stays the same when the queue is built again, unless the alert moves to another time. */
    val key: String get() = "$source|$atMillis"
}

object ReminderScheduler {
    const val CHANNEL_ID = "since_reminders"
    const val COUNTDOWN_CHANNEL_ID = "since_countdowns"
    const val EXTRA_CHANNEL = "channel"
    const val EXTRA_KEY = "key"
    const val EXTRA_TITLE = "title"
    const val EXTRA_BODY = "body"
    const val ACTION_REFILL = "com.since.timetracker.ACTION_REFILL_REMINDERS"

    private const val PREFS_ALARMS = "since_alarm_ids"
    private const val KEY_COUNT = "count"
    private const val KEY_WAITING = "waiting"
    private const val MAX_ALARMS = 450
    private const val MAX_PER_ENTRY = 30
    private const val MAX_LOOKAHEAD_DAYS = 800

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            // Creating a channel again only updates its name and description, so this also
            // follows a language change
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    tr("Reminders & Milestones"),
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = tr("Scheduled reminders and milestone alerts for saved dates")
                }
            )
            manager.createNotificationChannel(
                NotificationChannel(
                    COUNTDOWN_CHANNEL_ID,
                    tr("Countdown finished"),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = tr("Alerts you the moment a countdown reaches zero")
                }
            )
        }
    }

    /**
     * Immediately sends a test notification so the user can preview how alerts look on their phone.
     */
    fun sendTestNotification(
        context: Context,
        title: String,
        body: String,
        hideDetails: Boolean
    ): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        ensureChannel(context)
        val displayTitle = if (hideDetails) "Since" else title
        val displayBody = if (hideDetails) tr("You have a reminder") else body

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_since)
            .setColor(Color.parseColor("#B9A7FF"))
            .setContentTitle(displayTitle)
            .setContentText(displayBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(displayBody))
            .setContentIntent(contentPending)
            .setAutoCancel(true)
            .setVisibility(
                if (hideDetails) NotificationCompat.VISIBILITY_PRIVATE
                else NotificationCompat.VISIBILITY_PUBLIC
            )
            .build()

        NotificationManagerCompat.from(context).notify(99_999, notification)
        return true
    }

    fun scheduledCount(context: Context): Int =
        context.getSharedPreferences(PREFS_ALARMS, Context.MODE_PRIVATE).getInt(KEY_COUNT, 0)

    private val waitingLock = Any()

    /**
     * Marks an alert as shown. False if it was shown already, which happens when the queue is built
     * again at the moment Android delivers the alert.
     */
    fun claim(context: Context, key: String): Boolean = synchronized(waitingLock) {
        val prefs = context.getSharedPreferences(PREFS_ALARMS, Context.MODE_PRIVATE)
        val waiting = prefs.getStringSet(KEY_WAITING, null).orEmpty()
        if (key !in waiting) return false
        prefs.edit().putStringSet(KEY_WAITING, waiting - key).apply()
        true
    }

    /**
     * Splits [candidates] into alerts that are due but never came, and alerts still ahead. Android can
     * deliver an alert late, so one that is past counts as missed while it is still in [waiting].
     */
    internal fun splitDue(
        candidates: List<ScheduledOccurrence>,
        waiting: Set<String>,
        nowMillis: Long
    ): Pair<List<ScheduledOccurrence>, List<ScheduledOccurrence>> {
        val (past, ahead) = candidates.sortedBy { it.atMillis }.partition { it.atMillis <= nowMillis }
        return past.filter { it.key in waiting } to ahead
    }

    private val executor = Executors.newSingleThreadExecutor()
    private val latestRequest = AtomicInteger()

    /** Reschedules off the main thread. If several requests queue up, only the newest runs. */
    fun rescheduleAsync(context: Context, moments: List<Moment>) {
        val appContext = context.applicationContext
        val request = latestRequest.incrementAndGet()
        executor.execute {
            if (request == latestRequest.get()) rescheduleAll(appContext, moments)
        }
    }

    @Synchronized
    fun rescheduleAll(context: Context, moments: List<Moment>) {
        ensureChannel(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val prefs = context.getSharedPreferences(PREFS_ALARMS, Context.MODE_PRIVATE)
        val hidePrivate = MomentRepository(context).loadPrivacy().hideInNotifications
        val sharedDisplay = MomentRepository(context).loadDisplay()
        val hideAll = try {
            val lock = MomentRepository(context).loadAppLock()
            lock.enabled && lock.hideNotifDetails
        } catch (_: Exception) {
            false
        }

        // Cancel previously scheduled alarms
        val previousCount = prefs.getInt(KEY_COUNT, 0)
        for (id in 1..previousCount) {
            val cancelIntent = Intent(context, ReminderReceiver::class.java)
            val pi = PendingIntent.getBroadcast(
                context,
                id,
                cancelIntent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                alarmManager.cancel(pi)
                pi.cancel()
            }
        }

        val nowMillis = System.currentTimeMillis()
        // Alerts from earlier today may still be waiting. Older ones have texts that no longer fit the day
        val fromMillis = DateMath.startOfDay(DateMath.today())
        val candidates = mutableListOf<ScheduledOccurrence>()

        for (moment in moments) {
            val hideDetails = hideAll || (moment.isPrivate && hidePrivate)
            val display = moment.display ?: sharedDisplay
            // 1. Recurring reminders
            if (moment.notif.frequency != NotifFrequency.OFF) {
                candidates.addAll(
                    computeRecurringOccurrences(moment, fromMillis, MAX_PER_ENTRY, hideDetails, display)
                )
            }
            // 2. Milestone alerts (100, 500, 1,000 + custom milestones)
            if (moment.notif.milestoneAlerts) {
                candidates.addAll(
                    computeMilestoneOccurrences(moment, fromMillis, hideDetails, display)
                )
            }
            // 3. Anniversaries and heads-up alerts
            candidates.addAll(computeOccasions(moment, fromMillis, hideDetails, display))
            // 4. Countdown reaching zero
            val zeroAt = DateMath.startOfDay(DateMath.parse(moment.date))
            if (moment.notif.countdownAlert && zeroAt >= fromMillis) {
                val text = display.alertText(
                    moment,
                    message = tr("Countdown finished. The day is here!"),
                    generic = tr("A countdown reached zero"),
                    celebrate = true
                )
                candidates.add(
                    ScheduledOccurrence(
                        "${moment.id}|countdown",
                        zeroAt,
                        if (hideDetails) "Since" else text.title,
                        if (hideDetails) tr("A countdown reached zero") else text.body,
                        COUNTDOWN_CHANNEL_ID
                    )
                )
            }
        }

        val (missed, toSchedule) = synchronized(waitingLock) {
            val waiting = prefs.getStringSet(KEY_WAITING, null).orEmpty()
            val (due, ahead) = splitDue(candidates, waiting, nowMillis)
            val queue = ahead.take(MAX_ALARMS)
            prefs.edit().putStringSet(KEY_WAITING, queue.map { it.key }.toSet()).apply()
            due to queue
        }
        missed.forEach { ReminderReceiver.show(context, it.key, it.title, it.body, it.channelId) }

        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            alarmManager.canScheduleExactAlarms()

        var scheduled = 0
        toSchedule.forEachIndexed { index, occ ->
            val requestCode = index + 1
            val intent = Intent(context, ReminderReceiver::class.java).apply {
                putExtra(EXTRA_KEY, occ.key)
                putExtra(EXTRA_TITLE, occ.title)
                putExtra(EXTRA_BODY, occ.body)
                putExtra(EXTRA_CHANNEL, occ.channelId)
            }
            val pi = PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            try {
                if (canExact) {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        occ.atMillis,
                        pi
                    )
                } else {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        occ.atMillis,
                        pi
                    )
                }
                scheduled++
            } catch (_: SecurityException) {
                try {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        occ.atMillis,
                        pi
                    )
                    scheduled++
                } catch (_: Exception) {
                    // Ignore if system refuses alarm
                }
            }
        }

        prefs.edit().putInt(KEY_COUNT, scheduled).apply()
        if (BuildConfig.DEBUG) {
            Log.d("SinceReminders", "Scheduled $scheduled of ${candidates.size}, exact=$canExact")
        }

        val needsRefill = candidates.size > MAX_ALARMS ||
            moments.any {
                it.notif.frequency != NotifFrequency.OFF ||
                    it.notif.anniversaryAlert || it.notif.headsUpDays.isNotEmpty()
            }
        scheduleRefill(context, alarmManager, needsRefill)
    }

    /**
     * Only a limited number of upcoming reminders are queued at once, so top the queue up every
     * night. Without this, reminders stop once the queue runs out if the app isn't opened.
     * Runs at 03:30, when it is unlikely to collide with a reminder that is about to fire.
     */
    private fun scheduleRefill(context: Context, alarmManager: AlarmManager, needed: Boolean) {
        val pi = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_REFILL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (!needed) {
            alarmManager.cancel(pi)
            return
        }
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 3)
            set(Calendar.MINUTE, 30)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.timeInMillis, pi)
    }

    private fun computeOccasions(
        moment: Moment,
        fromMillis: Long,
        hideDetails: Boolean,
        display: DisplayConfig
    ): List<ScheduledOccurrence> {
        val (hour, minute) = DateMath.parseTime(moment.notif.time)
        return Occasions.upcoming(moment.date, moment.notif).mapNotNull { occasion ->
            val day = occasion.alertDay
            val at = Calendar.getInstance()
            at.set(day.y, day.m - 1, day.d, hour, minute, 0)
            at.set(Calendar.MILLISECOND, 0)
            if (at.timeInMillis < fromMillis) return@mapNotNull null
            val generic = tr("You have a reminder")
            val text = display.alertText(
                moment,
                message = occasion.message(display.subject(moment)),
                generic = generic,
                celebrate = occasion.daysAhead == 0
            )
            ScheduledOccurrence(
                "${moment.id}|occasion${occasion.daysAhead}",
                at.timeInMillis,
                if (hideDetails) "Since" else text.title,
                if (hideDetails) generic else text.body
            )
        }
    }

    private fun computeRecurringOccurrences(
        moment: Moment,
        fromMillis: Long,
        maxCount: Int,
        hideDetails: Boolean,
        display: DisplayConfig
    ): List<ScheduledOccurrence> {
        val out = mutableListOf<ScheduledOccurrence>()
        val (hour, minute) = DateMath.parseTime(moment.notif.time)
        val origin = DateMath.parse(moment.date)
        val originUtc = DateMath.utcMillis(origin)
        val originWeekday = DateMath.dayOfWeek(origin)

        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, hour)
        cal.set(Calendar.MINUTE, minute)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)

        for (i in 0 until MAX_LOOKAHEAD_DAYS) {
            if (out.size >= maxCount) break
            val check = cal.clone() as Calendar
            check.add(Calendar.DAY_OF_YEAR, i)
            val atMillis = check.timeInMillis
            if (atMillis < fromMillis) continue

            val ymd = Ymd(
                check.get(Calendar.YEAR),
                check.get(Calendar.MONTH) + 1,
                check.get(Calendar.DAY_OF_MONTH)
            )
            val days = ((DateMath.utcMillis(ymd) - originUtc) / 86_400_000.0).toInt()
            if (days <= 0) continue

            val matches = when (moment.notif.frequency) {
                NotifFrequency.DAILY -> true
                NotifFrequency.WEEKLY -> check.get(Calendar.DAY_OF_WEEK) == originWeekday
                NotifFrequency.MONTHLY -> ymd.d == minOf(origin.d, DateMath.daysInMonth(ymd.y, ymd.m))
                NotifFrequency.CUSTOM -> days % moment.notif.everyDays == 0
                NotifFrequency.OFF -> false
            }

            if (matches) {
                val generic = tr("You have a reminder")
                val text = display.alertText(
                    moment,
                    message = moment.notif.resolvedMessage(display.subject(moment), days),
                    generic = generic
                )
                val title = if (hideDetails) "Since" else text.title
                val body = if (hideDetails) generic else text.body
                out.add(ScheduledOccurrence("${moment.id}|recurring", atMillis, title, body))
            }
        }
        return out
    }

    private fun computeMilestoneOccurrences(
        moment: Moment,
        fromMillis: Long,
        hideDetails: Boolean,
        display: DisplayConfig
    ): List<ScheduledOccurrence> {
        val out = mutableListOf<ScheduledOccurrence>()
        val (hour, minute) = DateMath.parseTime(moment.notif.time)
        val targets = moment.notif.allMilestoneTargets()

        for (days in targets) {
            val targetDate = DateMath.dateAfterDays(moment.date, days)
            val cal = Calendar.getInstance()
            cal.set(targetDate.y, targetDate.m - 1, targetDate.d, hour, minute, 0)
            cal.set(Calendar.MILLISECOND, 0)
            val atMillis = cal.timeInMillis
            if (atMillis < fromMillis) continue

            val generic = tr("You reached a milestone!")
            val text = display.alertText(
                moment,
                message = tr(
                    "Milestone reached: {0} since {1}!",
                    DateMath.plural(days, TimeUnitName.DAY),
                    display.subject(moment)
                ),
                generic = generic,
                celebrate = true
            )
            val title = if (hideDetails) "Since" else text.title
            val body = if (hideDetails) generic else text.body
            out.add(ScheduledOccurrence("${moment.id}|milestone$days", atMillis, title, body))
        }
        return out
    }
}
