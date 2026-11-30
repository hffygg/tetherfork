package app.tether.screens

import android.Manifest
import android.app.AlertDialog
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.ClipboardManager
import android.content.Intent
import android.provider.Settings
import android.widget.CheckBox
import android.widget.ImageView
import app.tether.R
import app.tether.adb.Adb
import app.tether.helper.MicPath
import app.tether.link.Hub
import app.tether.screens.PhoneFixture.app
import app.tether.screens.Screens.alert
import app.tether.screens.Screens.dialogTexts
import app.tether.screens.Screens.has
import app.tether.screens.Screens.started
import app.tether.screens.Screens.tap
import app.tether.screens.Screens.texts
import app.tether.ui.DialerActivity
import app.tether.ui.Language
import app.tether.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

/**
 * The phone app's one screen, tap by tap: Link (pairing code, the moment a device pairs, unpairing), This phone,
 * Setup (each step's button), Audio (the microphone, the call screen, the helper's tools) and Help (the problem
 * report, updates, the language, GitHub).
 */
@RunWith(ScreenRunner::class)
class PhoneMainScreenTest {
    private fun s(id: Int, vararg args: Any) = app.getString(id, *args)
    private lateinit var c: ActivityController<MainActivity>
    private val a get() = c.get()

    @Before fun setUp() {
        Screens.fresh()
        c = PhoneFixture.open(MainActivity::class.java)
        Screens.clearStarted()
    }

    private fun again() { c.pause(); c.resume(); Screens.idle() }

    private fun grantAllSetupPerms() {
        shadowOf(app).grantPermissions(
            Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE, Manifest.permission.POST_NOTIFICATIONS,
            Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS, Manifest.permission.SEND_SMS,
            Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS, Manifest.permission.READ_CALL_LOG,
            Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_PHONE_NUMBERS, Manifest.permission.CALL_PHONE,
            Manifest.permission.ANSWER_PHONE_CALLS,
        )
    }

    // ------------------------------------------------------------------ Setup

    @Test fun oneScreenWithLinkThisPhoneSetupAudioAndHelp() {
        for (t in listOf(R.string.section_link, R.string.ui_this_phone, R.string.section_setup, R.string.section_audio, R.string.section_help))
            assertTrue("${s(t)}: ${texts(a)}", has(a, s(t).uppercase()))
        assertTrue(texts(a).toString(), has(a, s(R.string.state_unpaired)))
    }

    @Test fun thePermissionsStepRequestsThem() {
        tap(a, s(R.string.action_grant))
        val asked = shadowOf(a).lastRequestedPermission
        assertNotNull(asked)
        assertTrue(asked!!.requestedPermissions.contains(Manifest.permission.READ_SMS))
    }

    @Test fun theDialerStepAsksForTheRoleAndSaysWhenItWasNotGiven() {
        grantAllSetupPerms()
        shadowOf(app.getSystemService(RoleManager::class.java)).addAvailableRole(RoleManager.ROLE_DIALER)
        again()
        tap(a, s(R.string.action_set))
        val asked = shadowOf(a).nextStartedActivityForResult
        assertNotNull("the role request opens", asked)
        shadowOf(a).receiveResult(asked.intent, android.app.Activity.RESULT_CANCELED, null)
        Screens.idle()
        assertTrue(texts(a).toString(), has(a, s(R.string.dialer_role_not_granted)))
    }

    @Test fun withoutTheRoleOnThisPhoneItSaysSo() {
        grantAllSetupPerms()
        again()
        tap(a, s(R.string.action_set))
        assertTrue(texts(a).toString(), has(a, s(R.string.dialer_role_unavailable)))
    }

