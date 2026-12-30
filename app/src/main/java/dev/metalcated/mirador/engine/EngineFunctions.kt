package dev.metalcated.mirador.engine

import dev.metalcated.mirador.core.Authenticity
import dev.metalcated.mirador.core.ComputerSetup
import dev.metalcated.mirador.core.DnsServer
import dev.metalcated.mirador.core.DnsServerCheck
import dev.metalcated.mirador.core.DraftParts
import dev.metalcated.mirador.core.DraftQuote
import dev.metalcated.mirador.core.EventDraft
import dev.metalcated.mirador.core.EventRule
import dev.metalcated.mirador.core.KeptSignaturePicture
import dev.metalcated.mirador.core.MailtoDraft
import dev.metalcated.mirador.core.PaletteColor
import dev.metalcated.mirador.core.PhoneSetup
import dev.metalcated.mirador.core.Preferences
import dev.metalcated.mirador.core.SendLaterTime
import dev.metalcated.mirador.core.SignaturePicturePlacement
import dev.metalcated.mirador.core.SignaturePictureSize
import dev.metalcated.mirador.core.SnoozeGuess
import dev.metalcated.mirador.core.SnoozeTime
import dev.metalcated.mirador.core.ThreadAction
import dev.metalcated.mirador.core.TimeOfDay
import dev.metalcated.mirador.core.Unsubscribe

/**
 * The engine's free functions the app calls (outside [MailEngine]): what undoes an action,
 * whose remote images load, the snooze times, a typed time, an unsubscribe link, the search a
 * person picked in Search runs, the colours an account or label can be given, a settings
 * backup's file name, and fetching a remote image. The iOS app has `fetchRemoteImage` on its `MailEngine`; the rest it calls
 * from MiradorCore directly. Behind an interface here so the sample mail never reaches the web
 * and the JVM tests, which have no native engine, can answer them.
 *
 * All but [fetchRemoteImage] are memory only and may run anywhere; [fetchRemoteImage] goes to
 * the network, so it runs on an engine thread ([EngineHost.call]).
 *
 * Writing uses the rest: the HTML a message is sent and saved as, a saved draft taken apart
 * again, a `mailto:` link, the address check and Send later's times. The engine builds and
 * cleans that HTML, so quoted and forwarded mail only ever enters the editor through it.
 */
interface EngineFunctions {
    fun undoAction(action: ThreadAction): ThreadAction?
    fun imagesLoad(preferences: Preferences, address: String, authenticity: Authenticity): Boolean
    fun imagesEntry(address: String, wholeDomain: Boolean): String?
    fun imagesListed(imagesFrom: List<String>, address: String): Boolean
    fun snoozeTimes(): List<SnoozeTime>
    fun parseTime(text: String): TimeOfDay?
    fun dayTime(year: Int, month: UInt, day: UInt, time: TimeOfDay): Long?

    /** A snooze or send later time typed in words, from [nowMs]; null when it is not one still ahead. [monthFirst]: "3/4" is March 4. */
    fun parseSnoozeText(text: String, nowMs: Long, monthFirst: Boolean): SnoozeGuess? = null

    /** Forms [parseSnoozeText] reads, to show: English words only in [english]; a few when [brief]. */
    fun snoozeTextExamples(english: Boolean, brief: Boolean): String = ""

    fun unsubscribeAction(link: String): Unsubscribe?

    /** Search's `with:` words for all the mail exchanged with [address]; null for one that cannot be searched for. */
    fun peopleSearchQuery(address: String): String?

    /** One remote image: https on a public host only, size-capped. Network. */
    fun fetchRemoteImage(url: String): ByteArray

    /** Whether the text is one email address. */
    fun isEmailAddress(text: String): Boolean

    /** A message's HTML: what was written, the signature, and the earlier message quoted as text. */
    fun messageHtml(written: String, signature: String?, quoted: String?): String

    /** A message's HTML over a saved draft's own quote block, kept exactly as it was. */
    fun messageHtmlQuoting(written: String, signature: String?, quote: String): String

    /** A saved draft's HTML cut into what was written and its quote block; null without one. */
    fun draftParts(html: String): DraftQuote?

    /** A saved draft's HTML cut into what was written and the signature it was saved with. */
    fun splitDraftHtml(html: String): DraftParts

    /** Text as the editor's HTML: a `<div>` per line, escaped. */
    fun textToHtml(text: String): String

    /** A `mailto:` link as a new message; null when it is not one. */
    fun parseMailto(link: String): MailtoDraft?

    /** The `mirador://message/…` link to the email with this Message-ID; null when it is not one. */
    fun messageLink(messageId: String): String?

