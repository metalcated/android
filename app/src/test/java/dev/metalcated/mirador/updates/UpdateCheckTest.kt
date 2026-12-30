package dev.metalcated.mirador.updates

import android.content.SharedPreferences
import com.sun.net.httpserver.HttpServer
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class UpdateCheckTest {
    /** SharedPreferences in memory (the JVM has no Android). */
    private class Prefs : SharedPreferences {
        val values = mutableMapOf<String, Any?>()
        override fun getAll() = values
        override fun getString(key: String, defValue: String?) = values[key] as String? ?: defValue
        override fun getStringSet(key: String, defValues: MutableSet<String>?) = defValues
        override fun getInt(key: String, defValue: Int) = defValue
        override fun getLong(key: String, defValue: Long) = values[key] as Long? ?: defValue
        override fun getFloat(key: String, defValue: Float) = defValue
        override fun getBoolean(key: String, defValue: Boolean) = values[key] as Boolean? ?: defValue
        override fun contains(key: String) = key in values
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            override fun putString(key: String, value: String?) = apply { values[key] = value }
            override fun putStringSet(key: String, values: MutableSet<String>?) = this
            override fun putInt(key: String, value: Int) = this
            override fun putLong(key: String, value: Long) = apply { values[key] = value }
            override fun putFloat(key: String, value: Float) = this
            override fun putBoolean(key: String, value: Boolean) = apply { values[key] = value }
            override fun remove(key: String) = apply { values.remove(key) }
            override fun clear() = apply { values.clear() }
            override fun commit() = true
            override fun apply() = Unit
        }
    }

    private class Source(var answer: () -> NewVersion?) : UpdateSource {
        var asked = 0
        override val page = "https://example.com"
        override suspend fun newer(): NewVersion? {
            asked++
            return answer()
        }
    }

    private val prefs = Prefs()
    private var time = 1_800_000_000_000L
    private val source = Source { null }
    /** The app started anew: the same preferences, nothing in memory. */
    private fun started() = UpdateCheck(source, prefs) { time }

    @Test fun looksWhenItComesToTheFrontAndThenEverySixHours() = runBlocking {
        val updates = started()
        updates.cameToFront()
        assertEquals(1, source.asked)
        assertEquals(UpdateState.Outcome.Current, updates.state.value.last)
        time += TimeUnit.HOURS.toMillis(5)
        updates.cameToFront()
        started().cameToFront()
        assertEquals(1, source.asked)
        time += TimeUnit.HOURS.toMillis(1)
        updates.cameToFront()
        assertEquals(2, source.asked)
        // The phone's clock set back a week.
        time -= TimeUnit.DAYS.toMillis(7)
        updates.cameToFront()
        assertEquals(3, source.asked)
    }

    @Test fun aNewerVersionIsToldOnceAndOfferedUntilItIsTaken() = runBlocking {
        source.answer = { NewVersion("0.1.1201") }
        val updates = started()
        updates.cameToFront()
        assertEquals(NewVersion("0.1.1201"), updates.state.value.found)
        assertTrue(updates.state.value.isNews)
        updates.told()
        assertFalse(updates.state.value.isNews)
        assertEquals(NewVersion("0.1.1201"), updates.state.value.found)
        // Started anew an hour later: Settings offers it again, and the card stays away.
        time += TimeUnit.HOURS.toMillis(1)
        val again = started()
        again.cameToFront()
        assertEquals(NewVersion("0.1.1201"), again.state.value.found)
        assertFalse(again.state.value.isNews)
        // The next one is news.
        source.answer = { NewVersion("0.1.1202") }
        again.check()
        assertTrue(again.state.value.isNews)
        // Taken: nothing is offered.
        source.answer = { null }
        val updated = started()
        updated.cameToFront()
        assertNull(updated.state.value.found)
        assertEquals(UpdateState.Outcome.Current, updated.state.value.last)
    }

    @Test fun aVersionWithoutANameIsToldOnceToo() = runBlocking {
        source.answer = { NewVersion(null) }
        val updates = started()
        updates.check()
        assertTrue(updates.state.value.isNews)
        updates.told()
        updates.check()
        assertFalse(updates.state.value.isNews)
        assertEquals(NewVersion(null), updates.state.value.found)
    }

    @Test fun withoutAnAnswerItAsksAgainTheNextTime() = runBlocking {
        source.answer = { throw IOException("offline") }
        val updates = started()
        updates.cameToFront()
        assertEquals(UpdateState.Outcome.Failed, updates.state.value.last)
        assertFalse(updates.state.value.isChecking)
        source.answer = { NewVersion("0.1.1201") }
        updates.cameToFront()
        assertEquals(2, source.asked)
        // Offline later on: what was found stays offered.
        source.answer = { throw IOException("offline") }
        updates.check()
        assertEquals(NewVersion("0.1.1201"), updates.state.value.found)
    }

    @Test fun comparesVersionsNumberByNumber() {
        assertTrue(UpdateCheck.isNewer("0.1.1201", "0.1.13"))
        assertTrue(UpdateCheck.isNewer("0.2", "0.1.9999"))
        assertTrue(UpdateCheck.isNewer("1.0.1", "1.0"))
        assertFalse(UpdateCheck.isNewer("0.1.13", "0.1.13"))
        assertFalse(UpdateCheck.isNewer("1.0", "1.0.0"))
        assertFalse(UpdateCheck.isNewer("0.1.12", "0.1.1201"))
        assertFalse(UpdateCheck.isNewer("next", "0.1.13"))
        assertFalse(UpdateCheck.isNewer("0.1.13", ""))
    }

    /** What GitHub's address of the newest release answers, and what it was asked with. */
    private fun answered(status: Int, location: String?, running: String = "0.1.13"): Pair<Result<NewVersion?>, Map<String, List<String>>> {
        val asked = mutableMapOf<String, List<String>>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            asked["method"] = listOf(exchange.requestMethod)
            asked.putAll(exchange.requestHeaders)
            if (location != null) exchange.responseHeaders.add("Location", location)
            exchange.sendResponseHeaders(status, -1)
            exchange.close()
        }
        server.start()
        try {
            val github = GitHubUpdates("http://127.0.0.1:${server.address.port}/latest", running)
            return runBlocking { runCatching { github.newer() } } to asked
        } finally {
            server.stop(0)
        }
    }

    @Test fun readsTheNewestReleaseFromWhereGitHubSendsOn() {
        val releases = "https://github.com/metalcated/mirador-android/releases"
        assertEquals(NewVersion("0.1.1301"), answered(302, "$releases/tag/v0.1.1301").first.getOrThrow())
        assertNull(answered(302, "$releases/tag/v0.1.1301", running = "0.1.1301").first.getOrThrow())
        // No release yet.
        assertNull(answered(302, releases).first.getOrThrow())
        // Not a version, and another tag's name.
        assertNull(answered(302, "$releases/tag/nightly").first.getOrThrow())
        assertNull(answered(302, "$releases/tag/v0.1.1301-beta").first.getOrThrow())
        for (status in listOf(200, 404, 500)) {
            if (answered(status, null).first.isSuccess) fail("$status is no answer")
        }
    }

    @Test fun asksWithoutSayingWhoOrWhatAsks() {
        val asked = answered(302, "https://github.com/metalcated/mirador-android/releases").second
        assertEquals(listOf("HEAD"), asked["method"])
        val everything = asked.values.flatten().joinToString("\n")
        assertFalse(everything, Regex("mirador|dalvik|android|0\\.1\\.13|java", RegexOption.IGNORE_CASE).containsMatchIn(everything))
        assertTrue(asked.keys.none { it.equals("Cookie", ignoreCase = true) })
    }
}
