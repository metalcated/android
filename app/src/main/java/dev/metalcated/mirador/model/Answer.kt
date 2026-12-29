package dev.metalcated.mirador.model

import dev.metalcated.mirador.core.AnswerKind
import dev.metalcated.mirador.core.AttachmentInfo
import dev.metalcated.mirador.core.MailMessage

/**
 * How a thread is answered: the Thread screen's Reply, Reply all and Forward, and in its More
 * menu and a row's Forward as attachment (the latest message as it arrived, an `.eml`) and
 * Reply with attachments (a reply that takes the message's own files along, [filesToAnswer]).
 * (iOS: Answer.swift.)
 */
enum class Answer(val kind: AnswerKind) {
    Reply(AnswerKind.REPLY),
    ReplyAll(AnswerKind.REPLY_ALL),
    Forward(AnswerKind.FORWARD),
    ForwardAsAttachment(AnswerKind.FORWARD_AS_ATTACHMENT),
    ReplyWithAttachments(AnswerKind.REPLY),
}

/**
 * The files Reply with attachments takes along: those of the latest of [messages] (oldest
 * first) or, when it has none, of the newest one before it that has, as when someone answered
 * "thanks" to the message with the file. Not a calendar invitation, which is answered by
 * itself, nor what is on a draft or a message in Trash or Spam.
 */
fun filesToAnswer(messages: List<MailMessage>): List<AttachmentInfo> {
    val latest = messages.lastOrNull() ?: return emptyList()
    return messages.asReversed()
        .filter { it === latest || (!it.draft && it.bin == latest.bin) }
        .map { message -> message.attachments.filterNot { CalendarInvite.isInvite(it.name, it.mime) } }
        .firstOrNull { it.isNotEmpty() }
        .orEmpty()
}

/**
 * Whether Reply with attachments has any to take along ([filesToAnswer]): by the thread's
 * messages once they are read, before that by what its row says ([listed]).
 */
fun AppState.hasFilesToAnswer(key: ThreadKey, listed: Boolean? = thread(key)?.hasAttachments): Boolean {
    val messages = opened[key]?.messages?.takeIf { it.isNotEmpty() } ?: return listed == true
    return filesToAnswer(messages).isNotEmpty()
}
