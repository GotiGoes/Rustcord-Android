package app.rustcord.android

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

data class MessageReminder(
    val messageId: String,
    val channelId: String,
    val guildId: String?,
    val channelName: String,
    val authorName: String,
    val content: String,
    val remindAtMs: Long
)

/** "Remind me" on a message. Stored on this device; due ones stay listed until removed. */
object Reminders {
    private const val PREFS = "rustcord_reminders"
    private const val KEY = "items"
    private const val EXTRA_ID = "reminder_message_id"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context): List<MessageReminder> = runCatching {
        val arr = JSONArray(prefs(context).getString(KEY, "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            MessageReminder(
                messageId = o.getString("messageId"),
                channelId = o.getString("channelId"),
                guildId = o.optString("guildId").takeIf { it.isNotBlank() },
                channelName = o.optString("channelName"),
                authorName = o.optString("authorName"),
                content = o.optString("content"),
                remindAtMs = o.getLong("remindAtMs")
            )
        }
    }.getOrDefault(emptyList())

    private fun save(context: Context, items: List<MessageReminder>) {
        val arr = JSONArray()
        items.forEach { r ->
            arr.put(
                JSONObject()
                    .put("messageId", r.messageId)
                    .put("channelId", r.channelId)
                    .put("guildId", r.guildId ?: "")
                    .put("channelName", r.channelName)
                    .put("authorName", r.authorName)
                    .put("content", r.content)
                    .put("remindAtMs", r.remindAtMs)
            )
        }
        prefs(context).edit().putString(KEY, arr.toString()).apply()
    }

    fun add(context: Context, reminder: MessageReminder): List<MessageReminder> {
        val next = (load(context).filterNot { it.messageId == reminder.messageId } + reminder)
            .sortedBy { it.remindAtMs }
        save(context, next)
        schedule(context, reminder)
        return next
    }

    fun remove(context: Context, messageId: String): List<MessageReminder> {
        context.getSystemService(AlarmManager::class.java)?.cancel(alarmIntent(context, messageId))
        val next = load(context).filterNot { it.messageId == messageId }
        save(context, next)
        return next
    }

    fun clear(context: Context) {
        load(context).forEach { remove(context, it.messageId) }
    }

    private fun alarmIntent(context: Context, messageId: String): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java)
            .setData(Uri.parse("rustcord-reminder:$messageId"))
            .putExtra(EXTRA_ID, messageId)
        return PendingIntent.getBroadcast(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    // Inexact on purpose: no exact-alarm permission, so Android may deliver a little late.
    private fun schedule(context: Context, reminder: MessageReminder) {
        context.getSystemService(AlarmManager::class.java)?.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP, reminder.remindAtMs, alarmIntent(context, reminder.messageId)
        )
    }

    fun onBroadcast(context: Context, intent: Intent) {
        val id = intent.getStringExtra(EXTRA_ID)
        if (id != null) {
            load(context).firstOrNull { it.messageId == id }?.let {
                NotificationHelper.showReminderNotification(context, it)
            }
        } else if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            // Alarms are lost on reboot. Ones already past stay in the Inbox as due.
            val now = System.currentTimeMillis()
            load(context).filter { it.remindAtMs > now }.forEach { schedule(context, it) }
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Reminders.onBroadcast(context, intent)
}
