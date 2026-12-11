package app.tether.client.ui

import app.tether.client.R
import app.tether.client.model.Problem

/**
 * The Android phone's ringer errors (English, from RingerControl in android/app) as this client's own translated
 * texts. An error it does not know is shown as the phone sent it.
 */
object RingerErrors {
    fun resource(error: String): Int? = when {
        error == Problem.NO_ANSWER -> R.string.err_no_answer
        error == "Unknown ringer mode" -> R.string.ringer_error_unknown_mode
        error.startsWith("Android did not change the ringer") -> R.string.ringer_error_not_changed
        error.startsWith("Do Not Disturb access is needed") -> R.string.ringer_error_dnd
        else -> null
    }
}
