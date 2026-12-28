package com.olgun.tablotara

import android.app.AlertDialog
import android.content.Intent
import android.util.TypedValue
import tr.olgun.excel.CompareActivity
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONArray
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.atan2

class MainActivity : ComponentActivity() {
    private val bg = Color.rgb(248,250,252)
    private val blue = Color.rgb(2,132,199)
    private val dark = Color.rgb(30,41,59)
    private val border = Color.rgb(203,213,225)
    private val pale = Color.rgb(224,242,254)
    private val green = Color.rgb(21,128,61)
    private val muted = Color.rgb(71,85,105)
    private val white = Color.WHITE

    private val worker = Executors.newSingleThreadExecutor()
    private val recognizerDelegate = lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val recognizer by recognizerDelegate
    private var image: Bitmap? = null
    private var captured: Uri? = null
    private var cameraFile: File? = null
    private var busy = false
    private var data = mutableListOf<MutableList<String>>()
    private var page = 0
    private var selectedRow = -1
    private var selectedCol = -1
    private val pageSize = 24
    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var previewCard: LinearLayout
    private lateinit var crop: CropView
    private lateinit var status: TextView
    private lateinit var spinner: ProgressBar
    private lateinit var tableContainer: LinearLayout
    private lateinit var tableCard: LinearLayout
    private lateinit var tableSummary: TextView
    private lateinit var selectionLabel: TextView
    private lateinit var pagination: TextView
    private lateinit var tableScroll: HorizontalScrollView
    private lateinit var cameraButton: Button
    private lateinit var galleryButton: Button
    private lateinit var rotateButton: Button
    private lateinit var resetButton: Button
    private lateinit var scanButton: Button
    private lateinit var exportButton: Button
    private lateinit var csvButton: Button
    private lateinit var clearButton: Button
    private lateinit var addRowButton: Button
    private lateinit var addColButton: Button
    private lateinit var delRowButton: Button
    private lateinit var delColButton: Button
    private lateinit var prevButton: Button
    private lateinit var nextButton: Button
    private lateinit var newTableButton: Button

