package tr.olgun.excel

import androidx.activity.ComponentActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import android.util.TypedValue
import android.util.AtomicFile
import org.json.JSONArray
import com.olgun.tablotara.R
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.Editable
import android.text.TextWatcher
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.util.Log
import android.widget.*
import java.io.File
import java.io.OutputStream
import java.util.Locale
import java.util.concurrent.Executors

class CompareActivity : ComponentActivity() {
    private val bg = 0xFFF8FAFC.toInt()
    private val blue = 0xFF0284C7.toInt()
    private val ink = 0xFF1E293B.toInt()
    private val gray = 0xFF64748B.toInt()
    private val border = 0xFFCBD5E1.toInt()
    private val palette = intArrayOf(0xFFDCFCE7.toInt(),0xFFFEF3C7.toInt(),0xFFFEE2E2.toInt())
    private val tones = intArrayOf(0xFF166534.toInt(),0xFF92400E.toInt(),0xFF991B1B.toInt())
    private val worker = Executors.newSingleThreadExecutor()
    private var oldUri: Uri? = null
    private var newUri: Uri? = null
    private var oldScanned = false
    private var newScanned = false
    private var matched = 0
    private lateinit var scanTab: Button
    private var all = emptyList<Diff>()
    private var visible = emptyList<Diff>()
    private var selectedKind: Kind? = null
    private var filterText = ""
    private var completed = false
    private var busy = false
    private var pendingExport: List<Diff> = emptyList()
    private lateinit var first: TextView
    private lateinit var second: TextView
    private lateinit var compare: Button
    private lateinit var excel: Button
    private lateinit var pdf: Button
    private lateinit var progress: ProgressBar
    private lateinit var key: EditText
    private lateinit var mode: Button
    private var keyMode = false
    private var uiReady = false
    private lateinit var search: EditText
    private lateinit var status: TextView
    private lateinit var counts: List<TextView>
    private lateinit var list: ListView
    private lateinit var listAdapter: ResultAdapter