    @Test fun theBatteryStepOpensAndroidsPage() {
        grantAllSetupPerms()
        val rm = shadowOf(app.getSystemService(RoleManager::class.java))
        rm.addAvailableRole(RoleManager.ROLE_DIALER)
        rm.addHeldRole(RoleManager.ROLE_DIALER)
        again()
        tap(a, s(R.string.action_set))
        assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, started()?.action)
    }

    @Test fun wirelessDebuggingPairsWithItsNotificationAndTcpExplainsFirst() {
        tap(a, s(R.string.action_pair))
        val n = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
        assertTrue("the pairing-code notification: $n", n.any { it.actions?.any { act -> act.remoteInputs?.isNotEmpty() == true } == true })
        assertEquals(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, started()?.action)
        Screens.clearStarted()

        tap(a, s(R.string.action_enable))
        val d = alert()!!
        assertTrue(dialogTexts(d).toString(), dialogTexts(d).contains(s(R.string.adb_tcp_howto)))
        d.getButton(AlertDialog.BUTTON_NEGATIVE).performClick(); Screens.idle()
        assertFalse(app.prefs.getBoolean(Adb.PREF_LEGACY, false))
    }

    // ------------------------------------------------------------------ This phone

    @Test fun thisPhoneShowsTheBatteryAndOpensTheKeypad() {
        assertTrue(texts(a).toString(), texts(a).any { it.startsWith(s(R.string.ui_battery)) })
        tap(a, s(R.string.main_phone))
        assertEquals(DialerActivity::class.java.name, started()?.component?.className)
    }

    // ------------------------------------------------------------------ Link

    @Test fun pairShowsTheCodeAndTheOldAppForm() {
        tap(a, s(R.string.pair_iphone))
        assertTrue("a QR code", Screens.all(Screens.root(a)).filterIsInstance<ImageView>().any { it.isShown && it.drawable != null })
        assertTrue(texts(a).toString(), has(a, s(R.string.pair_hint)))
        tap(a, s(R.string.pair_old_app))
        assertTrue(texts(a).toString(), has(a, s(R.string.pair_hint_old)) && has(a, s(R.string.pair_new_code)))
    }

    @Test fun aDevicePairingWhileTheCodeIsUpSaysAllSet() {
        tap(a, s(R.string.pair_iphone))
        app.keys.addCentral(ByteArray(65) { 4 }, "Test Phone")
        again()
        val d = alert()!!
        assertTrue(dialogTexts(d).toString(), dialogTexts(d).contains(s(R.string.ui_all_set)) && dialogTexts(d).any { it.contains("Test Phone") })
        assertFalse("the code is put away", Screens.all(Screens.root(a)).filterIsInstance<ImageView>().any { it.isShown && it.drawable != null })
    }

    @Test fun aPairedClientIsListedAndCanBeUnpaired() {
        app.keys.addCentral(ByteArray(65) { 4 }, "Test iPhone")
        again()
        assertTrue(texts(a).toString(), texts(a).any { it.contains("Test iPhone") })
        tap(a, s(R.string.unpair))
        val d = alert()!!
        assertTrue(dialogTexts(d).contains(s(R.string.unpair_confirm_named, "Test iPhone")))
        d.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); Screens.idle()
        assertFalse(app.keys.isPaired)
        assertFalse(texts(a).toString(), texts(a).any { it.contains("Test iPhone") })
    }

    // ------------------------------------------------------------------ Audio

    @Test fun theMicrophoneAndTheCallScreenAreSetHere() {
        assertTrue(texts(a).toString(), has(a, s(R.string.ui_mic_out_choice)))
        assertEquals(MicPath.Setting.AUTO, app.hub.audio.mic)
        tap(a, s(R.string.ui_mic_muted))
        Screens.settle { app.hub.audio.mic == MicPath.Setting.MUTE }
        assertEquals(MicPath.Setting.MUTE, app.hub.audio.mic)

        val box = Screens.all(Screens.root(a)).filterIsInstance<CheckBox>().single { it.text == s(R.string.call_screen_bridged) }
        assertTrue(box.isChecked)
        box.performClick(); Screens.idle()
        assertFalse(app.prefs.getBoolean(Hub.PREF_CALL_SCREEN, true))
    }

    @Test fun theLinkLogCopiesAndShares() {
        tap(a, s(R.string.link_log))
        var d = alert()!!
        assertTrue("a header names the app: ${dialogTexts(d)}", dialogTexts(d).any { it.startsWith("Tether ") })
        d.getButton(AlertDialog.BUTTON_NEUTRAL).performClick(); Screens.idle()
        assertTrue(app.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.startsWith("Tether "))
        tap(a, s(R.string.link_log))
        d = alert()!!
        d.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); Screens.idle()
        assertEquals(Intent.ACTION_CHOOSER, started()?.action)
    }

    // ------------------------------------------------------------------ Help

    @Test fun theProblemReportIsSharedAsAFileOrCopied() {
        fun report(): AlertDialog {
            tap(a, s(R.string.report_title))
            Screens.settle(15_000) { alert()?.let { dialogTexts(it).contains(s(R.string.action_close)) } == true }
            return alert() ?: throw AssertionError("no report dialog")
        }
        val rep = report()
        assertTrue(dialogTexts(rep).toString(), dialogTexts(rep).any { it.startsWith(s(R.string.report_ready, 0).substringBefore("(")) })
        rep.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); Screens.idle()
        val chooser = started()
        assertEquals(Intent.ACTION_CHOOSER, chooser?.action)
        @Suppress("DEPRECATION") val send = chooser!!.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        @Suppress("DEPRECATION") assertNotNull("as a file", send.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM))
        report().getButton(AlertDialog.BUTTON_NEUTRAL).performClick(); Screens.idle()
        assertTrue(app.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.isNotEmpty())
    }

    @Test fun updatesAreCheckedWhenAsked() {
        tap(a, s(R.string.update_check))
        Screens.settle(10_000) { has(a, s(R.string.update_err_network)) }
        assertTrue(texts(a).toString(), has(a, s(R.string.update_err_network)))
    }

    @Test fun theLanguageIsChosenFromTheList() {
        tap(a, s(R.string.ui_language) + ": " + s(R.string.ui_same_as_phone))
        val d = alert()!!
        val items = (0 until d.listView.adapter.count).map { d.listView.adapter.getItem(it).toString() }
        assertEquals(listOf(s(R.string.ui_same_as_phone)) + Language.TAGS.map(Language::nativeName), items)
        d.listView.performItemClick(null, 2, 0); Screens.idle()
        assertEquals("fa", Language.get(app))
    }

    @Test fun theProjectOnGitHubIsThisFork() {
        tap(a, s(R.string.ui_github))
        assertEquals("https://github.com/hffygg/tetherfork", started()?.dataString)
    }
}
