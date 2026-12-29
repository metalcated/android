package dev.metalcated.mirador.model

import dev.metalcated.mirador.core.Preferences
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

// Remote images, held back unless asked for, as on the Mac (iOS: ImageChoices.swift): Settings ›
// Appearance › Load remote images is off until someone turns it on here, and the accounts whose
// mail loads them although it is off. Kept on this phone ([DeviceSettings]), and in the backup.
//
// The switch itself is the engine's (`Preferences.loadImages`), which starts with it on, and its
// settings say so whether anyone chose it or not. So its on counts only once someone turned it
// on here ([DeviceSettings.imagesAsked]), also when its settings could not be read and are back
// to how they start.

/** [preferences] as the app follows them: Load remote images on only when someone turned it on here. */
internal fun AppModel.heldBack(preferences: Preferences): Preferences =
    if (preferences.loadImages && !device.settings.imagesAsked) preferences.copy(loadImages = false) else preferences

/**
 * Turns Load remote images off in the engine's settings when it is on there and nobody turned it
 * on here, so that a backup made of them says what the app does. Disk.
 */
internal suspend fun AppModel.holdImagesBack() {
    if (device.settings.imagesAsked) return
    engine(null) { engine ->
        val kept = engine.preferences()
        if (kept.loadImages) engine.setPreferences(kept.copy(loadImages = false))
    }
}

/**
 * Settings › Appearance › Always load images in: whether the account's mail loads its remote
 * images although Load remote images is off, except in Spam and Trash. An open conversation
 * follows at once.
 */
fun AppModel.setLoadsImages(accountId: String, on: Boolean) {
    device.settings.setLoadsImages(accountId, on)
    _state.update { it.copy(imagesIn = if (on) it.imagesIn + accountId else it.imagesIn - accountId) }
}

/**
 * Reads the preferences the engine just imported, with the file's choices about remote images:
 * its Load remote images, and its accounts' own switches by address. A file from before they
 * were held back has it on whether anyone chose it or not: that never turns it on here. An open
 * conversation follows at once.
 */
internal suspend fun AppModel.importImageChoices(bytes: ByteArray) {
    imagesInBackup(bytes)?.let { file ->
        file.loadsAll?.let { device.settings.imagesAsked = it }
        for (account in _state.value.allAccounts) {
            file.accounts[address(account.email)]?.let { device.settings.setLoadsImages(account.id, it) }
        }
    }
    loadReadingOptions()
    device.settings.imagesAsked = _state.value.preferences?.loadImages == true
    holdImagesBack()
}

/** What a backup file says of remote images. */
internal data class ImagesInBackup(
    /** Load remote images, as the file has it; null when it does not say. */
    val loadsAll: Boolean?,
    /** The accounts' switches, by address in lower case. */
    val accounts: Map<String, Boolean>,
)

/** What a backup's [bytes] say of remote images, or null for one from before they were held back. */
internal fun imagesInBackup(bytes: ByteArray): ImagesInBackup? {
    val backup = runCatching { Json.parseToJsonElement(bytes.decodeToString()) as? JsonObject }.getOrNull() ?: return null
    val part = (backup["app"] as? JsonObject)?.get(IMAGES) as? JsonObject ?: return null
    val switches = part[IMAGES_ACCOUNTS] as? JsonObject ?: JsonObject(emptyMap())
    return ImagesInBackup(
        loadsAll = (backup["preferences"] as? JsonObject)?.flag("load_images"),
        accounts = buildMap { for (email in switches.keys) switches.flag(email)?.let { put(address(email), it) } },
    )
}

/** The part as a file has it: the switch of each account here. */
internal fun AppModel.imagesForBackup(): JsonObject = buildJsonObject {
    putJsonObject(IMAGES_ACCOUNTS) {
        for (account in _state.value.allAccounts) put(address(account.email), device.settings.loadsImages(account.id))
    }
}

/**
 * Its name under the backup's `app`, the same on every device: a Mac's file sets a phone's
 * switches, and the other way round. Never renamed, nor what is in it:
 * `{"accounts": {"ana@example.com": true}}`, by address, as ids are each device's own.
 */
internal const val IMAGES = "images"
private const val IMAGES_ACCOUNTS = "accounts"

private fun address(email: String): String = email.trim().lowercase()

/** A JSON `true` or `false`, never a string. */
private fun JsonObject.flag(key: String): Boolean? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
