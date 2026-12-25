package com.alek.dynamicbar.service

import android.app.Notification
import androidx.core.app.NotificationCompat
import com.alek.dynamicbar.island.MessageActions
import com.alek.dynamicbar.island.ReplyAction

/** Finds the Reply, Like and Mark as read buttons an app put on its message notification. */
object MessageButtons {

    // Most apps don't label what a button does, so its text is the fallback (English only).
    private val LIKE_TITLE = Regex("""like|love|heart|\u2764\uFE0F?|\uD83D\uDC4D""", RegexOption.IGNORE_CASE)
    private val READ_TITLE = Regex("""mark (as )?read""", RegexOption.IGNORE_CASE)

    fun of(n: Notification): MessageActions {
        val actions = buildList {
            for (i in 0 until NotificationCompat.getActionCount(n)) NotificationCompat.getAction(n, i)?.let(::add)
            // Some apps only offer these to watches or cars.
            addAll(NotificationCompat.WearableExtender(n).actions)
            addAll(NotificationCompat.getInvisibleActions(n))
        }.filter { it.actionIntent != null }

        val replies = actions.filter { a -> a.remoteInputs.orEmpty().any { it.allowFreeFormInput } }
        val reply = replies.firstOrNull { it.semanticAction == NotificationCompat.Action.SEMANTIC_ACTION_REPLY }
            ?: replies.firstOrNull()

        fun button(semantic: Int, title: Regex) = actions
            .filter { it.remoteInputs.isNullOrEmpty() }
            .let { plain ->
                plain.firstOrNull { it.semanticAction == semantic }
                    ?: plain.firstOrNull { title.matches(it.title?.toString()?.trim().orEmpty()) }
            }?.actionIntent

        return MessageActions(
            reply = reply?.let { ReplyAction(it.actionIntent!!, it.remoteInputs.orEmpty().toList()) },
            like = button(NotificationCompat.Action.SEMANTIC_ACTION_THUMBS_UP, LIKE_TITLE),
            markRead = button(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ, READ_TITLE),
        )
    }

    /** True when the newest message in the conversation is the user's own, such as a reply just sent. */
    fun lastIsMine(n: Notification): Boolean = runCatching {
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
        val last = style?.messages?.lastOrNull() ?: return false
        val sender = last.person ?: return true
        sender.key != null && sender.key == style.user.key
    }.getOrDefault(false)
}
