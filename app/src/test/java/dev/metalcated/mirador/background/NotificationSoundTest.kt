package dev.metalcated.mirador.background

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotificationSoundTest {
    @Test fun aSavedSoundComesBackAndAnythingElseIsMiradorsChime() {
        for (sound in NotificationSound.entries) assertEquals(sound, NotificationSound.of(sound.saved))
        assertEquals(NotificationSound.MiradorChime, NotificationSound.of(null))
        assertEquals(NotificationSound.MiradorChime, NotificationSound.of("siren"))
        assertNull(NotificationSound.known("siren"))
    }

    @Test fun eachSoundHasAChannelOfItsOwnAndTheChimeKeepsNewMails() {
        assertEquals(NotificationSound.entries.size, NotificationSound.entries.map { it.channel }.toSet().size)
        assertEquals("new_mail", NotificationSound.MiradorChime.channel)
    }

    @Test fun theStoreKeepsTheChoice() {
        val store = NotificationStore()
        assertEquals(NotificationSound.MiradorChime, store.sound)
        store.sound = NotificationSound.Ping
        assertEquals(NotificationSound.Ping, store.sound)
    }
}