    /** The Message-ID a Mirador link names; null for a link this version does not read. */
    fun parseMessageLink(link: String): String?

    /** The times Send later offers from now. */
    fun sendLaterTimes(): List<SendLaterTime>

    /** How long learning contacts pauses before each page, in seconds. */
    fun contactScanPauseSeconds(): UInt

    /**
     * Prepares a picture for signatures (PNG, JPEG, GIF or WebP, up to 10 MB) and keeps it in
     * the engine's folder: small, upright, and without what else the file carried (where a
     * photo was taken). Throws when it cannot. Disk, so on an engine thread.
     */
    fun addSignaturePicture(bytes: ByteArray): KeptSignaturePicture

    /** A signature's text (HTML, may be empty) with a kept picture put in, to save (`mirador-sig:`). */
    fun signaturePictureHtml(
        text: String,
        picture: KeptSignaturePicture,
        alt: String,
        placement: SignaturePicturePlacement,
        size: SignaturePictureSize,
    ): String

    /** A kept picture's `mirador-sig:` address as a `data:` image; null when it is no longer kept. Disk. */
    fun signaturePictureDataUri(src: String): String?

    /** A signature's HTML with its kept pictures as `data:` images. To show, never to save. Disk. */
    fun signatureHtmlShown(html: String): String

    /** The public servers encrypted DNS can ask, in the order to list them. */
    fun dnsServers(): List<DnsServer> = emptyList()

    /** The address typed for a server of one's own, as it is kept. Throws `DnsAddressException` when it cannot be used. */
    fun dnsServerAddress(typed: String): String = typed

    /** Whether the encrypted DNS server at [address] answers from here; null when it is not known. Network, up to fifteen seconds. */
    fun checkDnsServer(address: String): DnsServerCheck? = null

    /** The engine's version, for Settings › About; empty where there is no engine. */
    fun coreVersion(): String = ""

    /** The colours an account or a label can be given, in the Mac's order (Gmail's own). */
    fun colorPalette(): List<PaletteColor>

    /** A label's own name with each "/" as one that looks the same and does not nest it ("Orders/Shipped" is Shipped inside Orders). */
    fun lookAlikeSlash(name: String): String = name.replace('/', '\u2215')

    /** The longest a Space's name is kept, in characters (the name field cuts it there). */
    fun spaceNameChars(): UInt = 40u

    /** The name a settings backup is offered under ("Mirador Settings.json"). */
    fun settingsBackupFileName(): String

    /** Whether a scanned code is one Mirador shows on a computer, to set a phone up from it. */
    fun isPhoneSetupCode(text: String): Boolean = false

    /** One scan of a computer's code: what fetches its accounts (`receive`, the local network). */
    fun phoneSetup(): PhoneSetup = PhoneSetup()

    /** Whether such a code is of a computer without accounts, which asks for some: for [computerSetup], not [phoneSetup]. */
    fun isComputerRequestCode(text: String): Boolean = false

    /** One scan of such a code: what connects to its computer (`connect`, the local network). */
    fun computerSetup(): ComputerSetup = ComputerSetup()

    /** Whether an attachment's type is an OpenPGP key someone sent. */
    fun isOpenpgpKeyFile(mime: String): Boolean = mime.trim().equals("application/pgp-keys", ignoreCase = true)

    // The calendar's editor

    /** The rules an event starting on [day] ("2026-12-27") is offered: daily, weekly, and so on. */
    fun eventRuleChoices(day: String): List<EventRule> = emptyList()

    /** A weekly rule with [weekday] (1 is Monday) taken in or out; the last one stays. */
    fun eventRuleToggling(rule: EventRule, weekday: UByte, start: String): EventRule = rule

    /** An event at another start ("2026-12-27T14:00"): its end keeps its distance, its rule its days. */
    fun eventDraftStarting(draft: EventDraft, start: String): EventDraft = draft.copy(start = start)

    fun eventEndsBeforeStart(draft: EventDraft): Boolean = draft.end < draft.start