    private val selectImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { openImage(it) }
    }
    private val takePhoto = registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = captured
        val file = cameraFile
        captured = null
        cameraFile = null
        if (success && uri != null) openImage(uri, file) else file?.delete()
    }
    private val saveExcel = registerForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) { uri ->
        uri?.let { export(it, true) }
    }
    private val saveCsv = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let { export(it, false) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        captured = savedInstanceState?.getString("captured")?.let(Uri::parse)
        cameraFile = savedInstanceState?.getString("cameraFile")?.let(::File)
        restoreTable()
        // Explicit edge-to-edge safe area: display cutout, status bar and navigation bar.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (android.os.Build.VERSION.SDK_INT < 26) window.navigationBarColor = Color.BLACK
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        buildUi()
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(safe.left + dp(14), safe.top + dp(6), safe.right + dp(14), maxOf(safe.bottom, keyboard.bottom) + dp(6))
            insets
        }
        ViewCompat.requestApplyInsets(root)
        renderTable()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("captured", captured?.toString())
        outState.putString("cameraFile", cameraFile?.absolutePath)
    }

    private fun dp(n: Int) = (n * resources.displayMetrics.density + .5f).toInt()
    private fun shape(fill: Int, radius: Int = 8, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radius).toFloat()
            if (stroke != null) setStroke(dp(1),stroke)
        }

    private fun label(value: String, size: Float = 14f, color: Int = dark, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
        }

    private fun button(value: String, color: Int = blue, textColor: Int = white, action: () -> Unit): Button =
        Button(this).apply {
            text = value
            textSize = 13f
            isAllCaps = false
            setTextColor(textColor)
            setTypeface(null, Typeface.BOLD)
            minHeight = dp(44)
            minimumHeight = dp(44)
            minimumWidth = 0
            minWidth = 0
            setPadding(dp(9), dp(6), dp(9), dp(6))
            background = RippleDrawable(ColorStateList.valueOf(0x26000000), shape(color, 10, if (color == white) border else null), null)
            stateListAnimator = null
            setOnClickListener { action() }
        }

    private fun vertical() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun card() = vertical().apply { background = shape(white, 12, border); setPadding(dp(12),dp(12),dp(12),dp(12)) }
    private fun add(parent: LinearLayout, child: View, top: Int = 0, height: Int = ViewGroup.LayoutParams.WRAP_CONTENT) {
        parent.addView(child, LinearLayout.LayoutParams(-1,height).apply { topMargin = dp(top) })
    }
    private fun split(parent: LinearLayout, vararg buttons: View, top: Int = 8) {
        val line = row()
        buttons.forEachIndexed { i, child -> line.addView(child, LinearLayout.LayoutParams(0,-2,1f).apply { if (i > 0) marginStart = dp(7) }) }
        add(parent, line, top)
    }

    private fun buildUi() {
        root = vertical().apply { setBackgroundColor(bg); setPadding(dp(14),dp(6),dp(14),dp(6)) }
        setContentView(root)

        // Main black rounded title band beneath the camera cutout.
        val title = label(getString(R.string.app_name), 21f, white, true).apply {
            gravity = Gravity.CENTER
            background = shape(Color.BLACK, 28)
            setPadding(dp(14),dp(11),dp(14),dp(11))
            maxLines = 1
            setAutoSizeTextTypeUniformWithConfiguration(13, 21, 1, TypedValue.COMPLEX_UNIT_SP)
            contentDescription = getString(R.string.app_name)
        }
        add(root, title, height = dp(52))
        val scanTab = button("Tablo Tara", blue) { /* Already selected. */ }.apply {
            isClickable = false; isFocusable = false; contentDescription = "Tablo Tara, seçili"
        }
        val compareTab = button("Excel Karşılaştır", white, blue) {
            if (busy) toast("Önce tarama işleminin bitmesini bekleyin.")
            else startActivity(Intent(this, CompareActivity::class.java))
        }
        split(root, scanTab, compareTab, top = 7)
        val scrolling = ScrollView(this).apply { isFillViewport = false; clipToPadding = false }
        root.addView(scrolling, LinearLayout.LayoutParams(-1,0,1f).apply { topMargin = dp(10) })
        content = vertical().apply { setPadding(0,0,0,dp(12)) }
        scrolling.addView(content, ViewGroup.LayoutParams(-1,-2))

        val source = card()
        add(source, label("Fotoğraftan Excel'e",19f,dark,true))
        add(source, label("Bir tablo fotoğrafı çekin veya galeriden seçin.",13f,muted), 5)
        cameraButton = button("Fotoğraf Çek") { launchCamera() }
        galleryButton = button("Galeriden Seç") {
            runCatching { selectImage.launch("image/*") }.onFailure { toast("Galeri açılamadı.") }
        }
        split(source, cameraButton, galleryButton, top = 12)
        add(content, source)

        previewCard = card().apply { visibility = View.GONE }
        add(previewCard,label("Fotoğrafı hazırla",16f,dark,true))
        add(previewCard,label("Mavi köşeleri tablonun kenarlarına sürükleyin. Gerekirse döndürün.",12f,muted),5)
        crop = CropView(this).apply { contentDescription = "Tablo alanını dört köşeden ayarla"; setBackgroundColor(bg) }
        add(previewCard, crop, 8, dp(252))
        rotateButton = button("90° Döndür", white, blue) {
            val original = image ?: return@button
            setBusy(true, "Fotoğraf döndürülüyor…")
            worker.execute {
                val result = runCatching { ScanImage.rotate(original,90f) }
                runOnUiThread {
                    if (isDestroyed) return@runOnUiThread
                    result.onSuccess { image = it; crop.setImage(it); setBusy(false,"Fotoğraf hazır.") }
                        .onFailure { setBusy(false,"Fotoğraf döndürülemedi.") }
                }
            }
        }
        resetButton = button("Köşeleri Sıfırla", white, blue) { crop.resetCorners() }
        split(previewCard, rotateButton, resetButton, top = 8)
        scanButton = button("Tabloyu Tara") { requestScan() }
        add(previewCard, scanButton, 8)
        add(content, previewCard, 10)

        val statusRow = row()
        spinner = ProgressBar(this, null, android.R.attr.progressBarStyleSmall).apply { visibility = View.GONE }
        statusRow.addView(spinner, LinearLayout.LayoutParams(dp(22),dp(22)).apply { marginEnd = dp(9) })
        status = label("Çevrimdışı • Görseller cihazınızda kalır.",12f,muted).apply { setPadding(0,dp(4),0,dp(4)); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        statusRow.addView(status,LinearLayout.LayoutParams(0,-2,1f))
        add(content,statusRow,7)

        tableCard = card()
        add(tableCard,label("Algılanan Tablo",18f,dark,true))
        tableSummary = label("",13f,muted)
        add(tableCard,tableSummary,4)
        tableScroll = HorizontalScrollView(this).apply { isFillViewport = false; isHorizontalScrollBarEnabled = true }
        tableContainer = vertical()
        tableScroll.addView(tableContainer, ViewGroup.LayoutParams(-2,-2))
        add(tableCard,tableScroll,10)
        prevButton = button("‹ Önceki",white,blue) { if (page > 0) { page--; renderTable() } }
        nextButton = button("Sonraki ›",white,blue) { if ((page+1)*pageSize < data.size) { page++; renderTable() } }
        pagination = label("",12f,muted).apply { gravity = Gravity.CENTER }
        val pageRow = row()
        pageRow.addView(prevButton,LinearLayout.LayoutParams(0,-2,1f))
        pageRow.addView(pagination,LinearLayout.LayoutParams(0,-2,1f))
        pageRow.addView(nextButton,LinearLayout.LayoutParams(0,-2,1f))
        add(tableCard,pageRow,6)
        selectionLabel = label("",12f,muted)
        add(tableCard,selectionLabel,5)
        addRowButton = button("+ Satır",white,blue) { insertRow() }
        addColButton = button("+ Sütun",white,blue) { insertColumn() }
        split(tableCard,addRowButton,addColButton)
        delRowButton = button("Satır Sil",white,Color.rgb(185,28,28)) { deleteRow() }
        delColButton = button("Sütun Sil",white,Color.rgb(185,28,28)) { deleteColumn() }
        split(tableCard,delRowButton,delColButton)
        newTableButton = button("Boş Tablo Oluştur",white,blue) { createBlank() }
        clearButton = button("Tabloyu Temizle",white,Color.rgb(185,28,28)) { clearTable() }
        split(tableCard,newTableButton,clearButton)
        add(content,tableCard,10)

        exportButton = button("Excel Olarak Kaydet",green) {
            if (data.isNotEmpty()) runCatching { saveExcel.launch("Excel-Tara.xlsx") }.onFailure { toast("Dosya seçici açılamadı.") }
        }
        csvButton = button("CSV Olarak Kaydet",white,green) {
            if (data.isNotEmpty()) runCatching { saveCsv.launch("Excel-Tara.csv") }.onFailure { toast("Dosya seçici açılamadı.") }
        }
        add(content,exportButton,12)
        add(content,csvButton,7)
        add(root,label("Muhammed Yusuf OLGUN",12f,muted).apply { gravity = Gravity.CENTER; setPadding(0,dp(6),0,dp(2)) },2)
    }

    private fun toast(message: String) = Toast.makeText(this,message,Toast.LENGTH_SHORT).show()

    private fun setBusy(value: Boolean, message: String) {
        busy = value
        status.text = message
        spinner.visibility = if (value) View.VISIBLE else View.GONE
        updateControls()
    }
    private fun updateControls() {
        val hasTable = data.isNotEmpty() && data.first().isNotEmpty()
        val hasImage = image != null
        cameraButton.isEnabled = !busy
        galleryButton.isEnabled = !busy
        scanButton.isEnabled = !busy && hasImage
        rotateButton.isEnabled = !busy && hasImage
        resetButton.isEnabled = !busy && hasImage
        exportButton.isEnabled = !busy && hasTable
        csvButton.isEnabled = !busy && hasTable
        addRowButton.isEnabled = !busy && hasTable && data.size < TableEngine.MAX_ROWS
        addColButton.isEnabled = !busy && hasTable && data.first().size < TableEngine.MAX_COLS
        delRowButton.isEnabled = !busy && hasTable && selectedRow in data.indices
        delColButton.isEnabled = !busy && hasTable && selectedCol in data.first().indices
        newTableButton.isEnabled = !busy && !hasTable
        clearButton.isEnabled = !busy && hasTable
        prevButton.isEnabled = !busy && page > 0
        nextButton.isEnabled = !busy && (page+1)*pageSize < data.size
        listOf(cameraButton,galleryButton,scanButton,rotateButton,resetButton,exportButton,csvButton,addRowButton,addColButton,delRowButton,delColButton,newTableButton,clearButton,prevButton,nextButton).forEach {
            it.alpha = if (it.isEnabled) 1f else .45f
        }
    }

    private fun launchCamera() {
        try {
            val dir = File(cacheDir,"captures").apply { mkdirs() }
            // Clear stale temporary photos, but do not touch anything outside the camera cache.
            dir.listFiles()?.filter { System.currentTimeMillis()-it.lastModified() > 86_400_000 }?.forEach { it.delete() }
            val file = File.createTempFile("scan-", ".jpg", dir)
            val uri = FileProvider.getUriForFile(this,"${packageName}.files",file)
            captured = uri
            cameraFile = file
            takePhoto.launch(uri)
        } catch (_: Exception) {
            cameraFile?.delete()
            cameraFile = null
            captured = null
            toast("Kamera açılamadı. Galeriden fotoğraf seçebilirsiniz.")
        }
    }

    private fun openImage(uri: Uri, tempFile: File? = null) {
        if (busy) { tempFile?.delete(); return }
        setBusy(true,"Fotoğraf yükleniyor…")
        worker.execute {
            val result = runCatching { ScanImage.load(contentResolver,uri) }
            tempFile?.delete()
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                result.onSuccess {
                    image = it
                    crop.setImage(it)
                    previewCard.visibility = View.VISIBLE
                    setBusy(false,"Tablo köşelerini ayarlayın, ardından Tabloyu Tara düğmesine dokunun.")
                }.onFailure { setBusy(false, "Görsel açılamadı. Başka bir fotoğraf deneyin.") }
            }
        }
    }

    private fun requestScan() {
        if (busy || image == null) return
        if (data.isEmpty()) scan(false)
        else AlertDialog.Builder(this)
            .setTitle("Taranan tablo")
            .setItems(arrayOf("Mevcut tabloyu değiştir", "Mevcut tablonun altına ekle")) { _, choice -> scan(choice == 1) }
            .setNegativeButton("Vazgeç",null).show()
    }

    private fun scan(append: Boolean) {
        val source = image ?: return
        val corners = crop.corners()
        val cropped = crop.hasCrop()
        setBusy(true,"Görüntü iyileştiriliyor…")
        worker.execute {
            val processed = runCatching { ScanImage.enhance(if (cropped) ScanImage.rectify(source,corners) else source) }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                processed.onSuccess { recognize(it,append,true) }
                    .onFailure { setBusy(false,it.message ?: "Görüntü işlenemedi.") }
            }
        }
    }

    private fun recognize(bitmap: Bitmap, append: Boolean, deskew: Boolean) {
        if (isDestroyed) return
        status.text = "Metin ve hücreler algılanıyor…"
        try {
            recognizer.process(InputImage.fromBitmap(bitmap,0))
                .addOnSuccessListener { result ->
                    if (isDestroyed) return@addOnSuccessListener
                    val angles = result.textBlocks.flatMap { it.lines }.mapNotNull { line ->
                        val p = line.cornerPoints ?: return@mapNotNull null
                        if (p.size < 2) null else Math.toDegrees(atan2((p[1].y-p[0].y).toDouble(),(p[1].x-p[0].x).toDouble()))
                    }.filter { abs(it) <= 15.0 }.sorted()
                    val angle = angles.getOrNull(angles.size/2) ?: 0.0
                    if (deskew && angles.size >= 3 && abs(angle) in 1.0..15.0) {
                        worker.execute {
                            val corrected = runCatching { ScanImage.rotate(bitmap,-angle.toFloat()) }
                            runOnUiThread {
                                if (isDestroyed) return@runOnUiThread
                                corrected.onSuccess { recognize(it,append,false) }.onFailure { detectTable(bitmap,result,append) }
                            }
                        }
                    } else detectTable(bitmap,result,append)
                }
                .addOnFailureListener {
                    if (!isDestroyed) setBusy(false,"Metin tanıma başarısız. Daha net bir fotoğrafla tekrar deneyin.")
                }
        } catch (_: Exception) {
            setBusy(false,"Metin tanıma başlatılamadı.")
        }
    }

    private fun detectTable(bitmap: Bitmap, result: Text, append: Boolean) {
        val words = result.textBlocks.flatMap { it.lines }.flatMap { it.elements }.mapNotNull {
            val b = it.boundingBox ?: return@mapNotNull null
            Word(it.text,b.left,b.top,b.right,b.bottom)
        }
        worker.execute {
            val scanned = runCatching {
                val pixels = IntArray(bitmap.width*bitmap.height)
                bitmap.getPixels(pixels,0,bitmap.width,0,0,bitmap.width,bitmap.height)
                val ys = TableEngine.detectLines(bitmap.width,bitmap.height,pixels,true)
                val xs = TableEngine.detectLines(bitmap.width,bitmap.height,pixels,false)
                TableEngine.build(words,xs,ys)
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                scanned.onSuccess { applyScan(it,append) }
                    .onFailure { setBusy(false,"Tablo algılanamadı. Daha net bir fotoğraf deneyin.") }
            }
        }
    }

    private fun applyScan(result: TableResult, append: Boolean) {
        if (result.cells.isEmpty()) {
            setBusy(false,"Tablo veya okunabilir metin bulunamadı. Alanı seçip tekrar deneyin.")
            return
        }
        val incoming = result.cells
        if (append && data.size + incoming.size > TableEngine.MAX_ROWS) {
            setBusy(false,"En fazla ${TableEngine.MAX_ROWS} satır eklenebilir. Önce mevcut tabloyu kaydedin.")
            return
        }
        val combined = if (append) data.map { it.toList() } + incoming else incoming
        val n = combined.maxOf { it.size }.coerceAtMost(TableEngine.MAX_COLS)
        data = combined.map { row -> MutableList(n) { row.getOrElse(it) { "" } } }.toMutableList()
        page = 0; selectedRow = -1; selectedCol = -1
        persistTable()
        setBusy(false, if (result.ruled) "Tablo çizgileri algılandı. Hücreleri kontrol edin." else "Metin konumlarından tablo oluşturuldu. Hücreleri kontrol edin.")
        renderTable()
    }

    private fun cell(text: String, bgColor: Int, width: Int, bold: Boolean = false): TextView =
        label(text,13f,dark,bold).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = shape(bgColor,0,border)
            setPadding(dp(9),dp(9),dp(9),dp(9))
            minHeight = dp(43)
            layoutParams = LinearLayout.LayoutParams(dp(width),-1)
        }

    private fun renderTable() {
        tableContainer.removeAllViews()
        val cols = data.firstOrNull()?.size ?: 0
        val hasTable = data.isNotEmpty() && cols > 0
        tableSummary.text = if (hasTable) "${data.size} satır · $cols sütun · Hücreye dokunarak düzenleyin." else "Henüz taranmış tablo yok."
        tableScroll.visibility = if (hasTable) View.VISIBLE else View.GONE
        if (!hasTable) {
            selectedRow = -1; selectedCol = -1; page = 0
            pagination.text = "0 / 0"
            selectionLabel.text = "Fotoğraf tarayın veya boş bir tablo oluşturun."
            updateControls()
            return
        }
        page = page.coerceIn(0,(data.size-1)/pageSize)
        val widths = (0 until cols).map { c ->
            val len = data.maxOfOrNull { it[c].lineSequence().maxOfOrNull { s -> s.length } ?: 0 } ?: 0
            (len*7+30).coerceIn(100,220)
        }
        val header = row()
        header.addView(cell("#",pale,50,true))
        for (c in 0 until cols) {
            header.addView(cell(ExcelExport.column(c), if (selectedCol == c) Color.rgb(186,230,253) else pale,widths[c],true).apply {
                setOnClickListener {
                    if (!busy) { selectedCol = c; selectedRow = -1; renderTable() }
                }
                contentDescription = "${ExcelExport.column(c)} sütununu seç"
            })
        }
        tableContainer.addView(header,LinearLayout.LayoutParams(-2,-2))
        val end = minOf(data.size,(page+1)*pageSize)
        for (r in page*pageSize until end) {
            val line = row()
            line.addView(cell((r+1).toString(),if (selectedRow == r) Color.rgb(186,230,253) else pale,50,true).apply {
                setOnClickListener { if (!busy) { selectedRow = r; selectedCol = -1; renderTable() } }
                contentDescription = "${r+1}. satırı seç"
            })
            for (c in 0 until cols) {
                val selected = selectedRow == r && selectedCol == c
                line.addView(cell(data[r][c],if (selected) Color.rgb(186,230,253) else if (r == 0) Color.rgb(240,249,255) else white,widths[c],r==0).apply {
                    setOnClickListener { if (!busy) editCell(r,c) }
                    contentDescription = "${ExcelExport.column(c)}${r+1}: ${data[r][c]}"
                })
            }
            tableContainer.addView(line,LinearLayout.LayoutParams(-2,-2))
        }
        pagination.text = "${page+1} / ${(data.size+pageSize-1)/pageSize}"
        selectionLabel.text = when {
            selectedRow >= 0 && selectedCol >= 0 -> "Seçili: ${ExcelExport.column(selectedCol)}${selectedRow+1}"
            selectedRow >= 0 -> "Seçili satır: ${selectedRow+1}"
            selectedCol >= 0 -> "Seçili sütun: ${ExcelExport.column(selectedCol)}"
            else -> "Satır veya sütun başlığına dokunarak seçebilirsiniz."
        }
        updateControls()
    }

    private fun editCell(r: Int, c: Int) {
        selectedRow = r
        selectedCol = c
        renderTable()
        val edit = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setText(data[r][c])
            selectAll()
            minLines = 2
            maxLines = 6
            filters = arrayOf(android.text.InputFilter.LengthFilter(32767))
        }
        val holder = vertical().apply { setPadding(dp(20),dp(8),dp(20),0); addView(edit) }
        val dialog = AlertDialog.Builder(this).setTitle("${ExcelExport.column(c)}${r+1} hücresini düzenle")
            .setView(holder).setNegativeButton("Vazgeç",null)
            .setPositiveButton("Kaydet") { _, _ -> data[r][c] = edit.text.toString(); persistTable(); renderTable() }.create()
        edit.requestFocus()
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        dialog.show()
    }
    private fun createBlank() {
        data = MutableList(3) { MutableList(3) { "" } }
        page = 0; selectedRow = -1; selectedCol = -1
        persistTable(); renderTable()
    }
    private fun insertRow() {
        if (data.isEmpty() || data.size >= TableEngine.MAX_ROWS) return
        val i = if (selectedRow >= 0) selectedRow+1 else data.size
        data.add(i,MutableList(data.first().size) { "" })
        selectedRow = i; selectedCol = -1; page = i/pageSize
        persistTable(); renderTable()
    }
    private fun insertColumn() {
        if (data.isEmpty() || data.first().size >= TableEngine.MAX_COLS) return
        val i = if (selectedCol >= 0) selectedCol+1 else data.first().size
        data.forEach { it.add(i,"") }
        selectedCol = i; selectedRow = -1
        persistTable(); renderTable()
    }
    private fun deleteRow() {
        if (selectedRow !in data.indices) return
        val i = selectedRow
        AlertDialog.Builder(this).setTitle("${i+1}. satır silinsin mi?").setNegativeButton("Vazgeç",null)
            .setPositiveButton("Sil") { _,_ ->
                data.removeAt(i); selectedRow = -1; selectedCol = -1; persistTable(); renderTable()
            }.show()
    }
    private fun deleteColumn() {
        if (data.isEmpty() || selectedCol !in data.first().indices) return
        val i = selectedCol
        AlertDialog.Builder(this).setTitle("${ExcelExport.column(i)} sütunu silinsin mi?").setNegativeButton("Vazgeç",null)
            .setPositiveButton("Sil") { _,_ ->
                data.forEach { it.removeAt(i) }
                if (data.first().isEmpty()) data.clear()
                selectedRow = -1; selectedCol = -1; persistTable(); renderTable()
            }.show()
    }
    private fun clearTable() {
        AlertDialog.Builder(this).setTitle("Tablo temizlensin mi?").setMessage("Kaydedilmemiş tablo verileri silinecek.")
            .setNegativeButton("Vazgeç",null).setPositiveButton("Temizle") { _,_ ->
                data.clear(); page = 0; selectedRow = -1; selectedCol = -1; persistTable(); renderTable()
            }.show()
    }

    private fun persistTable() {
        // Atomic file in app-private storage, excluded from cloud backup.
        val file = android.util.AtomicFile(File(filesDir,"table.json"))
        if (data.isEmpty()) { file.delete(); return }
        val arr = JSONArray()
        data.forEach { r -> val row = JSONArray(); r.forEach { row.put(it) }; arr.put(row) }
        var stream: java.io.FileOutputStream? = null
        try {
            stream = file.startWrite()
            stream.write(arr.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(stream)
        } catch (_: Exception) {
            stream?.let { file.failWrite(it) }
            toast("Taslak kaydedilemedi. Excel olarak dışarı aktarın.")
        }
    }
    private fun restoreTable() {
        runCatching {
            val arr = JSONArray(android.util.AtomicFile(File(filesDir,"table.json")).readFully().toString(Charsets.UTF_8))
            val rows = (0 until minOf(arr.length(),TableEngine.MAX_ROWS)).map { i ->
                val r = arr.getJSONArray(i)
                (0 until minOf(r.length(),TableEngine.MAX_COLS)).map { r.getString(it) }
            }
            val count = rows.maxOfOrNull { it.size } ?: 0
            if (count > 0) data = rows.map { r -> MutableList(count) { r.getOrElse(it) { "" } } }.toMutableList()
        }
    }
    private fun export(uri: Uri, xlsx: Boolean) {
        if (data.isEmpty() || busy) return
        val snapshot = data.map { it.toList() }
        setBusy(true,"Dosya hazırlanıyor…")
        worker.execute {
            val result = runCatching {
                val out = contentResolver.openOutputStream(uri,"wt") ?: error("Dosya açılamadı")
                out.use { if (xlsx) ExcelExport.xlsx(it,snapshot) else ExcelExport.csv(it,snapshot) }
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                setBusy(false,if (result.isSuccess) (if (xlsx) "Excel dosyası kaydedildi." else "CSV dosyası kaydedildi.") else "Dosya kaydedilemedi.")
                if (result.isSuccess) toast("Dosya kaydedildi.")
            }
        }
    }
    override fun onDestroy() {
        super.onDestroy()
        worker.shutdownNow()
        // Close the bundled ML Kit client's resources.
        if (recognizerDelegate.isInitialized()) recognizer.close()
    }
}
