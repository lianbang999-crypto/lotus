package org.foyue.lotus.assistant

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.foyue.lotus.MainActivity
import org.foyue.lotus.R
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.ask.AgentRegistry
import org.foyue.lotus.ask.Label
import org.foyue.lotus.data.ChatDao
import org.foyue.lotus.data.MessageStatus

/**
 * A note when an answer is ready while the app is off the screen: the user asked, left, and
 * is told once, in that thread's own note. Nothing when the app is in view, when the answer was
 * stopped or failed, or when notes are not allowed. On a locked screen it says only that an
 * answer is ready, never its words. Coming back to the app takes every such note away.
 */
class AnswerNotice(
    private val context: Context,
    private val dao: ChatDao,
    private val agents: AgentRegistry,
    private val scope: CoroutineScope,
) {
    /** Whether a screen of the app is in view; `LotusApp` keeps it. */
    @Volatile private var shown = false
    private val posted = HashSet<Int>()

    fun onShown() {
        shown = true
        val ids = synchronized(posted) { posted.toList().also { posted.clear() } }
        val manager = NotificationManagerCompat.from(context)
        ids.forEach(manager::cancel)
    }

    fun onHidden() {
        shown = false
    }

    /** A run in [threadId] has ended, with [waiting] cards still to be answered. */
    fun settled(threadId: String, waiting: Int = 0) {
        if (shown) return
        scope.launch {
            runCatching {
                val thread = dao.threadNow(threadId) ?: return@launch
                val text = if (waiting > 0) {
                    context.getString(R.string.answer_notice_waiting, waiting)
                } else {
                    val last = dao.messagesNow(threadId).lastOrNull { !it.fromUser && it.toolCallId == null } ?: return@launch
                    if (last.status != MessageStatus.Done) return@launch
                    noticeText(last.text).ifEmpty { return@launch }
                }
                post(threadId, Agent(thread.agent), text)
            }.onFailure { Log.w(TAG, "No note for an answer", it) }
        }
    }

    private fun post(threadId: String, agent: Agent, text: String) {
        if (shown) return
        val name = when (val n = agents.of(agent).name) {
            is Label.Res -> context.getString(n.id)
            is Label.Plain -> n.text
        }
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java)
                // The data URI keeps each thread's intent apart; extras do not.
                .setData("lotus://chat/$threadId".toUri())
                .putExtra(MainActivity.EXTRA_OPEN_THREAD, threadId)
                .putExtra(MainActivity.EXTRA_OPEN_AGENT, agent.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // What a locked screen shows: that something is ready, not what.
        val public = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_lotus)
            .setContentTitle(name)
            .setContentText(context.getString(R.string.answer_notice_ready))
            .build()
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_lotus)
            .setContentTitle(name)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        val id = threadId.hashCode()
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
            synchronized(posted) { posted += id }
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification permission withdrawn", e)
        }
    }

    companion object {
        private const val TAG = "AnswerNotice"
        const val CHANNEL = "answers"

        fun createChannel(context: Context) {
            val channel = NotificationChannel(CHANNEL, context.getString(R.string.answer_channel), NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = context.getString(R.string.answer_channel_hint) }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}

/** An answer's opening as a note shows it: plain words, no markdown marks, on one line, at most [max] characters. */
internal fun noticeText(answer: String, max: Int = 120): String {
    val plain = answer
        .replace(Regex("""\[\d+(?:[,，]\s*\d+)*]"""), "")
        .replace(Regex("""(?m)^\s*(#{1,6}|>|[-*+]|\d+\.)\s+"""), "")
        .replace(Regex("""[*_`]"""), "")
        .replace(Regex("""\s+"""), " ")
        .trim()
    return if (plain.length <= max) plain else plain.take(max).trimEnd() + "…"
}
