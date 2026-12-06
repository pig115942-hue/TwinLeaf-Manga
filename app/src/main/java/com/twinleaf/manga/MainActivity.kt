package com.twinleaf.manga

import android.app.Activity
import android.app.Presentation
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Bundle
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.util.zip.ZipFile

class MainActivity : Activity() {
    private val pages = mutableListOf<File>()
    private var pageIndex = 0
    private var titleText = "Your manga shelf"
    private var secondScreen: MangaPresentation? = null
    private lateinit var pageView: ImageView
    private lateinit var status: TextView
    private lateinit var pageCounter: TextView
    private lateinit var displayManager: DisplayManager
    private var dualDisplayAvailable = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        buildUi()
        connectSecondaryDisplay()
        displayManager.registerDisplayListener(displayListener, null)
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) { connectSecondaryDisplay(); renderPages() }
        override fun onDisplayRemoved(displayId: Int) { secondScreen?.dismiss(); secondScreen = null; dualDisplayAvailable = false; updateStatus() }
        override fun onDisplayChanged(displayId: Int) { connectSecondaryDisplay(); renderPages() }
    }

    private fun buildUi() {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(12))
            setBackgroundColor(Color.rgb(16,16,15))
        }
        val brand = TextView(this).apply {
            text = "TWINLEAF  /  MANGA"
            textSize = 13f; setTextColor(Color.rgb(216,185,120)); letterSpacing = .16f
        }
        outer.addView(brand, LinearLayout.LayoutParams(-1, dp(28)))
        val heading = TextView(this).apply {
            text = titleText; textSize = 21f; setTextColor(Color.WHITE)
            setPadding(0, dp(8), 0, dp(12))
        }
        outer.addView(heading, LinearLayout.LayoutParams(-1, -2))
        val stage = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        pageView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Current manga page"
        }
        stage.addView(pageView, FrameLayout.LayoutParams(-1, -1))
        outer.addView(stage, LinearLayout.LayoutParams(-1, 0, 1f))
        pageCounter = TextView(this).apply {
            text = "Import a CBZ manga archive to begin"
            textSize = 12f; setTextColor(Color.LTGRAY); gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(8))
        }
        outer.addView(pageCounter, LinearLayout.LayoutParams(-1, -2))
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        controls.addView(actionButton("Import CBZ") { chooseArchive() }, weighted())
        controls.addView(actionButton("Previous") { turn(-1) }, weighted())
        controls.addView(actionButton("Next") { turn(1) }, weighted())
        outer.addView(controls, LinearLayout.LayoutParams(-1, dp(52)))
        status = TextView(this).apply {
            textSize = 10f; setTextColor(Color.GRAY); gravity = Gravity.CENTER
            text = "Searching for the Thor's second display…"
        }
        outer.addView(status, LinearLayout.LayoutParams(-1, dp(24)))
        setContentView(outer)
    }

    private fun actionButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label; textSize = 11f; isAllCaps = false; setOnClickListener { action() }
    }
    private fun weighted() = LinearLayout.LayoutParams(0, -1, 1f).apply { setMargins(dp(3), 0, dp(3), 0) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun chooseArchive() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/zip", "application/x-cbz", "application/octet-stream"))
        }
        startActivityForResult(intent, 42)
    }

    @Deprecated("Use Activity Result API in a future iteration")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 42 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {}
        try {
            importCbz(uri)
        } catch (e: Exception) {
            Toast.makeText(this, "Couldn't open archive: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun importCbz(uri: Uri) {
        val input = contentResolver.openInputStream(uri) ?: error("File could not be opened")
        val archive = File(cacheDir, "import.cbz")
        input.use { src -> archive.outputStream().use { dst -> src.copyTo(dst) } }
        val bookDir = File(filesDir, "manga_${System.currentTimeMillis()}").apply { mkdirs() }
        val imageNames = mutableListOf<String>()
        ZipFile(archive).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                val name = entry.name
                if (!entry.isDirectory && name.matches(Regex("(?i).*\\.(jpg|jpeg|png|webp|gif)$")) &&
                    !name.split('/').any { it.startsWith(".") }) imageNames.add(name)
            }
            imageNames.sortWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.replace(Regex("\\d+")) { m -> m.value.padStart(10, '0') } })
            imageNames.forEachIndexed { index, name ->
                val ext = name.substringAfterLast('.', "jpg")
                val out = File(bookDir, "%05d.%s".format(index, ext))
                zip.getInputStream(zip.getEntry(name)).use { src -> out.outputStream().use { dst -> src.copyTo(dst) } }
            }
        }
        pages.clear()
        pages.addAll(bookDir.listFiles()?.filter { it.isFile }?.sortedBy { it.name } ?: emptyList())
        pageIndex = 0
        titleText = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "Imported manga"
        findTitleView()?.text = titleText
        renderPages()
        updateStatus()
    }

    private fun findTitleView(): TextView? {
        val root = (findViewById<ViewGroup>(android.R.id.content)).getChildAt(0) as? LinearLayout ?: return null
        return root.getChildAt(1) as? TextView
    }

    private fun connectSecondaryDisplay() {
        val displays = displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
        val candidate = displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
            ?: displayManager.displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY && (it.flags and Display.FLAG_PRESENTATION) != 0 }
        if (candidate != null) {
            try {
                secondScreen?.dismiss()
                secondScreen = MangaPresentation(this, candidate).also { it.show() }
                dualDisplayAvailable = true
            } catch (_: Exception) { dualDisplayAvailable = false }
        } else {
            dualDisplayAvailable = false
        }
        updateStatus()
    }

    private fun renderPages() {
        if (pages.isEmpty()) {
            pageView.setImageDrawable(null)
            pageCounter.text = "Import a CBZ manga archive to begin"
            secondScreen?.showPage(null, null, 0, 0)
            return
        }
        val topIndex = pageIndex.coerceIn(0, pages.lastIndex)
        val bottomIndex = (pageIndex + 1).takeIf { it <= pages.lastIndex }
        pageView.setImageBitmap(BitmapFactory.decodeFile(pages[topIndex].absolutePath))
        secondScreen?.showPage(bottomIndex?.let { pages[it] }, pages.getOrNull(topIndex), bottomIndex ?: -1, pages.size)
        pageCounter.text = "Pages ${topIndex + 1}${bottomIndex?.let { "–${it + 1}" } ?: ""} / ${pages.size}"
    }

    private fun turn(direction: Int) {
        if (pages.isEmpty()) return
        val step = if (dualDisplayAvailable) 2 else 1
        pageIndex = (pageIndex + direction * step).coerceIn(0, pages.lastIndex)
        renderPages()
    }

    private fun updateStatus() {
        status.text = if (dualDisplayAvailable) "Dual display connected · two pages per turn · D-pad / L1-R1 supported"
            else "Second display not detected · single-screen mode"
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_BUTTON_R1 -> { turn(1); return true }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_BUTTON_L1 -> { turn(-1); return true }
            KeyEvent.KEYCODE_BUTTON_A -> { chooseArchive(); return true }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        displayManager.unregisterDisplayListener(displayListener)
        secondScreen?.dismiss()
        super.onDestroy()
    }

    private inner class MangaPresentation(context: Context, display: Display) : Presentation(context, display) {
        private lateinit var image: ImageView
        private lateinit var label: TextView
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            val layout = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.BLACK)
            }
            label = TextView(context).apply {
                text = "TWINLEAF · SECOND PAGE"; textSize = 10f; gravity = Gravity.CENTER
                setTextColor(Color.rgb(216,185,120)); setPadding(0, dp(6), 0, dp(6))
            }
            image = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
            layout.addView(label, LinearLayout.LayoutParams(-1, dp(25)))
            layout.addView(image, LinearLayout.LayoutParams(-1, 0, 1f))
            setContentView(layout)
        }
        fun showPage(file: File?, first: File?, index: Int, total: Int) {
            if (!::image.isInitialized) return
            image.setImageBitmap(file?.let { BitmapFactory.decodeFile(it.absolutePath) })
            label.text = if (index >= 0) "PAGE ${index + 1} / $total" else "END OF VOLUME"
        }
    }
}
