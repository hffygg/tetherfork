package app.tether.client.screen

/**
 * Which decoded picture the remote screen shows: when several are ready at once (the video came in a burst), only the
 * newest, so the screen jumps to the present instead of playing out the backlog.
 */
class NewestPicture {
    /** The picture held back (a decoder output index), or -1. */
    var held = -1; private set

    /** Picture [index] is ready: the older one held, to release unshown, or -1. */
    fun ready(index: Int): Int { val old = held; held = index; return old }

    /** No more pictures ready just now: the one to show, or -1. */
    fun show(): Int { val h = held; held = -1; return h }
}