    /** The engine's own. */
    object Live : EngineFunctions {
        override fun lookAlikeSlash(name: String) = dev.metalcated.mirador.core.lookAlikeSlash(name)
        override fun eventRuleChoices(day: String) = dev.metalcated.mirador.core.eventRuleChoices(day)
        override fun eventRuleToggling(rule: EventRule, weekday: UByte, start: String) =
            dev.metalcated.mirador.core.eventRuleToggling(rule, weekday, start)
        override fun eventDraftStarting(draft: EventDraft, start: String) = dev.metalcated.mirador.core.eventDraftStarting(draft, start)
        override fun eventEndsBeforeStart(draft: EventDraft) = dev.metalcated.mirador.core.eventEndsBeforeStart(draft)
        override fun isOpenpgpKeyFile(mime: String) = dev.metalcated.mirador.core.isOpenpgpKeyFile(mime)
        override fun undoAction(action: ThreadAction) = dev.metalcated.mirador.core.undoAction(action)
        override fun imagesLoad(preferences: Preferences, address: String, authenticity: Authenticity) =
            dev.metalcated.mirador.core.imagesLoad(preferences, address, authenticity)
        override fun imagesEntry(address: String, wholeDomain: Boolean) = dev.metalcated.mirador.core.imagesEntry(address, wholeDomain)
        override fun imagesListed(imagesFrom: List<String>, address: String) = dev.metalcated.mirador.core.imagesListed(imagesFrom, address)
        override fun snoozeTimes() = dev.metalcated.mirador.core.snoozeTimes()
        override fun parseTime(text: String) = dev.metalcated.mirador.core.parseTime(text)
        override fun dayTime(year: Int, month: UInt, day: UInt, time: TimeOfDay) = dev.metalcated.mirador.core.dayTime(year, month, day, time)
        override fun parseSnoozeText(text: String, nowMs: Long, monthFirst: Boolean) =
            dev.metalcated.mirador.core.parseSnoozeText(text, nowMs, monthFirst)
        override fun snoozeTextExamples(english: Boolean, brief: Boolean) = dev.metalcated.mirador.core.snoozeTextExamples(english, brief)
        override fun unsubscribeAction(link: String) = dev.metalcated.mirador.core.unsubscribeAction(link)
        override fun peopleSearchQuery(address: String) = dev.metalcated.mirador.core.peopleSearchQuery(address)
        override fun fetchRemoteImage(url: String) = dev.metalcated.mirador.core.fetchRemoteImage(url)
        override fun isEmailAddress(text: String) = dev.metalcated.mirador.core.isEmailAddress(text)
        override fun messageHtml(written: String, signature: String?, quoted: String?) =
            dev.metalcated.mirador.core.messageHtml(written, signature, quoted)
        override fun messageHtmlQuoting(written: String, signature: String?, quote: String) =
            dev.metalcated.mirador.core.messageHtmlQuoting(written, signature, quote)
        override fun draftParts(html: String) = dev.metalcated.mirador.core.draftParts(html)
        override fun splitDraftHtml(html: String) = dev.metalcated.mirador.core.splitDraftHtml(html)
        override fun textToHtml(text: String) = dev.metalcated.mirador.core.textToHtml(text)
        override fun parseMailto(link: String) = dev.metalcated.mirador.core.parseMailto(link)
        override fun messageLink(messageId: String) = dev.metalcated.mirador.core.messageLink(messageId)
        override fun parseMessageLink(link: String) = dev.metalcated.mirador.core.parseMessageLink(link)
        override fun sendLaterTimes() = dev.metalcated.mirador.core.sendLaterTimes()
        override fun contactScanPauseSeconds() = dev.metalcated.mirador.core.contactScanPauseSeconds()
        override fun addSignaturePicture(bytes: ByteArray) = dev.metalcated.mirador.core.addSignaturePicture(bytes)
        override fun signaturePictureHtml(
            text: String,
            picture: KeptSignaturePicture,
            alt: String,
            placement: SignaturePicturePlacement,
            size: SignaturePictureSize,
        ) = dev.metalcated.mirador.core.signaturePictureHtml(text, picture, alt, placement, size)
        override fun signaturePictureDataUri(src: String) = dev.metalcated.mirador.core.signaturePictureDataUri(src)
        override fun signatureHtmlShown(html: String) = dev.metalcated.mirador.core.signatureHtmlShown(html)
        private val dns by lazy { dev.metalcated.mirador.core.dnsServers() }
        override fun dnsServers() = dns
        override fun dnsServerAddress(typed: String) = dev.metalcated.mirador.core.dnsServerAddress(typed)
        override fun checkDnsServer(address: String): DnsServerCheck? = dev.metalcated.mirador.core.checkDnsServer(address)
        override fun coreVersion() = dev.metalcated.mirador.core.coreVersion()
        private val palette by lazy { dev.metalcated.mirador.core.colorPalette() }
        override fun colorPalette() = palette
        override fun spaceNameChars() = dev.metalcated.mirador.core.spaceNameChars()
        override fun settingsBackupFileName() = dev.metalcated.mirador.core.settingsBackupFileName()
        override fun isPhoneSetupCode(text: String) = dev.metalcated.mirador.core.isPhoneSetupCode(text)
        override fun isComputerRequestCode(text: String) = dev.metalcated.mirador.core.isComputerRequestCode(text)
    }
}
