package com.twinleaf.manga

import android.app.Activity
import android.app.Presentation
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Bundle
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.util.zip.ZipFile
import kotlin.math.abs

class MainActivity : Activity() {
    private val pages = mutableListOf<File>()
    private var pageIndex = 0
    private var titleText = "Your manga shelf"
    private var secondScreen: MangaPresentation? = null
    private lateinit var pageView: ImageView
    private lateinit var status: TextView
    private lateinit var pageCounter: TextView
    private lateinit var progress: SeekBar
    private lateinit var bookmarkButton: Button
    private lateinit var displayManager: DisplayManager
    private var dualDisplayAvailable = false
    private val prefs by lazy { getSharedPreferences("twinleaf_reader", Context.MODE_PRIVATE) }
    private val red = Color.rgb(235, 42, 58)
    private val panel = Color.rgb(20, 20, 25)
    private val muted = Color.rgb(155, 155, 166)
    private var updatingProgress = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(9, 9, 12)
        window.navigationBarColor = Color.rgb(9, 9, 12)
        displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        buildUi()
        connectSecondaryDisplay()
        displayManager.registerDisplayListener(displayListener, null)
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) { connectSecondaryDisplay(); renderPages() }
        override fun onDisplayRemoved(displayId: Int) {
            secondScreen?.dismiss(); secondScreen = null; dualDisplayAvailable = false
            updateStatus(); renderPages()
        }
        override fun onDisplayChanged(displayId: Int) { connectSecondaryDisplay(); renderPages() }
    }

    private fun buildUi() {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(10))
            setBackgroundColor(Color.rgb(9, 9, 12))
        }

        val brandRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val mark = TextView(this).apply {
            text = "T"; textSize = 20f; gravity = Gravity.CENTER
            setTextColor(Color.WHITE); setBackground(roundRect(red, 12))
        }
        brandRow.addView(mark, LinearLayout.LayoutParams(dp(38), dp(38)))
        val brandText = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, 0, 0)
        }
        brandText.addView(TextView(this).apply {
            text = "TWINLEAF"; textSize = 15f; letterSpacing = .16f
            setTextColor(Color.WHITE); setTypeface(null, android.graphics.Typeface.BOLD)
        })
        brandText.addView(TextView(this).apply {
            text = "DUAL-SCREEN MANGA"; textSize = 9f; letterSpacing = .18f
            setTextColor(red)
        })
        brandRow.addView(brandText, LinearLayout.LayoutParams(0, -2, 1f))
        brandRow.addView(TextView(this).apply {
            text = "RTL  •  THOR EDITION"; textSize = 9f; letterSpacing = .08f
            setTextColor(muted); gravity = Gravity.CENTER
            setPadding(dp(9), dp(7), dp(9), dp(7)); background = roundRect(panel, 18)
        })
        outer.addView(brandRow, LinearLayout.LayoutParams(-1, dp(44)))

        val heading = TextView(this).apply {
            text = titleText; textSize = 20f; setTextColor(Color.WHITE)
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, dp(12), 0, dp(3))
        }
        outer.addView(heading, LinearLayout.LayoutParams(-1, -2))
        val subtitle = TextView(this).apply {
            text = "Tap a page edge or swipe to turn  ·  Manga reads right to left"
            textSize = 10f; setTextColor(muted); setPadding(0, 0, 0, dp(10))
        }
        outer.addView(subtitle, LinearLayout.LayoutParams(-1, -2))

        val stage = FrameLayout(this).apply {
            background = roundRect(Color.BLACK, 14)
            clipToOutline = true
        }
        pageView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Current manga page. Tap right to advance, left to go back."
            setBackgroundColor(Color.BLACK)
        }
        attachTouchNavigation(pageView)
        stage.addView(pageView, FrameLayout.LayoutParams(-1, -1))
        val pageHint = TextView(this).apply {
            text = "TAP LEFT  ←                         →  TAP RIGHT"
            textSize = 9f; letterSpacing = .08f; gravity = Gravity.CENTER
            setTextColor(Color.rgb(185, 185, 195))
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.TRANSPARENT, 0x99000000.toInt())
            )
        }
        val hintParams = FrameLayout.LayoutParams(-1, dp(34), Gravity.BOTTOM)
        stage.addView(pageHint, hintParams)
        outer.addView(stage, LinearLayout.LayoutParams(-1, 0, 1f))

        pageCounter = TextView(this).apply {
            text = "Import a CBZ to start reading"
            textSize = 11f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(2))
        }
        outer.addView(pageCounter, LinearLayout.LayoutParams(-1, -2))

        progress = SeekBar(this).apply {
            max = 1; progressTintList = ColorStateList.valueOf(red)
            thumbTintList = ColorStateList.valueOf(red)
            progressBackgroundTintList = ColorStateList.valueOf(Color.rgb(65, 35, 40))
            setPadding(dp(2), 0, dp(2), 0)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, value: Int, fromUser: Boolean) {
                    if (fromUser && pages.isNotEmpty()) {
                        val step = if (dualDisplayAvailable) 2 else 1
                        pageCounter.text = "Jump to page ${value + 1}  ·  release to open"
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    if (!updatingProgress && pages.isNotEmpty()) {
                        val step = if (dualDisplayAvailable) 2 else 1
                        pageIndex = ((seekBar?.progress ?: 0) / step) * step
                        pageIndex = pageIndex.coerceIn(0, pages.lastIndex)
                        persistPosition(); renderPages()
                    }
                }
            })
        }
        outer.addView(progress, LinearLayout.LayoutParams(-1, dp(34)))

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
        }
        controls.addView(actionButton("IMPORT", true) { chooseArchive() }, weighted())
        bookmarkButton = actionButton("☆ SAVE", false) { toggleBookmark() }
        controls.addView(bookmarkButton, weighted())
        controls.addView(actionButton("‹ BACK", false) { turn(-1) }, weighted())
        controls.addView(actionButton("NEXT ›", true) { turn(1) }, weighted())
        outer.addView(controls, LinearLayout.LayoutParams(-1, dp(48)))

        status = TextView(this).apply {
            textSize = 9f; setTextColor(muted); gravity = Gravity.CENTER
            text = "Looking for second screen…"
            setPadding(0, dp(7), 0, 0)
        }
        outer.addView(status, LinearLayout.LayoutParams(-1, dp(22)))
        setContentView(outer)
        updateBookmarkButton()
    }

    private fun roundRect(color: Int, radiusDp: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radiusDp).toFloat()
    }

    private fun actionButton(label: String, primary: Boolean, action: () -> Unit) = Button(this).apply {
        text = label; textSize = 9f; isAllCaps = false
        setTextColor(if (primary) Color.WHITE else Color.rgb(235, 90, 103))
        background = GradientDrawable().apply {
            cornerRadius = dp(9).toFloat()
            setColor(if (primary) red else panel)
            if (!primary) setStroke(dp(1), Color.rgb(85, 38, 45))
        }
        setPadding(dp(2), 0, dp(2), 0)
        minHeight = 0; minimumHeight = 0
        setOnClickListener { action() }
    }

    private fun weighted() = LinearLayout.LayoutParams(0, -1, 1f).apply {
        setMargins(dp(3), 0, dp(3), 0)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    // Manga navigation: tap the right half to advance; swipe right-to-left to advance.
    // The same handler is attached to both Thor touch panels.
    private fun attachTouchNavigation(target: View) {
        var downX = 0f
        var downY = 0f
        target.setOnTouchListener { view, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x; downY = event.y; true
                }
                MotionEvent.ACTION_UP -> {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    if (abs(dx) > dp(55) && abs(dx) > abs(dy)) {
                        turn(if (dx < 0) 1 else -1)
                    } else if (abs(dx) < dp(24) && abs(dy) < dp(24)) {
                        turn(if (event.x >= view.width / 2f) 1 else -1)
                    }
                    view.performClick()
                    true
                }
                MotionEvent.ACTION_CANCEL -> true
                else -> true
            }
        }
    }

    private fun chooseArchive() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf(
                "application/zip", "application/x-cbz", "application/octet-stream"
            ))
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
                if (!entry.isDirectory &&
                    name.matches(Regex("(?i).*\\.(jpg|jpeg|png|webp|gif)$")) &&
                    !name.split('/').any { it.startsWith(".") }) imageNames.add(name)
            }
            imageNames.sortWith(compareBy(String.CASE_INSENSITIVE_ORDER) {
                it.replace(Regex("\\d+")) { match -> match.value.padStart(10, '0') }
            })
            imageNames.forEachIndexed { index, name ->
                val ext = name.substringAfterLast('.', "jpg")
                val out = File(bookDir, "%05d.%s".format(index, ext))
                zip.getInputStream(zip.getEntry(name)).use { src ->
                    out.outputStream().use { dst -> src.copyTo(dst) }
                }
            }
        }
        require(imageNames.isNotEmpty()) { "No supported image pages found in this CBZ." }
        pages.clear()
        pages.addAll(bookDir.listFiles()?.filter { it.isFile }?.sortedBy { it.name } ?: emptyList())
        titleText = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "Imported manga"
        val heading = (findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as? LinearLayout)
            ?.getChildAt(1) as? TextView
        heading?.text = titleText
        pageIndex = prefs.getInt(positionKey(), 0).coerceIn(0, pages.lastIndex)
        if (dualDisplayAvailable) pageIndex = (pageIndex / 2) * 2
        renderPages()
        updateStatus()
        Toast.makeText(this, "Added ${pages.size} pages · resume position restored", Toast.LENGTH_SHORT).show()
    }

    private fun positionKey() = "position_${titleText.lowercase().hashCode()}"

    private fun persistPosition() {
        prefs.edit().putInt(positionKey(), pageIndex).apply()
    }

    private fun bookmarkKey() = "bookmark_${titleText.lowercase().hashCode()}_${pageIndex}"

    private fun isBookmarked() = prefs.getBoolean(bookmarkKey(), false)

    private fun toggleBookmark() {
        if (pages.isEmpty()) return
        prefs.edit().putBoolean(bookmarkKey(), !isBookmarked()).apply()
        updateBookmarkButton()
        Toast.makeText(this, if (isBookmarked()) "Bookmark saved" else "Bookmark removed", Toast.LENGTH_SHORT).show()
    }

    private fun updateBookmarkButton() {
        if (!::bookmarkButton.isInitialized) return
        bookmarkButton.text = if (isBookmarked()) "★ SAVED" else "☆ SAVE"
    }

    private fun connectSecondaryDisplay() {
        val displays = displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
        val candidate = displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
            ?: displayManager.displays.firstOrNull {
                it.displayId != Display.DEFAULT_DISPLAY &&
                    (it.flags and Display.FLAG_PRESENTATION) != 0
            }
        if (candidate != null) {
            try {
                secondScreen?.dismiss()
                secondScreen = MangaPresentation(this, candidate).also { it.show() }
                dualDisplayAvailable = true
            } catch (_: Exception) { dualDisplayAvailable = false }
        } else {
            secondScreen?.dismiss()
            secondScreen = null
            dualDisplayAvailable = false
        }
        updateStatus()
    }

    private fun renderPages() {
        if (pages.isEmpty()) {
            pageView.setImageDrawable(null)
            pageCounter.text = "Import a CBZ to start reading"
            progress.max = 1; progress.progress = 0
            secondScreen?.showPage(null, -1, 0)
            updateBookmarkButton()
            return
        }
        val topIndex = pageIndex.coerceIn(0, pages.lastIndex)
        val nextIndex = (pageIndex + 1).takeIf { it <= pages.lastIndex }
        pageView.setImageBitmap(BitmapFactory.decodeFile(pages[topIndex].absolutePath))
        secondScreen?.showPage(nextIndex?.let { pages[it] }, nextIndex ?: -1, pages.size)
        pageCounter.text = "PAGES ${topIndex + 1}${nextIndex?.let { "–${it + 1}" } ?: ""}  /  ${pages.size}"
        updatingProgress = true
        progress.max = (pages.lastIndex).coerceAtLeast(1)
        progress.progress = topIndex
        updatingProgress = false
        persistPosition()
        updateBookmarkButton()
    }

    private fun turn(direction: Int) {
        if (pages.isEmpty()) {
            if (direction > 0) chooseArchive()
            return
        }
        val step = if (dualDisplayAvailable) 2 else 1
        val next = (pageIndex + direction * step).coerceIn(0, pages.lastIndex)
        if (next == pageIndex) return
        pageIndex = next
        renderPages()
    }

    private fun updateStatus() {
        if (!::status.isInitialized) return
        status.text = if (dualDisplayAvailable)
            "●  TWO SCREENS CONNECTED  ·  TOUCH BOTH PANELS TO TURN PAGES"
        else
            "●  SINGLE-SCREEN MODE  ·  TOUCH EDGES OR USE THE BUTTONS"
        status.setTextColor(if (dualDisplayAvailable) Color.rgb(112, 205, 145) else muted)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_PAGE_DOWN,
            KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_VOLUME_DOWN -> {
                turn(1); return true
            }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_PAGE_UP,
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_VOLUME_UP -> {
                turn(-1); return true
            }
            KeyEvent.KEYCODE_BUTTON_A -> { chooseArchive(); return true }
            KeyEvent.KEYCODE_BUTTON_B -> { toggleBookmark(); return true }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        displayManager.unregisterDisplayListener(displayListener)
        secondScreen?.dismiss()
        super.onDestroy()
    }

    private inner class MangaPresentation(context: Context, display: Display) :
        Presentation(context, display) {
        private lateinit var image: ImageView
        private lateinit var label: TextView

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            window?.statusBarColor = Color.BLACK
            val layout = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.BLACK)
            }
            label = TextView(context).apply {
                text = "TWINLEAF  /  SECOND PAGE"; textSize = 10f
                gravity = Gravity.CENTER; letterSpacing = .12f
                setTextColor(Color.rgb(235, 75, 88))
                setPadding(0, dp(8), 0, dp(8))
            }
            image = ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setBackgroundColor(Color.BLACK)
                contentDescription = "Second manga page. Tap right to advance, left to go back."
            }
            attachTouchNavigation(image)
            layout.addView(label, LinearLayout.LayoutParams(-1, dp(30)))
            layout.addView(image, LinearLayout.LayoutParams(-1, 0, 1f))
            setContentView(layout)
        }

        fun showPage(file: File?, index: Int, total: Int) {
            if (!::image.isInitialized) return
            image.setImageBitmap(file?.let { BitmapFactory.decodeFile(it.absolutePath) })
            label.text = if (index >= 0) "TWINLEAF  /  PAGE ${index + 1} OF $total"
                else "TWINLEAF  /  END OF VOLUME"
        }
    }
}
