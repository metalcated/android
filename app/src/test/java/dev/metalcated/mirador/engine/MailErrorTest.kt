package dev.metalcated.mirador.engine

import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.AppPasswordProvider
import dev.metalcated.mirador.core.MiradorException
import dev.metalcated.mirador.model.Words
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The engine's errors in the app's states and words, as iOS's `MailErrorTests`. */
class MailErrorTest {
    @Test fun mapsTheEnginesErrors() {
        val cases = listOf(
            MiradorException.SignedOut("a1") to MailError.SignedOut("a1"),
            MiradorException.SignedOut(null) to MailError.SignedOut(null),
            MiradorException.NeedsAppPassword(null, AppPasswordProvider.YAHOO) to MailError.NeedsAppPassword(null, AppPasswordProvider.YAHOO),
            MiradorException.Offline() to MailError.Offline,
            MiradorException.NotFound() to MailError.NotFound,
            MiradorException.HistoryExpired() to MailError.HistoryExpired,
            MiradorException.NeedsFullAccess() to MailError.NeedsFullAccess,
            MiradorException.Busy() to MailError.Busy,
            MiradorException.Keychain("detail") to MailError.SecretStore,
            MiradorException.Invalid("Not an address.") to MailError.Invalid("Not an address."),
            MiradorException.Failed("The server closed the connection.") to MailError.Failed("The server closed the connection."),
            MiradorException.NeedsConsent("g1") to MailError.NeedsConsent("g1"),
            MiradorException.Unsupported() to MailError.Unsupported,
            MiradorException.UnknownDevice() to MailError.UnknownDevice,
            MiradorException.DeviceRejected() to MailError.DeviceRejected,
        )
        for ((engine, app) in cases) assertEquals(app, MailError.from(engine))
    }

    @Test fun keepsItsOwnAndWordsTheRest() {
        assertEquals(MailError.NotConfigured(OAuthProvider.Microsoft), MailError.from(MailError.NotConfigured(OAuthProvider.Microsoft)))
        assertEquals(MailError.Worded(R.string.error_failed), MailError.from(IllegalStateException("secret detail")))
    }

    @Test fun neverShowsTheSecretStoresDetail() {
        assertEquals(Words.Resource(R.string.error_secret_store), MailError.from(MiradorException.Keychain("secret detail")).words)
    }

    @Test fun titlesAsTheIosApp() {
        assertEquals(R.string.error_title_signed_out, MailError.SignedOut(null).title)
        assertEquals(R.string.error_title_signed_out, MailError.NeedsAppPassword(null, AppPasswordProvider.GOOGLE).title)
        assertEquals(R.string.error_title_not_configured, MailError.NotConfigured(OAuthProvider.Google).title)
        assertEquals(R.string.error_title_offline, MailError.Offline.title)
        assertEquals(R.string.error_title_failed, MailError.Busy.title)
    }

    @Test fun anAppPasswordHasItsProvidersHelp() {
        assertEquals("https://github.com/metalcated/mirador-desktop/blob/main/docs/app-passwords.md#gmail", MailError.NeedsAppPassword(null, AppPasswordProvider.GOOGLE).appPasswordHelp)
        assertEquals("https://github.com/metalcated/mirador-desktop/blob/main/docs/app-passwords.md#icloud", MailError.NeedsAppPassword("a1", AppPasswordProvider.APPLE).appPasswordHelp)
        assertNull(MailError.SignedOut(null).appPasswordHelp)
    }

    @Test fun theEnginesWordsAreShownAsTheyCame() {
        assertEquals(Words.Verbatim("Not an address."), MailError.Invalid("Not an address.").words)
        assertEquals(Words.Resource(R.string.sign_in_google_not_set_up), MailError.NotConfigured(OAuthProvider.Google).words)
    }
}
