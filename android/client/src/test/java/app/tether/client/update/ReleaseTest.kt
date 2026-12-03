package app.tether.client.update

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** The update rules: only the official repository, stable tags, this app's exact APK and SHA256SUMS (#19). */
class ReleaseTest {
    private val base = "https://github.com/hffygg/tetherfork/releases/download/v1.3.0"

    private fun asset(name: String, url: String = "$base/$name", size: Long = 12_000_000) =
        JSONObject().put("name", name).put("browser_download_url", url).put("size", size)

    private fun latest(tag: String = "v1.3.0", vararg assets: JSONObject = arrayOf(
        asset("Tether-A54-1.3.0.apk"), asset("Tether-Client-1.3.0.apk"), asset("SHA256SUMS", size = 400))) =
        JSONObject().put("tag_name", tag).put("draft", false).put("prerelease", false).put("assets", JSONArray(assets.toList()))

    @Test fun stableTagsOnly() {
        assertEquals("1.2.10", Release.stableVersion("v1.2.10"))
        assertNull(Release.stableVersion("v1.3.0-rc.1"))
        assertNull(Release.stableVersion("1.3.0"))
    }

    @Test fun picksThisAppsApkOnly() {
        val gateway = Release.fromLatest(latest(), "Tether-A54", "1.2.9")!!
        assertEquals("1.3.0", gateway.version)
        assertEquals(1_030_099L, gateway.versionCode)
        assertEquals("$base/Tether-A54-1.3.0.apk", gateway.apkUrl)
        assertEquals("$base/SHA256SUMS", gateway.sumsUrl)
        assertEquals("Tether-Client-1.3.0.apk", Release.fromLatest(latest(), "Tether-Client", null)!!.apkName)
    }

    @Test fun upToDateOrNewerIsNoUpdate() {
        assertNull(Release.fromLatest(latest(), "Tether-A54", "1.3.0"))
        assertNull(Release.fromLatest(latest(), "Tether-A54", "1.3.1"))
    }

    @Test fun aStableReleaseUpdatesItsReleaseCandidate() {
        assertEquals("1.3.0", Release.fromLatest(latest(), "Tether-A54", "1.3.0-rc.2")!!.version)
    }

    @Test fun fromOnePointFiveOnTheVersionNameDecidesNotTheVersionCode() {
        val v151 = latest("v1.5.1", asset("Tether-A54-1.5.1.apk", url = "https://github.com/hffygg/tetherfork/releases/download/v1.5.1/Tether-A54-1.5.1.apk"),
            asset("SHA256SUMS", url = "https://github.com/hffygg/tetherfork/releases/download/v1.5.1/SHA256SUMS", size = 400))
        // 1.5.1 keeps 1.5.0's versionCode, and is still offered to 1.5.0 (and to a phone sent back to 1.5.0).
        val r = Release.fromLatest(v151, "Tether-A54", "1.5.0")!!
        assertEquals(1_050_099L, r.versionCode)
        assertNull(Release.fromLatest(v151, "Tether-A54", "1.5.1"))
        assertNull(Release.fromLatest(v151, "Tether-A54", "1.6.0"))
    }

    @Test fun refusesPrereleasesDraftsAndOtherTags() {
        for (json in listOf(latest().put("prerelease", true), latest().put("draft", true), latest(tag = "v1.3.0-rc.1"),
            latest(tag = "nightly"))) {
            assertThrows(UpdateError::class.java) { Release.fromLatest(json, "Tether-A54", null) }
        }
    }

    @Test fun neverOffersADebugSignedBuildOrAFileFromElsewhere() {
        val sums = asset("SHA256SUMS", size = 400)
        for (apk in listOf(
            asset("Tether-A54-1.3.0-debug-signed.apk"),                                         // CI build without the release key
            asset("Tether-A54-1.3.0.apk", url = "https://example.com/Tether-A54-1.3.0.apk"),     // another host
            asset("Tether-A54-1.3.0.apk", url = base.replace("hffygg", "someone") + "/Tether-A54-1.3.0.apk"),   // a fork
            asset("Tether-A54-1.3.0.apk", size = 0),
        )) {
            assertThrows(UpdateError::class.java) { Release.fromLatest(latest("v1.3.0", apk, sums), "Tether-A54", null) }
        }
        // No SHA256SUMS: nothing to check against, so no update.
        assertThrows(UpdateError::class.java) { Release.fromLatest(latest("v1.3.0", asset("Tether-A54-1.3.0.apk")), "Tether-A54", null) }
    }

    @Test fun takesThisForksTestSignedApk() {
        val r = Release.fromLatest(latest("v1.3.0", asset("Tether-Client-1.3.0-test-signed.apk"), asset("SHA256SUMS", size = 400)), "Tether-Client", null)!!
        assertEquals("Tether-Client-1.3.0-test-signed.apk", r.apkName)
        assertEquals("$base/Tether-Client-1.3.0-test-signed.apk", r.apkUrl)
        // Both: the release-signed one.
        assertEquals("Tether-Client-1.3.0.apk", Release.fromLatest(latest("v1.3.0", asset("Tether-Client-1.3.0-test-signed.apk"),
            asset("Tether-Client-1.3.0.apk"), asset("SHA256SUMS", size = 400)), "Tether-Client", null)!!.apkName)
    }

    @Test fun readsTheSumThatSha256sumWrote() {
        val a = "a".repeat(64)
        val b = "B".repeat(64)
        val sums = "$a  Tether-1.3.0-unsigned.ipa\r\n$b *Tether-A54-1.3.0.apk\n${"c".repeat(64)}  Tether-Client-1.3.0.apk\n"
        assertEquals("b".repeat(64), Release.sumFor(sums, "Tether-A54-1.3.0.apk"))
        assertEquals("c".repeat(64), Release.sumFor(sums, "Tether-Client-1.3.0.apk"))
        assertNull(Release.sumFor(sums, "Tether-A54-1.3.1.apk"))
        assertNull(Release.sumFor("${"d".repeat(63)}  Tether-A54-1.3.0.apk", "Tether-A54-1.3.0.apk"))
    }
}