    private fun dp(n: Int) = (n * resources.displayMetrics.density + 0.5f).toInt()
    private fun rounded(color: Int, radius: Int = 9, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
        stroke?.let { setStroke(dp(1), it) }
    }
    private fun text(s: String, size: Float = 14f, color: Int = ink, bold: Boolean = false) =
        TextView(this).apply { text=s; textSize=size; setTextColor(color); gravity=Gravity.CENTER_VERTICAL; if (bold) setTypeface(null,Typeface.BOLD) }
    private fun row() = LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL; setBaselineAligned(false) }
    private fun stack() = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
    private fun LinearLayout.addFull(view: View, height: Int = -2, top: Int = 0) {
        addView(view, LinearLayout.LayoutParams(-1, if (height < 0) height else dp(height)).apply { topMargin=dp(top) })
    }
    private fun LinearLayout.addEqual(view: View, height: Int = -2, margin: Int = 0) {
        addView(view, LinearLayout.LayoutParams(0,if(height<0)height else dp(height),1f).apply { marginStart=dp(margin) })
    }
    private fun button(label: String, color: Int, white: Boolean = true) = Button(this).apply {
        text=label; isAllCaps=false; setTextColor(if(white) Color.WHITE else ink); textSize=14f
        typeface=Typeface.DEFAULT_BOLD; background=rounded(color,8,if(white)null else border)
        minHeight=0; minimumHeight=0; setPadding(dp(8),0,dp(8),0)
    }
    private fun picker(label: String) = text(label,13f,ink,true).apply {
        gravity=Gravity.CENTER; background=rounded(Color.WHITE,9,border); maxLines=2; ellipsize=TextUtils.TruncateAt.END
        setPadding(dp(6),dp(4),dp(6),dp(4)); isClickable=true; isFocusable=true
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Restore only lightweight selections; no document processing occurs during launch.
        oldUri=savedInstanceState?.getString("old")?.let(Uri::parse)
        newUri=savedInstanceState?.getString("new")?.let(Uri::parse)
        oldScanned=savedInstanceState?.getBoolean("oldScanned",false) ?: false
        newScanned=savedInstanceState?.getBoolean("newScanned",false) ?: false
        keyMode=savedInstanceState?.getBoolean("keyMode", false) ?: false
        try {
            showMainUi(savedInstanceState?.getString("keyColumn") ?: "A")
        } catch(e: RuntimeException) {
            Log.e("ExcelKarsilastir","Main screen initialization failed",e)
            showStartupRecovery(e)
        } catch(e: LinkageError) {
            Log.e("ExcelKarsilastir","Main screen compatibility failure",e)
            showStartupRecovery(e)
        }
    }
    private fun showMainUi(keyColumn: String) {
        uiReady=false
        WindowCompat.setDecorFitsSystemWindows(window,false)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        WindowCompat.getInsetsController(window,window.decorView).apply {
            isAppearanceLightStatusBars=true
            isAppearanceLightNavigationBars=true
        }
        val root=stack().apply { setBackgroundColor(bg); setPadding(dp(12),dp(6),dp(12),dp(5)) }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, ins ->
            val bars=ins.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime=ins.getInsets(WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left+dp(12),bars.top+dp(6),bars.right+dp(12),maxOf(bars.bottom,ime.bottom)+dp(5))
            ins
        }
        val title=text(getString(R.string.app_name),21f,Color.WHITE,true).apply {
            background=rounded(Color.BLACK,28); gravity=Gravity.CENTER; maxLines=1
            setAutoSizeTextTypeUniformWithConfiguration(13,21,1,TypedValue.COMPLEX_UNIT_SP)
            setPadding(dp(14),0,dp(14),0)
        }
        root.addFull(title,52)
        val tabs=row()
        scanTab=button("Tablo Tara",Color.WHITE,false).apply {
            setTextColor(blue)
            setOnClickListener { if (!busy) finish() }
        }
        val current=button("Excel Karşılaştır",blue).apply { isClickable=false; isFocusable=false; contentDescription="Excel Karşılaştır, seçili" }
        tabs.addEqual(scanTab,44); tabs.addEqual(current,44,7)
        root.addFull(tabs,top=7)
        val pickers=row()
        first=picker("1. Excel seç\n(Eski dosya)").apply { setOnClickListener { sourceChoice(11) } }
        second=picker("2. Excel seç\n(Yeni dosya)").apply { setOnClickListener { sourceChoice(12) } }
        pickers.addEqual(first,58); pickers.addEqual(second,58,8)
        root.addFull(pickers,top=8)
        val settings=row()
        // Initialize the editable key before any listener may access it.
        key=EditText(this).apply {
            setSingleLine(); hint="A"; setText(keyColumn); textSize=14f; gravity=Gravity.CENTER
            visibility=if(keyMode) View.VISIBLE else View.GONE
            contentDescription="Anahtar sütun harfi"
        }
        mode=button(if(keyMode) "Anahtar sütuna göre ▾" else "Hücre adresine göre ▾", Color.WHITE, false)
        mode.setOnClickListener {
            AlertDialog.Builder(this).setTitle("Karşılaştırma yöntemi")
                .setSingleChoiceItems(arrayOf("Hücre adresine göre","Anahtar sütuna göre"),if(keyMode) 1 else 0) { dialog, which ->
                    keyMode=which==1
                    key.visibility=if(keyMode) View.VISIBLE else View.GONE
                    mode.text=if(keyMode) "Anahtar sütuna göre ▾" else "Hücre adresine göre ▾"
                    dialog.dismiss()
                }.setNegativeButton("İptal",null).show()
        }
        settings.addView(mode,LinearLayout.LayoutParams(0,dp(40),1f))
        settings.addView(key,LinearLayout.LayoutParams(dp(65),dp(40)))
        root.addFull(settings,top=3)
        compare=button("Karşılaştır",blue).apply { setOnClickListener { compareFiles() } }
        root.addFull(compare,43,3)
        progress=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply { isIndeterminate=true; visibility=View.GONE }
        root.addFull(progress,4)
        val counters=row()
        counts=Kind.values().mapIndexed { i, kind ->
            text("0\n${kind.title}",13f,tones[i],true).apply {
                gravity=Gravity.CENTER; background=rounded(palette[i],8); isClickable=true
                setOnClickListener { selectedKind=if(selectedKind==kind)null else kind; applyFilter() }
                counters.addEqual(this,43,if(i==0)0 else 6)
            }
        }
        root.addFull(counters,top=7)
        val searchRow=row()
        search=EditText(this).apply {
            hint="Hücre, sayfa veya değer ara"; textSize=13f; setSingleLine()
            setPadding(dp(9),0,dp(9),0); background=rounded(Color.WHITE,8,border)
            addTextChangedListener(object: TextWatcher {
                override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
                override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) { filterText=s.toString(); applyFilter() }
                override fun afterTextChanged(s:Editable?) {}
            })
        }
        searchRow.addView(search,LinearLayout.LayoutParams(0,dp(36),1f))
        val reset=button("Tümü",Color.WHITE,false).apply { setOnClickListener { selectedKind=null; search.setText(""); applyFilter() } }
        searchRow.addView(reset,LinearLayout.LayoutParams(dp(64),dp(36)).apply { marginStart=dp(5) })
        root.addFull(searchRow,top=7)
        status=text("İki Excel dosyası veya taranan tablo seçiniz.",12f,gray).apply { maxLines=2; setPadding(dp(2),dp(4),dp(2),dp(4)) }
        root.addFull(status)
        val headers=row().apply { background=rounded(0xFFE2E8F0.toInt(),5) }
        listOf("Sayfa / Hücre","Eski değer","Yeni değer").forEach { h ->
            headers.addEqual(text(h,12f,ink,true).apply { gravity=Gravity.CENTER; maxLines=1 },30)
        }
        root.addFull(headers)
        listAdapter=ResultAdapter()
        list=ListView(this).apply { adapter=listAdapter; dividerHeight=dp(3); divider=null; cacheColorHint=Color.TRANSPARENT; isVerticalScrollBarEnabled=true }
        root.addView(list,LinearLayout.LayoutParams(-1,0,1f))
        val exports=row()
        excel=button("Excel Aktar",0xFF166534.toInt()).apply { setOnClickListener { export(21) } }
        pdf=button("PDF Aktar",0xFFB91C1C.toInt()).apply { setOnClickListener { export(22) } }
        exports.addEqual(excel,40); exports.addEqual(pdf,40,8)
        root.addFull(exports,top=5)
        root.addFull(text("Muhammed Yusuf OLGUN",11f,0xFF94A3B8.toInt()).apply { gravity=Gravity.CENTER },20,2)
        // All views and state are initialized before callbacks and list filtering begin.
        uiReady=true
        updateFileLabels(); setBusy(false); applyFilter()
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
    }
    private fun showStartupRecovery(e: Throwable) {
        uiReady=false
        val panel=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            gravity=Gravity.CENTER
            setPadding(dp(20),dp(30),dp(20),dp(20))
            setBackgroundColor(bg)
        }
        panel.addFull(text(getString(R.string.app_name),20f,ink,true).apply { gravity=Gravity.CENTER },48)
        panel.addFull(text("Ekran başlatılamadı. Sistem hatası: "+e.javaClass.simpleName+"\n"+(e.message ?: ""),14f,ink),top=12)
        panel.addFull(button("Yeniden dene",blue).apply {
            setOnClickListener {
                oldUri=null; newUri=null; oldScanned=false; newScanned=false; keyMode=false; all=emptyList(); completed=false
                recreate()
            }
        },44,12)
        setContentView(panel)
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("old",oldUri?.toString()); outState.putString("new",newUri?.toString())
        outState.putBoolean("oldScanned",oldScanned); outState.putBoolean("newScanned",newScanned)
        outState.putBoolean("keyMode",keyMode)
        if(::key.isInitialized) outState.putString("keyColumn",key.text.toString())
    }
    private fun sourceChoice(code:Int) {
        if(busy) return
        val draft=File(filesDir,"table.json")
        val options=if(draft.exists()) arrayOf("Excel dosyası seç (.xls / .xlsx)","Son taranan/düzenlenen tabloyu kullan") else arrayOf("Excel dosyası seç (.xls / .xlsx)")
        AlertDialog.Builder(this).setTitle(if(code==11) "Eski tablo seç" else "Yeni tablo seç")
            .setItems(options) { _, index ->
                if(index==0) choose(code) else {
                    if((code==11 && newScanned) || (code==12 && oldScanned)) {
                        toast("Taranan tabloyu yalnızca bir tarafta kullanabilirsiniz.")
                    } else {
                        if(code==11) { oldScanned=true; oldUri=null } else { newScanned=true; newUri=null }
                        resetComparison()
                    }
                }
            }.setNegativeButton("Vazgeç",null).show()
    }
    private fun resetComparison() {
        completed=false; all=emptyList(); matched=0; selectedKind=null
        updateFileLabels(); applyFilter(); setBusy(false)
    }
    private fun choose(code:Int) {
        if(busy) return
        try { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type="*/*"
            putExtra(Intent.EXTRA_MIME_TYPES,arrayOf("application/vnd.ms-excel","application/vnd.openxmlformats-officedocument.spreadsheetml.sheet","application/octet-stream"))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        },code) } catch(e:Exception) { errorDialog(e) }
    }
    private fun fileName(uri:Uri?): String? {
        if(uri==null) return null
        return try {
            contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use { if(it.moveToFirst()) it.getString(0) else null } ?: uri.lastPathSegment
        } catch(_:Exception) { uri.lastPathSegment }
    }
    private fun updateFileLabels() {
        first.text="1. Excel (Eski)\n"+(if(oldScanned) "Taranan tablo" else fileName(oldUri) ?: "Dosya seç")
        second.text="2. Excel (Yeni)\n"+(if(newScanned) "Taranan tablo" else fileName(newUri) ?: "Dosya seç")
    }
    @Deprecated("Activity result callback")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(resultCode!=RESULT_OK) return
        val uri=data?.data ?: return
        if(requestCode==11 || requestCode==12) {
            try { contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch(_:Exception) {}
            if(requestCode==11) {oldUri=uri; oldScanned=false} else {newUri=uri; newScanned=false}
            resetComparison()
        } else if(requestCode==21 || requestCode==22) {
            val dataToWrite=pendingExport
            setBusy(true)
            worker.execute {
                try {
                    contentResolver.openOutputStream(uri,"wt")!!.use { output ->
                        if(requestCode==21) WorkbookIO.write(output,dataToWrite) else writePdf(output,dataToWrite)
                    }
                    runOnUiThread { if(!isDestroyed) { setBusy(false); toast("Rapor kaydedildi.") } }
                } catch(e:Exception) { runOnUiThread { if(!isDestroyed) { setBusy(false); errorDialog(e) } } }
                catch(e:LinkageError) { runOnUiThread { if(!isDestroyed) { setBusy(false); errorDialog(IllegalStateException("Rapor bileşeni bu cihazda çalıştırılamadı.", e)) } } }
            }
        }
    }
    private fun read(uri:Uri):Book {
        val file=File.createTempFile("excel-", ".tmp",cacheDir)
        try {
            contentResolver.openInputStream(uri)?.use { input ->
                file.outputStream().use { out ->
                    val buf=ByteArray(65536); var total=0L
                    while(true) { val n=input.read(buf); if(n<0)break; total+=n
                        require(total<=64L*1024*1024) { "Dosya boyutu sınırı 64 MB." }
                        out.write(buf,0,n)
                    }
                }
            } ?: error("Dosya açılamadı.")
            return WorkbookIO.read(file)
        } finally { file.delete() }
    }
    private fun hasOld()=oldScanned || oldUri!=null
    private fun hasNew()=newScanned || newUri!=null

    private fun readScan():Book {
        val array=JSONArray(AtomicFile(File(filesDir,"table.json")).readFully().toString(Charsets.UTF_8))
        val rows=(0 until array.length()).map { r ->
            val row=array.getJSONArray(r)
            (0 until row.length()).map { c -> row.getString(c) }
        }
        require(rows.isNotEmpty() && rows.any { it.any(String::isNotEmpty) }) { "Taranan tabloda karşılaştırılacak veri yok." }
        return ScanWorkbook.fromRows(rows)
    }

    private fun compareFiles() {
        if(!hasOld() || !hasNew() || busy) return
        val a=oldUri; val b=newUri
        val aScan=oldScanned; val bScan=newScanned
        val column=try { if(keyMode) colNumber(key.text.toString()) else null } catch(e:Exception) { errorDialog(e); return }
        all=emptyList(); matched=0; completed=false; selectedKind=null; applyFilter(); setBusy(true)
        status.text="Excel tabloları okunuyor…"
        worker.execute {
            try {
                val old=if(aScan) readScan() else read(requireNotNull(a))
                val new=if(bScan) readScan() else read(requireNotNull(b))
                if(aScan || bScan) {
                    val fileBook=if(aScan) new else old
                    val names=fileBook.keys.toList()
                    require(names.isNotEmpty()) { "Karşılaştırılacak çalışma sayfası bulunamadı." }
                    if(names.size==1) {
                        compareScanToSheet(old,new,aScan,names.first(),column)
                    } else {
                        runOnUiThread {
                            if(isDestroyed) return@runOnUiThread
                            AlertDialog.Builder(this).setTitle("Taranan tablo ile eşleştirilecek sayfa")
                                .setItems(names.toTypedArray()) { _, i ->
                                    worker.execute { compareScanToSheet(old,new,aScan,names[i],column) }
                                }.setNegativeButton("Vazgeç") { _,_ -> setBusy(false); applyFilter() }
                                .setOnCancelListener { setBusy(false); applyFilter() }.show()
                        }
                    }
                } else runComparison(old,new,column)
            } catch(e:Exception) { compareFailure(e) }
            catch(e:LinkageError) { compareFailure(IllegalStateException("Excel okuma bileşeni bu cihazda çalıştırılamadı. XLSX olarak tekrar deneyin.",e)) }
            catch(e:OutOfMemoryError) { compareFailure(IllegalStateException("Dosya cihaz belleği için çok büyük.")) }
        }
    }

    private fun compareScanToSheet(old:Book,new:Book,aScan:Boolean,sheet:String,column:Int?) {
        try {
            val scan=if(aScan) old else new
            val document=if(aScan) new else old
            val scanBook=mapOf(sheet to scan.values.single())
            val docBook=mapOf(sheet to document.getValue(sheet))
            if(aScan) runComparison(scanBook,docBook,column) else runComparison(docBook,scanBook,column)
        } catch(e:Exception) { compareFailure(e) }
        catch(e:OutOfMemoryError) { compareFailure(IllegalStateException("Tablo cihaz belleği için çok büyük.")) }
    }
    private fun runComparison(old:Book,new:Book,column:Int?) {
        val result=Compare.run(old,new,column)
        val same=old.values.sumOf { it.size }-result.count { it.before!=null }
        runOnUiThread {
            if(isDestroyed) return@runOnUiThread
            all=result; matched=same; completed=true; setBusy(false); applyFilter()
        }
    }
    private fun compareFailure(error:Exception) {
        runOnUiThread { if(!isDestroyed) { setBusy(false); applyFilter(); errorDialog(error) } }
    }
    private fun setBusy(value:Boolean) {
        busy=value; progress.visibility=if(value) View.VISIBLE else View.GONE
        first.isEnabled=!value; second.isEnabled=!value; mode.isEnabled=!value; key.isEnabled=!value
        scanTab.isEnabled=!value; scanTab.alpha=if(value).45f else 1f
        compare.isEnabled=!value && hasOld() && hasNew()
        excel.isEnabled=!value && completed; pdf.isEnabled=!value && completed
        listOf(compare,excel,pdf,first,second).forEach { it.alpha=if(it.isEnabled)1f else .45f }
    }
    private fun applyFilter() {
        if(!uiReady || !::listAdapter.isInitialized || !::status.isInitialized || !::counts.isInitialized) return
        val q=filterText.trim().lowercase(Locale("tr","TR"))
        visible=all.filter { d ->
            (selectedKind==null || d.kind==selectedKind) && (q.isEmpty() || listOf(d.sheet,d.address,d.kind.title,d.before?.display().orEmpty(),d.after?.display().orEmpty()).any { it.lowercase(Locale("tr","TR")).contains(q) })
        }
        val total=all.groupingBy { it.kind }.eachCount()
        counts.forEachIndexed { i,v ->
            val kind=Kind.values()[i]; v.text="${total[kind] ?: 0}\n${kind.title}"
            v.background=rounded(palette[i],8,if(selectedKind==kind) tones[i] else null)
        }
        status.text=when {
            !completed && busy -> "İşleniyor…"
            !completed -> if(hasOld() && hasNew()) "Karşılaştırmaya hazır." else "İki Excel dosyası veya taranan tablo seçiniz."
            all.isEmpty() -> "Fark bulunamadı. • $matched eşleşen hücre"
            else -> "${visible.size} / ${all.size} farklı hücre • $matched eşleşen"
        }
        listAdapter.notifyDataSetChanged()
    }
    private fun export(code:Int) {
        if(!completed || busy) return
        pendingExport=all.toList()
        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type=if(code==21) "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" else "application/pdf"
            putExtra(Intent.EXTRA_TITLE,if(code==21)"Excel-Karsilastirma.xlsx" else "Excel-Karsilastirma.pdf")
        },code)
    }
    private fun writePdf(output:OutputStream,diffs:List<Diff>) {
        val doc=PdfDocument()
        try {
            val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface=Typeface.create("sans-serif",Typeface.NORMAL); textSize=11f }
            var index=0; var y=0f
            var page:PdfDocument.Page?=null
            fun nextPage() {
                page?.let(doc::finishPage)
                page=doc.startPage(PdfDocument.PageInfo.Builder(842,595,++index).create())
                val canvas=page!!.canvas
                paint.color=ink; paint.typeface=Typeface.DEFAULT_BOLD; paint.textSize=18f
                canvas.drawText("Excel Tara ve Karşılaştır",26f,34f,paint)
                paint.textSize=10f; paint.typeface=Typeface.DEFAULT
                canvas.drawText("Farklı hücre: ${diffs.size}   •   Sayfa $index",26f,49f,paint)
                canvas.drawText("Muhammed Yusuf OLGUN",690f,575f,paint)
                paint.textSize=11f; y=64f
            }
            fun line(s:String,color:Int) {
                for(part in s.split('\n')) {
                    var remaining=part
                    do {
                        if(y>552f) nextPage()
                        val count=if(remaining.isEmpty())0 else paint.breakText(remaining,true,784f,null).coerceAtLeast(1)
                        paint.color=color; page!!.canvas.drawText(remaining.take(count),30f,y,paint); y+=15
                        remaining=remaining.drop(count)
                    } while(remaining.isNotEmpty())
                }
            }
            nextPage()
            if(diffs.isEmpty()) line("Fark bulunamadı.",ink)
            for(d in diffs) {
                if(y>510f) nextPage()
                val canvas=page!!.canvas
                paint.color=palette[d.kind.ordinal]; canvas.drawRect(26f,y-12,816f,y+4,paint)
                line("${d.kind.title}  |  ${d.sheet}  |  ${d.address}",tones[d.kind.ordinal])
                line("Eski: "+(d.before?.display() ?: "—"),ink)
                line("Yeni: "+(d.after?.display() ?: "—"),ink)
                y+=6
            }
            page?.let(doc::finishPage)
            doc.writeTo(output)
        } finally { doc.close()
        }
    }
    private fun errorDialog(e:Exception) {
        if(isDestroyed)return
        AlertDialog.Builder(this).setTitle("İşlem tamamlanamadı").setMessage(e.message ?: "Excel dosyasını kontrol ediniz.").setPositiveButton("Tamam",null).show()
    }
    private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_LONG).show()
    override fun onDestroy() { worker.shutdown(); super.onDestroy() }

    private inner class ResultAdapter:BaseAdapter() {
        override fun getCount()=visible.size
        override fun getItem(position:Int)=visible[position]
        override fun getItemId(position:Int)=position.toLong()
        override fun getView(position:Int,convertView:View?,parent:ViewGroup?):View {
            val d=getItem(position)
            val box=(convertView as? LinearLayout) ?: row().apply {
                gravity=Gravity.TOP
                repeat(3) { i ->
                    addEqual(text("",12f,ink,i==0).apply {
                        setPadding(dp(5),dp(8),dp(5),dp(8)); gravity=Gravity.CENTER_VERTICAL
                        maxLines=4; ellipsize=TextUtils.TruncateAt.END
                    })
                }
            }
            box.background=rounded(palette[d.kind.ordinal],5)
            (box.getChildAt(0) as TextView).apply { text="${d.sheet}\n${d.address}\n${d.kind.title}"; setTextColor(tones[d.kind.ordinal]) }
            (box.getChildAt(1) as TextView).text=d.before?.display() ?: "—"
            (box.getChildAt(2) as TextView).text=d.after?.display() ?: "—"
            box.setOnClickListener {
                AlertDialog.Builder(this@CompareActivity).setTitle("${d.sheet} • ${d.address}")
                    .setMessage("${d.kind.title}\n\nEski değer:\n${d.before?.display() ?: "—"}\n\nYeni değer:\n${d.after?.display() ?: "—"}").setPositiveButton("Kapat",null).show()
            }
            return box
        }
    }
}
