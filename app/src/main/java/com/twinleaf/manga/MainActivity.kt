package com.twinleaf.manga

import android.app.Activity
import android.app.AlertDialog
import android.app.Presentation
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Bundle
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.*
import java.io.File
import java.util.zip.ZipFile
import kotlin.math.abs

class MainActivity : Activity() {
    private data class Book(val dir: File, val title: String, val pages: List<File>) {
        val key get() = dir.name
    }
    private val books = mutableListOf<Book>()
    private val pages = mutableListOf<File>()
    private var pageIndex = 0
    private var titleText = ""
    private var bookKey = ""
    private var dual = false
    private var fitMode = 0
    private var favouritesOnly = false
    private var updating = false
    private var second: MangaPresentation? = null
    private lateinit var displays: DisplayManager
    private lateinit var shelf: LinearLayout
    private lateinit var bookList: LinearLayout
    private lateinit var search: EditText
    private lateinit var reader: LinearLayout
    private lateinit var page: ImageView
    private lateinit var counter: TextView
    private lateinit var seek: SeekBar
    private lateinit var savedButton: Button
    private lateinit var status: TextView
    private val prefs by lazy { getSharedPreferences("twinleaf_reader", Context.MODE_PRIVATE) }
    private val red = Color.rgb(239, 48, 65)
    private val bg = Color.rgb(9, 9, 12)
    private val panel = Color.rgb(22, 22, 28)
    private val muted = Color.rgb(153, 153, 166)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.statusBarColor = bg; window.navigationBarColor = bg
        displays = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        fitMode = prefs.getInt("fit_mode", 0)
        buildShelf(); buildReader(); refreshBooks(); showShelf()
        connectDisplay()
        displays.registerDisplayListener(object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(id: Int) { connectDisplay(); render() }
            override fun onDisplayRemoved(id: Int) { second?.dismiss(); second = null; dual = false; statusUpdate(); render() }
            override fun onDisplayChanged(id: Int) { connectDisplay(); render() }
        }, null)
    }

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun rounded(c: Int, r: Int = 13) = GradientDrawable().apply { setColor(c); cornerRadius = dp(r).toFloat() }
    private fun text(s: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false) =
        TextView(this).apply { text = s; textSize = size; setTextColor(color); if (bold) setTypeface(null, Typeface.BOLD) }
    private fun btn(s: String, primary: Boolean = false, action: () -> Unit) = Button(this).apply {
        text = s; textSize = 10f; isAllCaps = false
        setTextColor(if (primary) Color.WHITE else Color.rgb(245, 112, 124))
        background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(if (primary) red else panel); if (!primary) setStroke(dp(1), Color.rgb(83, 38, 46)) }
        minHeight = dp(42); minimumHeight = dp(42); setOnClickListener { action() }
    }

    private fun buildShelf() {
        shelf = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(16), dp(18), dp(12)); setBackgroundColor(bg) }
        val brand = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        brand.addView(text("T", 23f, Color.WHITE, true).apply { gravity = Gravity.CENTER; background = rounded(red, 12) }, LinearLayout.LayoutParams(dp(44), dp(44)))
        val brandName = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0) }
        brandName.addView(text("TWINLEAF", 17f, Color.WHITE, true))
        brandName.addView(text("PREMIUM MANGA LIBRARY", 9f, red, true))
        brand.addView(brandName, LinearLayout.LayoutParams(0, -2, 1f))
        brand.addView(text("THOR EDITION", 9f, muted).apply { background = rounded(panel, 18); setPadding(dp(10), dp(8), dp(10), dp(8)) })
        shelf.addView(brand, LinearLayout.LayoutParams(-1, dp(50)))
        shelf.addView(text("Your collection", 27f, Color.WHITE, true).apply { setPadding(0, dp(23), 0, dp(3)) })
        shelf.addView(text("Pick up where you left off.", 12f, muted).apply { setPadding(0, 0, 0, dp(15)) })
        shelf.addView(btn("+  IMPORT CBZ", true) { chooseArchive() }, LinearLayout.LayoutParams(-1, dp(48)))
        search = EditText(this).apply {
            hint = "Search your manga…"; textSize = 13f; setTextColor(Color.WHITE); setHintTextColor(muted)
            setSingleLine(true); background = rounded(panel); setPadding(dp(14), 0, dp(14), 0)
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, before: Int, count: Int) { renderShelf() }
                override fun afterTextChanged(e: android.text.Editable?) {}
            })
        }
        shelf.addView(search, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(13) })
        val filters = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(8), 0, dp(8)) }
        filters.addView(btn("ALL BOOKS") { favouritesOnly = false; renderShelf() }, LinearLayout.LayoutParams(0, dp(40), 1f))
        filters.addView(btn("★ FAVOURITES") { favouritesOnly = true; renderShelf() }, LinearLayout.LayoutParams(0, dp(40), 1f).apply { leftMargin = dp(8) })
        shelf.addView(filters)
        val scroll = ScrollView(this)
        bookList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(bookList)
        shelf.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    private fun buildReader() {
        reader = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(10), dp(14), dp(8)); setBackgroundColor(bg) }
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        bar.addView(btn("‹ LIBRARY") { showShelf() }, LinearLayout.LayoutParams(dp(100), dp(42)))
        bar.addView(text("TWINLEAF  /  READER", 10f, red, true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, -1, 1f))
        bar.addView(btn("⚙") { settings() }, LinearLayout.LayoutParams(dp(54), dp(42)))
        reader.addView(bar)
        reader.addView(text("Open a manga from your library", 19f, Color.WHITE, true).apply { tag = "title"; setPadding(dp(2), dp(12), 0, dp(4)) })
        reader.addView(text("RIGHT-TO-LEFT  •  TOUCH OR CONTROLLER", 9f, muted).apply { setPadding(dp(2), 0, 0, dp(8)) })
        val stage = FrameLayout(this).apply { background = rounded(Color.BLACK); clipToOutline = true }
        page = ImageView(this).apply { scaleType = scale(); setBackgroundColor(Color.BLACK); contentDescription = "Manga page. Tap right to advance, left to go back." }
        touch(page); stage.addView(page, FrameLayout.LayoutParams(-1, -1))
        stage.addView(text("TAP LEFT  ←                         →  TAP RIGHT", 9f, Color.LTGRAY).apply {
            gravity = Gravity.CENTER; setPadding(dp(8), dp(9), dp(8), dp(9))
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.TRANSPARENT, 0xAA000000.toInt()))
        }, FrameLayout.LayoutParams(-1, dp(36), Gravity.BOTTOM))
        reader.addView(stage, LinearLayout.LayoutParams(-1, 0, 1f))
        counter = text("Choose a book to start reading", 11f).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0) }
        reader.addView(counter)
        seek = SeekBar(this).apply {
            max = 1; progressTintList = ColorStateList.valueOf(red); thumbTintList = ColorStateList.valueOf(red)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b: SeekBar?, v: Int, fromUser: Boolean) { if (fromUser) counter.text = "Jump to page ${v + 1}" }
                override fun onStartTrackingTouch(b: SeekBar?) {}
                override fun onStopTrackingTouch(b: SeekBar?) { if (!updating && pages.isNotEmpty()) { val step = if (dual) 2 else 1; pageIndex = (((b?.progress ?: 0) / step) * step).coerceIn(0, pages.lastIndex); render() } }
            })
        }
        reader.addView(seek, LinearLayout.LayoutParams(-1, dp(34)))
        val controls = LinearLayout(this).apply { gravity = Gravity.CENTER }
        savedButton = btn("☆ BOOKMARK") { bookmark() }
        controls.addView(savedButton, LinearLayout.LayoutParams(0, dp(46), 1f))
        controls.addView(btn("‹ PREV") { turn(-1) }, LinearLayout.LayoutParams(0, dp(46), 1f).apply { leftMargin = dp(6) })
        controls.addView(btn("NEXT ›", true) { turn(1) }, LinearLayout.LayoutParams(0, dp(46), 1f).apply { leftMargin = dp(6) })
        reader.addView(controls)
        status = text("Looking for second screen…", 9f, muted).apply { gravity = Gravity.CENTER; setPadding(0, dp(7), 0, 0) }
        reader.addView(status)
    }

    private fun showShelf() { refreshBooks(); setContentView(shelf); renderShelf() }
    private fun showReader() { setContentView(reader); render() }

    private fun refreshBooks() {
        books.clear()
        filesDir.listFiles()?.filter { it.isDirectory && it.name.startsWith("manga_") }?.forEach { dir ->
            val ps = dir.listFiles()?.filter { it.isFile && it.extension.lowercase() in listOf("jpg","jpeg","png","webp","gif") }?.sortedBy { it.name } ?: emptyList()
            if (ps.isNotEmpty()) books.add(Book(dir, prefs.getString("title_${dir.name}", dir.name) ?: dir.name, ps))
        }
        books.sortByDescending { prefs.getLong("opened_${it.key}", it.dir.lastModified()) }
    }

    private fun renderShelf() {
        if (!::bookList.isInitialized) return
        bookList.removeAllViews()
        val q = search.text.toString().trim().lowercase()
        val shown = books.filter { it.title.lowercase().contains(q) && (!favouritesOnly || prefs.getBoolean("fav_${it.key}", false)) }
        if (shown.isEmpty()) bookList.addView(text(if (books.isEmpty()) "Your shelf is waiting. Import a CBZ to add your first volume." else "No manga matches this view.", 13f, muted).apply {
            gravity = Gravity.CENTER; setPadding(dp(20), dp(42), dp(20), dp(42))
        })
        shown.forEach { b ->
            val card = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = rounded(panel); setPadding(dp(10), dp(10), dp(10), dp(10)) }
            val cover = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(Color.BLACK)
                setImageBitmap(BitmapFactory.decodeFile(b.pages.first().absolutePath, BitmapFactory.Options().apply { inSampleSize = 4 }))
            }
            card.addView(cover, LinearLayout.LayoutParams(dp(76), dp(104)))
            val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0) }
            info.addView(text(b.title, 14f, Color.WHITE, true))
            info.addView(text("${b.pages.size} PAGES  •  CBZ", 9f, red, true).apply { setPadding(0, dp(5), 0, dp(5)) })
            val at = prefs.getInt("position_${b.key}", 0).coerceIn(0, b.pages.lastIndex)
            val pct = (100 * (at + 1) / b.pages.size).coerceIn(0, 100)
            info.addView(text("$pct% COMPLETE  •  PAGE ${at + 1}", 9f, muted))
            info.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100; progress = pct; progressTintList = ColorStateList.valueOf(red)
            }, LinearLayout.LayoutParams(-1, dp(5)).apply { topMargin = dp(7) })
            val actions = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            actions.addView(btn("READ") { openBook(b) }, LinearLayout.LayoutParams(0, dp(38), 1f))
            actions.addView(btn(if (prefs.getBoolean("fav_${b.key}", false)) "★" else "☆") {
                prefs.edit().putBoolean("fav_${b.key}", !prefs.getBoolean("fav_${b.key}", false)).apply(); renderShelf()
            }, LinearLayout.LayoutParams(dp(48), dp(38)).apply { leftMargin = dp(5) })
            info.addView(actions, LinearLayout.LayoutParams(-1, dp(40)).apply { topMargin = dp(7) })
            card.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
            card.setOnClickListener { openBook(b) }
            bookList.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        }
    }

    private fun openBook(b: Book) {
        pages.clear(); pages.addAll(b.pages); titleText = b.title; bookKey = b.key
        pageIndex = prefs.getInt("position_${b.key}", 0).coerceIn(0, pages.lastIndex)
        if (dual) pageIndex = (pageIndex / 2) * 2
        prefs.edit().putLong("opened_${b.key}", System.currentTimeMillis()).apply()
        reader.findViewWithTag<TextView>("title")?.text = titleText
        showReader()
    }

    private fun chooseArchive() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/zip", "application/x-cbz", "application/octet-stream"))
        }, 42)
    }

    @Deprecated("Use Activity Result API in a future iteration")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 42 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
        try { importCbz(uri) } catch (e: Exception) { Toast.makeText(this, "Couldn't open archive: ${e.message}", Toast.LENGTH_LONG).show() }
    }

    private fun importCbz(uri: Uri) {
        val archive = File(cacheDir, "import.cbz")
        (contentResolver.openInputStream(uri) ?: error("File could not be opened")).use { src -> archive.outputStream().use { src.copyTo(it) } }
        val dir = File(filesDir, "manga_${System.currentTimeMillis()}").apply { mkdirs() }
        val names = mutableListOf<String>()
        ZipFile(archive).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val e = entries.nextElement()
                if (!e.isDirectory && e.name.matches(Regex("(?i).*\\.(jpg|jpeg|png|webp|gif)$")) && !e.name.split('/').any { it.startsWith(".") }) names.add(e.name)
            }
            names.sortWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.replace(Regex("\\d+")) { m -> m.value.padStart(10, '0') } })
            names.forEachIndexed { i, n -> zip.getInputStream(zip.getEntry(n)).use { input -> File(dir, "%05d.%s".format(i, n.substringAfterLast('.', "jpg"))).outputStream().use { input.copyTo(it) } } }
        }
        require(names.isNotEmpty()) { "No supported image pages found in this CBZ." }
        val title = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } ?: "Imported manga"
        prefs.edit().putString("title_${dir.name}", title).putInt("position_${dir.name}", 0).apply()
        refreshBooks(); openBook(books.first { it.key == dir.name })
        Toast.makeText(this, "Added to your library", Toast.LENGTH_SHORT).show()
    }

    private fun scale() = when (fitMode) { 1 -> ImageView.ScaleType.CENTER_CROP; 2 -> ImageView.ScaleType.FIT_XY; else -> ImageView.ScaleType.FIT_CENTER }
    private fun settings() {
        AlertDialog.Builder(this).setTitle("Reader settings").setItems(arrayOf("Fit page (recommended)", "Fill screen (crop edges)", "Stretch to screen", "Bookmarks")) { _, which ->
            if (which in 0..2) { fitMode = which; prefs.edit().putInt("fit_mode", which).apply(); page.scaleType = scale(); second?.fit() }
            else showBookmarks()
        }.show()
    }
    private fun showBookmarks() {
        val marks = pages.indices.filter { prefs.getBoolean("mark_${bookKey}_$it", false) }
        if (marks.isEmpty()) { Toast.makeText(this, "No bookmarks in this volume yet", Toast.LENGTH_SHORT).show(); return }
        AlertDialog.Builder(this).setTitle("Bookmarks").setItems(marks.map { "Page ${it + 1}" }.toTypedArray()) { _, which -> pageIndex = marks[which]; render() }.show()
    }
    private fun bookmark() {
        if (pages.isEmpty()) return
        val key = "mark_${bookKey}_$pageIndex"
        prefs.edit().putBoolean(key, !prefs.getBoolean(key, false)).apply(); updateBookmark()
        Toast.makeText(this, if (prefs.getBoolean(key, false)) "Bookmark saved" else "Bookmark removed", Toast.LENGTH_SHORT).show()
    }
    private fun updateBookmark() {
        if (::savedButton.isInitialized) savedButton.text = if (pages.isNotEmpty() && prefs.getBoolean("mark_${bookKey}_$pageIndex", false)) "★ SAVED" else "☆ BOOKMARK"
    }

    private fun touch(v: View) {
        var x = 0f; var y = 0f
        v.setOnTouchListener { view, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { x = e.x; y = e.y; true }
                MotionEvent.ACTION_UP -> {
                    val dx = e.x - x; val dy = e.y - y
                    if (abs(dx) > dp(55) && abs(dx) > abs(dy)) turn(if (dx < 0) 1 else -1)
                    else if (abs(dx) < dp(24) && abs(dy) < dp(24)) turn(if (e.x >= view.width / 2f) 1 else -1)
                    view.performClick(); true
                }
                MotionEvent.ACTION_CANCEL -> true
                else -> true
            }
        }
    }

    private fun connectDisplay() {
        val d = displays.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
            ?: displays.displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY && (it.flags and Display.FLAG_PRESENTATION) != 0 }
        if (d != null) try { second?.dismiss(); second = MangaPresentation(this, d).also { it.show() }; dual = true }
        catch (_: Exception) { dual = false }
        else { second?.dismiss(); second = null; dual = false }
        statusUpdate()
    }
    private fun statusUpdate() {
        if (!::status.isInitialized) return
        status.text = if (dual) "●  DUAL DISPLAY ACTIVE  •  TOUCH EITHER PANEL TO TURN" else "●  SINGLE DISPLAY  •  TOUCH EDGES OR USE CONTROLS"
        status.setTextColor(if (dual) Color.rgb(112, 205, 145) else muted)
    }
    private fun render() {
        if (!::page.isInitialized) return
        if (pages.isEmpty()) { page.setImageDrawable(null); counter.text = "Choose a book to start reading"; seek.max = 1; seek.progress = 0; second?.showPage(null, -1, 0); updateBookmark(); return }
        val a = pageIndex.coerceIn(0, pages.lastIndex); val b = (a + 1).takeIf { it <= pages.lastIndex }
        page.setImageBitmap(BitmapFactory.decodeFile(pages[a].absolutePath))
        second?.showPage(b?.let { pages[it] }, b ?: -1, pages.size)
        counter.text = "PAGES ${a + 1}${b?.let { "–${it + 1}" } ?: ""}  /  ${pages.size}"
        updating = true; seek.max = pages.lastIndex.coerceAtLeast(1); seek.progress = a; updating = false
        prefs.edit().putInt("position_${bookKey}", a).putLong("opened_${bookKey}", System.currentTimeMillis()).apply()
        updateBookmark()
    }
    private fun turn(dir: Int) {
        if (pages.isEmpty()) { if (dir > 0) showShelf(); return }
        val step = if (dual) 2 else 1; val next = (pageIndex + dir * step).coerceIn(0, pages.lastIndex)
        if (next != pageIndex) { pageIndex = next; render() }
    }
    override fun onKeyDown(code: Int, event: KeyEvent?): Boolean {
        when (code) {
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_VOLUME_DOWN -> { turn(1); return true }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_VOLUME_UP -> { turn(-1); return true }
            KeyEvent.KEYCODE_BUTTON_A -> { if (pages.isEmpty()) chooseArchive() else turn(1); return true }
            KeyEvent.KEYCODE_BUTTON_B -> { bookmark(); return true }
            KeyEvent.KEYCODE_BACK -> { if (reader.parent != null) { showShelf(); return true } }
        }
        return super.onKeyDown(code, event)
    }
    override fun onDestroy() { displays.unregisterDisplayListener(listener); second?.dismiss(); super.onDestroy() }
    private val listener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) { connectDisplay(); render() }
        override fun onDisplayRemoved(id: Int) { second?.dismiss(); second = null; dual = false; statusUpdate(); render() }
        override fun onDisplayChanged(id: Int) { connectDisplay(); render() }
    }

    private inner class MangaPresentation(context: Context, display: Display) : Presentation(context, display) {
        private lateinit var image: ImageView
        private lateinit var caption: TextView
        override fun onCreate(state: Bundle?) {
            super.onCreate(state); window?.statusBarColor = Color.BLACK
            val layout = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
            caption = TextView(context).apply { textSize = 9f; gravity = Gravity.CENTER; letterSpacing = .12f; setTextColor(red); setPadding(0, dp(7), 0, dp(7)) }
            image = ImageView(context).apply { scaleType = scale(); setBackgroundColor(Color.BLACK); contentDescription = "Second manga page" }
            touch(image); layout.addView(caption, LinearLayout.LayoutParams(-1, dp(28))); layout.addView(image, LinearLayout.LayoutParams(-1, 0, 1f)); setContentView(layout)
        }
        fun fit() { if (::image.isInitialized) image.scaleType = scale() }
        fun showPage(file: File?, index: Int, total: Int) {
            if (!::image.isInitialized) return
            image.setImageBitmap(file?.let { BitmapFactory.decodeFile(it.absolutePath) })
            caption.text = if (index >= 0) "TWINLEAF  /  PAGE ${index + 1} OF $total" else "END OF VOLUME"
        }
    }
}
