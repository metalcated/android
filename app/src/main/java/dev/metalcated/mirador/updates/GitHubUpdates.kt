package dev.metalcated.mirador.updates

import dev.metalcated.mirador.BuildConfig
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Mirador's releases on GitHub, for a copy that no store installed. The address of the newest
 * release answers by sending on to that release's page, whose address ends in its version;
 * nothing else is read. While there is no release it sends on to the list of them.
 */
class GitHubUpdates(
    override val page: String = PAGE,
    private val running: String = BuildConfig.VERSION_NAME,
) : UpdateSource {
    override suspend fun newer(): NewVersion? = withContext(Dispatchers.IO) {
        val connection = URI(page).toURL().openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "HEAD"
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            connection.useCaches = false
            // Android's own words here would name the phone and its version.
            connection.setRequestProperty("User-Agent", "Mozilla/5.0")
            val status = connection.responseCode
            val next = connection.getHeaderField("Location")
            if (status !in 300..399 || next == null) throw IOException("no release page: $status")
            versionIn(next)?.takeIf { UpdateCheck.isNewer(it, running) }?.let { NewVersion(it) }
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        const val PAGE = "https://github.com/metalcated/mirador-android/releases/latest"

        /** The version in a release page's address (`…/releases/tag/v0.1.1201`); null for any other. */
        fun versionIn(address: String): String? =
            Regex("""/releases/tag/v(\d+(?:\.\d+)+)$""").find(address)?.groupValues?.get(1)
    }
}
