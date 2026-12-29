package dev.metalcated.mirador.model

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/** Settings › Appearance › App icon ([AppIcon]), kept on the phone, and the manifest's entry for each. */
class AppIconTest {
    private val android = "http://schemas.android.com/apk/res/android"

    private fun elements(file: String, tag: String): List<Element> {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val found = factory.newDocumentBuilder().parse(File(file)).getElementsByTagName(tag)
        return List(found.length) { found.item(it) as Element }
    }

    private fun Element.has(tag: String, name: String) = getElementsByTagName(tag).let { found ->
        List(found.length) { found.item(it) as Element }.any { it.getAttributeNS(android, "name") == name }
    }

    @Test fun thePickIsKeptAndTheLauncherFollows() = runTest {
        val settings = DeviceSettings()
        val shown = mutableListOf<AppIcon>()
        fun app() = AppModel(open = { error("no engine") }, device = Device(settings = settings, launcher = { shown += it }))
        val app = app()
        assertEquals(AppIcon.Sealed, app.state.value.appIcon)
        // Nothing is asked of the launcher until a pick.
        assertTrue(shown.isEmpty())
        app.setAppIcon(AppIcon.Rose)
        assertEquals(AppIcon.Rose, app.state.value.appIcon)
        assertEquals(AppIcon.Rose, app().state.value.appIcon)
        app.setAppIcon(AppIcon.Sealed)
        assertEquals(AppIcon.Sealed, app().state.value.appIcon)
        assertEquals(listOf(AppIcon.Rose, AppIcon.Sealed), shown)
    }

    @Test fun anIconThisVersionDoesNotKnowIsTheAppsOwn() {
        assertEquals(AppIcon.HorizonNight, AppIcon.of("horizon-night"))
        for (key in listOf(null, "mirador", "full-moon", "Rose")) assertEquals(AppIcon.Sealed, AppIcon.of(key))
    }

    /** The launcher's entries are the icons, each with its own picture, and only the app's own is on in a new install. */
    @Test fun theManifestHasAnEntryForEachIcon() {
        val entries = elements("src/main/AndroidManifest.xml", "activity-alias").associateBy { it.getAttributeNS(android, "name") }
        assertEquals(AppIcon.entries.map { ".${it.alias}" }, entries.keys.toList())
        for (icon in AppIcon.entries) {
            val entry = entries.getValue(".${icon.alias}")
            assertEquals(".MainActivity", entry.getAttributeNS(android, "targetActivity"))
            assertEquals("${icon == AppIcon.Sealed}", entry.getAttributeNS(android, "enabled"))
            assertEquals("true", entry.getAttributeNS(android, "exported"))
            assertTrue(entry.has("category", "android.intent.category.LAUNCHER"))
            val picture = if (icon == AppIcon.Sealed) "ic_launcher_adaptive" else "ic_app_" + icon.key.replace('-', '_')
            assertEquals("@mipmap/$picture", entry.getAttributeNS(android, "icon"))
            assertTrue(picture, File("src/main/res/mipmap-anydpi/$picture.xml").exists())
        }
    }

    /** With a launcher entry of its own beside them, MainActivity would show twice. */
    @Test fun theActivityItselfIsNotInTheLauncher() {
        val activity = elements("src/main/AndroidManifest.xml", "activity").single { it.getAttributeNS(android, "name") == ".MainActivity" }
        assertTrue(!activity.has("category", "android.intent.category.LAUNCHER"))
        // Links and sign-in pages' answers still open it, whatever the icon.
        assertTrue(activity.has("action", "android.intent.action.SENDTO"))
    }

    /** Themed icons (Android 13 and later) need each icon's shape in one color. */
    @Test fun everyIconHasAShapeForThemedIcons() {
        for (file in File("src/main/res/mipmap-anydpi").listFiles().orEmpty()) {
            assertEquals(file.name, 1, elements(file.path, "monochrome").size)
        }
        assertNull(AppIcon.entries.groupBy { it.key }.values.firstOrNull { it.size > 1 })
    }
}
