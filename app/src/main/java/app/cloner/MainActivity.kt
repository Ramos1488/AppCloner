package app.cloner

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.widget.*
import java.io.File
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var name: EditText
    private lateinit var pick: Button
    private lateinit var save: Button
    private val input by lazy { File(cacheDir, "input.apk") }
    private val output by lazy { File(cacheDir, "clone.apk") }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val pad = (24 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 2, pad, pad)
            setBackgroundColor(Color.parseColor("#171B26"))
            fitsSystemWindows = true
        }
        fun text(value: String, size: Float) = TextView(this).apply {
            text = value; textSize = size; setTextColor(Color.parseColor("#EDF0F7")); setPadding(0, 0, 0, pad)
        }
        fun button(value: String, action: () -> Unit) = Button(this).apply {
            text = value; isAllCaps = false; setTextColor(Color.parseColor("#10131C"))
            background = GradientDrawable().apply { setColor(Color.parseColor("#8FA8FF")); cornerRadius = pad / 2f }
            setOnClickListener { action() }
        }
        name = EditText(this).apply { hint = "Clone name (optional)"; setSingleLine(); setTextColor(Color.WHITE); setHintTextColor(Color.GRAY) }
        pick = button("Choose APK and clone") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 1)
        }
        save = button("Save and install") {
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(APK).putExtra(Intent.EXTRA_TITLE, "clone.apk"), 2)
        }.apply { visibility = android.view.View.GONE }
        status = text("Pick a single .apk file.", 14f)
        listOf(text("App Cloner", 28f), name, pick, status, save).forEach(root::addView)
        setContentView(ScrollView(this).apply { addView(root); isFillViewport = true; setBackgroundColor(Color.parseColor("#171B26")) })
    }

    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        val uri = data?.data ?: return
        if (result != RESULT_OK) return
        if (request == 1) run("Cloning… keep the app open.") {
            contentResolver.openInputStream(uri)!!.use { from -> input.outputStream().use { from.copyTo(it) } }
            val pkg = Cloner.clone(input, output, name.text.toString().trim())
            "Done: $pkg" to { save.visibility = android.view.View.VISIBLE }
        } else run("Saving…") {
            contentResolver.openOutputStream(uri)!!.use { to -> output.inputStream().use { it.copyTo(to) } }
            "Saved." to { install(uri) }
        }
    }

    private fun run(message: String, work: () -> Pair<String, () -> Unit>) {
        status.text = message
        pick.isEnabled = false; save.isEnabled = false
        thread {
            val result = try { work() } catch (e: Throwable) { "Failed: $e" to {} }
            runOnUiThread {
                status.text = result.first
                pick.isEnabled = true; save.isEnabled = true
                result.second()
            }
        }
    }

    private fun install(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, APK).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (e: Exception) {
            status.text = "Open the saved file in your file manager to install."
        }
    }

    private companion object { const val APK = "application/vnd.android.package-archive" }
}
