package app.tether.client.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import app.tether.client.R
import app.tether.client.model.ChatCategory

/**
 * The Messages chips, arranged: All stays first; the rest move up and down. A category (built in) can be hidden or
 * shown again, never deleted; a folder of one's own can be edited or deleted. New folder at the end.
 */
class ChipsActivity : Activity() {
    private lateinit var box: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(col(R.color.background)) }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), dp(10), dp(16), dp(4)) }
        header.addView(iconButton(R.drawable.ic_arrow_back, getString(R.string.back)) { finish() })
        header.addView(label(getString(R.string.chips_arrange), size = 19f, bold = true).apply { setPadding(dp(8), 0, dp(8), 0) }.weight())
        root.addView(header)
        box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(4), dp(16), dp(24)) }
        root.addView(ScrollView(this).apply { addView(box) }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        fitSystemBars(root)
    }

    override fun onResume() { super.onResume(); render() }

    private fun categoryName(c: ChatCategory) = getString(when (c) {
        ChatCategory.PERSONAL -> R.string.chats_personal; ChatCategory.CODES -> R.string.chats_codes
        ChatCategory.BANKING -> R.string.chats_banking; ChatCategory.OTHER -> R.string.chats_other
    })

    private fun render() {
        val sort = app.chatSort
        box.removeAllViews()
        box.addView(label(getString(R.string.chips_help), R.color.muted, 13f).apply { setPadding(dp(4), 0, dp(4), dp(10)) })
        val card = card()
        card.addView(row(getString(R.string.chats_all), getString(R.string.chips_all_note), false, 0, 0))
        val keys = sort.chips()
        for ((i, key) in keys.withIndex()) {
            card.addView(View(this).apply { setBackgroundColor(android.content.res.ColorStateList.valueOf(col(R.color.muted)).withAlpha(0x40).defaultColor) },
                LinearLayout.LayoutParams(-1, dp(1)))
            if (key.startsWith("c:")) {
                val c = ChatCategory.valueOf(key.substring(2))
                val hidden = c in sort.hidden
                card.addView(row(categoryName(c), getString(if (hidden) R.string.chips_hidden else R.string.chips_builtin), hidden, i, keys.size,
                    iconButton(if (hidden) R.drawable.ic_visibility_off else R.drawable.ic_visibility,
                        getString(if (hidden) R.string.chip_show else R.string.chip_hide), if (hidden) R.color.muted else R.color.accent) {
                        sort.setHidden(c, !hidden); render() }))
            } else {
                val f = sort.folders.firstOrNull { "f:${it.id}" == key } ?: continue
                card.addView(row(f.name, getString(R.string.chips_folder), false, i, keys.size,
                    iconButton(R.drawable.ic_edit, getString(R.string.folder_edit), R.color.text) {
                        startActivity(Intent(this, FolderActivity::class.java).putExtra(FolderActivity.EXTRA_ID, f.id)) },
                    iconButton(R.drawable.ic_delete, getString(R.string.folder_delete), R.color.bad) {
                        AlertDialog.Builder(this).setMessage(getString(R.string.folder_delete_confirm, f.name))
                            .setPositiveButton(R.string.delete) { _, _ -> sort.remove(f.id); render() }
                            .setNegativeButton(android.R.string.cancel, null).show()
                    }))
            }
        }
        box.addView(card)
        box.addView(button(getString(R.string.folder_new), Look.TONAL, iconId = R.drawable.ic_folder) {
            startActivity(Intent(this, FolderActivity::class.java)) })
    }

    /** One chip: its name and kind, up / down (none for All), then its own buttons. */
    private fun row(name: String, kind: String, dim: Boolean, index: Int, count: Int, vararg extra: View): View {
        val sort = app.chatSort
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(64)
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(label(name, if (dim) R.color.muted else R.color.text, 16f, bold = true).apply { setSingleLine()
                    ellipsize = android.text.TextUtils.TruncateAt.END; textDirection = View.TEXT_DIRECTION_FIRST_STRONG
                    textAlignment = View.TEXT_ALIGNMENT_VIEW_START })
                addView(label(kind, R.color.muted, 12f))
            }, LinearLayout.LayoutParams(0, -2, 1f))
            for (v in extra) addView(v)
            if (count > 0) {
                fun move(by: Int) {
                    val k = sort.chips().toMutableList()
                    val to = index + by
                    if (to !in k.indices) return
                    k.add(to, k.removeAt(index)); sort.arrange(k); render()
                }
                addView(iconButton(R.drawable.ic_arrow_up, getString(R.string.chip_up), if (index > 0) R.color.text else R.color.muted) { move(-1) }
                    .apply { isEnabled = index > 0; alpha = if (index > 0) 1f else 0.3f })
                addView(iconButton(R.drawable.ic_arrow_down, getString(R.string.chip_down), if (index < count - 1) R.color.text else R.color.muted) { move(1) }
                    .apply { isEnabled = index < count - 1; alpha = if (index < count - 1) 1f else 0.3f })
            }
            contentDescription = "$name, $kind"
        }
    }
}
