package tr.olgun.excel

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
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.olgun.tablotara.R
import com.olgun.tablotara.SessionClear
import com.olgun.tablotara.TapFeedback
import java.io.File
import java.io.OutputStream
import java.util.concurrent.Executors

class CompareActivity : ComponentActivity() {
    private val bg = 0xFFF8FAFC.toInt()
    private val blue = 0xFF0284C7.toInt()
    private val ink = 0xFF1E293B.toInt()
    private val gray = 0xFF64748B.toInt()
    private val border = 0xFFCBD5E1.toInt()
    private val palette = intArrayOf(0xFFBBF7D0.toInt(),0xFFFDE68A.toInt(),0xFFFECACA.toInt())
    private val tones = intArrayOf(0xFF166534.toInt(),0xFF92400E.toInt(),0xFF991B1B.toInt())
    private val worker = Executors.newSingleThreadExecutor()
    private var oldUri: Uri? = null
    private var newUri: Uri? = null
    private var matched = 0
    private var totals = emptyMap<Kind, DifferenceCount>()
    private var all = emptyList<Diff>()
    private var visible = emptyList<Diff>()
    private var selectedKind: Kind? = null
    private var completed = false
    private var busy = false
    private var generation = 0L
    private var pendingExport = emptyList<Diff>()
    private lateinit var scanTab: Button
    private lateinit var first: TextView
    private lateinit var second: TextView
    private lateinit var compare: Button
    private lateinit var excel: Button
    private lateinit var pdf: Button
    private lateinit var progress: ProgressBar
    private lateinit var status: TextView
    private lateinit var counts: List<TextView>
    private lateinit var list: ListView
    private lateinit var listAdapter: ResultAdapter

    private val excelTypes = arrayOf("application/vnd.ms-excel","application/vnd.openxmlformats-officedocument.spreadsheetml.sheet","application/octet-stream")
    private val pickOld=registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { oldUri=it; clearResults() }
    }
    private val pickNew=registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { newUri=it; clearResults() }
    }
    private val saveExcel=registerForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) { uri -> uri?.let { saveReport(it,true) } }
    private val savePdf=registerForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri -> uri?.let { saveReport(it,false) } }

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
    private fun button(label: String, color: Int, foreground: Int=Color.WHITE, action: ()->Unit) = Button(this).apply {
        text=label; isAllCaps=false; textSize=14f
        typeface=Typeface.DEFAULT_BOLD
        minHeight=0; minimumHeight=0; setPadding(dp(8),0,dp(8),0)
        stateListAnimator=null
        TapFeedback.style(this,color,9,if(color==Color.WHITE)border else null,foreground)
        TapFeedback.bind(this,action)
    }
    private fun picker(label: String, action: ()->Unit) = text(label,14f,ink,true).apply {
        gravity=Gravity.CENTER; maxLines=2; ellipsize=TextUtils.TruncateAt.END
        setPadding(dp(6),dp(4),dp(6),dp(4))
        TapFeedback.style(this,Color.WHITE,9,border,ink)
        TapFeedback.bind(this,action)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        oldUri=savedInstanceState?.getString("old")?.let(Uri::parse)
        newUri=savedInstanceState?.getString("new")?.let(Uri::parse)
        WindowCompat.setDecorFitsSystemWindows(window,false)
        WindowCompat.getInsetsController(window,window.decorView).apply {
            isAppearanceLightStatusBars=true; isAppearanceLightNavigationBars=true
        }
        val root=stack().apply { setBackgroundColor(bg); setPadding(dp(12),dp(6),dp(12),dp(5)) }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, ins ->
            val bars=ins.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime=ins.getInsets(WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left+dp(12),bars.top+dp(6),bars.right+dp(12),maxOf(bars.bottom,ime.bottom)+dp(5))
            ins
        }
        val title=text(getString(R.string.app_name),21f,Color.WHITE,true).apply {
            gravity=Gravity.CENTER; maxLines=1
            setAutoSizeTextTypeUniformWithConfiguration(13,21,1,TypedValue.COMPLEX_UNIT_SP)
            setPadding(dp(14),0,dp(14),0)
            TapFeedback.style(this,Color.BLACK,28,null,Color.WHITE)
            contentDescription="Excel Tara ve Karşılaştır, iki bölümü sıfırla"
            TapFeedback.bind(this) { resetAll() }
        }
        root.addFull(title,52)
        val tabs=row()
        scanTab=button("Tablo Tara",TapFeedback.SCAN,ink) { finish() }
        val current=button("Excel Karşılaştır",TapFeedback.ACTIVE_BLUE,Color.WHITE) { }.apply { isSelected=true }
        tabs.addEqual(scanTab,44); tabs.addEqual(current,44,7)
        root.addFull(tabs,top=7)
        val pickers=row()
        first=picker("Excel 1.Dosya") { if(!busy) runCatching { pickOld.launch(excelTypes) }.onFailure { toast("Dosyalar açılamadı.") } }
        second=picker("Excel 2.Dosya") { if(!busy) runCatching { pickNew.launch(excelTypes) }.onFailure { toast("Dosyalar açılamadı.") } }
        pickers.addEqual(first,58); pickers.addEqual(second,58,8)
        root.addFull(pickers,top=8)
        compare=button("Karşılaştır",TapFeedback.RED) { compareFiles() }
        root.addFull(compare,46,7)
        progress=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply { isIndeterminate=true; visibility=View.GONE }
        root.addFull(progress,4)
        val counters=row()
        counts=Kind.values().mapIndexed { i, kind ->
            text("0\n${kind.title}\n0 satır",13f,tones[i],true).apply {
                gravity=Gravity.CENTER
                TapFeedback.style(this,palette[i],8,null,tones[i])
                TapFeedback.bind(this) {
                    if(!busy && completed) {
                        selectedKind=if(selectedKind==kind)null else kind
                        renderResults()
                        list.setSelection(0)
                    }
                }
                counters.addEqual(this,64,if(i==0)0 else 6)
            }
        }
        root.addFull(counters,top=7)
        status=text("İki Excel dosyası seçiniz.",12f,gray).apply { maxLines=2; setPadding(dp(2),dp(5),dp(2),dp(5)) }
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
        excel=button("Excel Aktar",TapFeedback.BUTTON_BLUE,ink) { startExport(true) }
        pdf=button("PDF Aktar",TapFeedback.BUTTON_BLUE,ink) { startExport(false) }
        exports.addEqual(excel,44); exports.addEqual(pdf,44,8)
        root.addFull(exports,top=5)
        root.addFull(text("Muhammed Yusuf OLGUN",11f,0xFF94A3B8.toInt()).apply { gravity=Gravity.CENTER },20,2)
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
        updateFileLabels(); setBusy(false); renderResults()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("old",oldUri?.toString()); outState.putString("new",newUri?.toString())
    }
    private fun resetAll() {
        SessionClear.reset(this)
        oldUri=null; newUri=null
        clearResults()
    }
    private fun clearResults() {
        generation++
        all=emptyList(); visible=emptyList(); matched=0; totals=emptyMap(); completed=false
        selectedKind=null; pendingExport=emptyList()
        updateFileLabels(); setBusy(false); renderResults()
        list.setSelection(0)
    }
    private fun fileName(uri:Uri): String {
        return runCatching {
            contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use { if(it.moveToFirst()) it.getString(0) else null }
        }.getOrNull() ?: uri.lastPathSegment ?: "Seçildi"
    }
    private fun updateFileLabels() {
        first.text= "Excel 1.Dosya" + (oldUri?.let { "\n"+fileName(it) } ?: "")
        second.text="Excel 2.Dosya" + (newUri?.let { "\n"+fileName(it) } ?: "")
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
    private fun compareFiles() {
        val a=oldUri ?: return
        val b=newUri ?: return
        if(busy)return
        generation++
        val token=generation
        all=emptyList(); matched=0; totals=emptyMap(); completed=false; selectedKind=null; pendingExport=emptyList(); setBusy(true); renderResults()
        status.text="Excel tabloları karşılaştırılıyor…"
        worker.execute {
            try {
                val old=read(a); val new=read(b)
                val result=Compare.runAll(old,new)
                runOnUiThread {
                    if(!active(token)) return@runOnUiThread
                    all=result.diffs; matched=result.matched; totals=result.counts; completed=true
                    setBusy(false); renderResults()
                }
            } catch(e:Exception) { failure(token,e) }
            catch(e:LinkageError) { failure(token,IllegalStateException("Excel okuma bileşeni bu cihazda çalıştırılamadı. XLSX olarak tekrar deneyin.",e)) }
            catch(e:OutOfMemoryError) { failure(token,IllegalStateException("Dosya cihaz belleği için çok büyük.")) }
        }
    }
    private fun active(token:Long)=!isDestroyed && generation==token
    private fun failure(token:Long,error:Exception) {
        runOnUiThread { if(active(token)) { setBusy(false); renderResults(); errorDialog(error) } }
    }
    private fun setBusy(value:Boolean) {
        busy=value; progress.visibility=if(value) View.VISIBLE else View.GONE
        first.isEnabled=!value; second.isEnabled=!value
        scanTab.isEnabled=!value; scanTab.alpha=if(value).45f else 1f
        compare.isEnabled=!value && oldUri!=null && newUri!=null
        excel.isEnabled=!value && completed; pdf.isEnabled=!value && completed
        listOf(compare,excel,pdf,first,second).forEach { it.alpha=if(it.isEnabled)1f else .45f }
    }
    private fun renderResults() {
        visible=all.filteredBy(selectedKind)
        counts.forEachIndexed { i,v ->
            val kind=Kind.values()[i]
            val count=totals[kind] ?: DifferenceCount(0,0)
            v.text="${count.cells}\n${kind.title}\n${count.rows} satır"
            TapFeedback.style(v,palette[i],8,if(selectedKind==kind) tones[i] else null,tones[i])
        }
        status.text=when {
            busy -> "İşleniyor…"
            !completed -> if(oldUri!=null && newUri!=null) "Karşılaştırmaya hazır." else "İki Excel dosyası seçiniz."
            all.isEmpty() -> "Fark bulunamadı. • $matched eşleşen hücre"
            else -> "${visible.size} / ${all.size} farklı hücre • $matched eşleşen"
        }
        listAdapter.notifyDataSetChanged()
    }
    private fun startExport(xlsx:Boolean) {
        if(!completed || busy)return
        // Snapshot exactly what the user can see, including an empty filtered list.
        pendingExport=visible.toList()
        runCatching {
            if(xlsx)saveExcel.launch("Excel-Karsilastirma.xlsx") else savePdf.launch("Excel-Karsilastirma.pdf")
        }.onFailure { toast("Dosya konumu açılamadı.") }
    }
    private fun saveReport(uri:Uri,xlsx:Boolean) {
        if(!completed || busy)return
        val snapshot=pendingExport
        pendingExport=emptyList()
        val token=generation
        setBusy(true)
        worker.execute {
            try {
                contentResolver.openOutputStream(uri,"wt")?.use { out ->
                    if(xlsx) WorkbookIO.write(out,snapshot) else writePdf(out,snapshot)
                } ?: error("Dosya açılamadı.")
                runOnUiThread { if(active(token)) { setBusy(false); renderResults(); toast("Rapor kaydedildi.") } }
            } catch(e:Exception) { failure(token,e) }
            catch(e:LinkageError) { failure(token,IllegalStateException("Rapor oluşturulamadı.",e)) }
        }
    }
    private fun writePdf(output:OutputStream,diffs:List<Diff>) {
        val doc=PdfDocument()
        try {
            val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface=Typeface.create("sans-serif",Typeface.NORMAL); textSize=11f }
            var index=0; var y=0f
            val reportCounts=ComparisonResult(diffs,0).counts
            var page:PdfDocument.Page?=null
            fun nextPage() {
                page?.let(doc::finishPage)
                page=doc.startPage(PdfDocument.PageInfo.Builder(842,595,++index).create())
                val canvas=page!!.canvas
                paint.color=ink; paint.typeface=Typeface.DEFAULT_BOLD; paint.textSize=18f
                canvas.drawText("Excel Tara ve Karşılaştır",26f,34f,paint)
                paint.textSize=10f; paint.typeface=Typeface.DEFAULT
                val summary=Kind.values().joinToString("   •   ") { kind ->
                    val count=reportCounts[kind] ?: DifferenceCount(0,0)
                    "${kind.title}: ${count.cells} hücre / ${count.rows} satır"
                }
                canvas.drawText("$summary   •   Sayfa $index",26f,49f,paint)
                canvas.drawText("Muhammed Yusuf OLGUN",690f,575f,paint)
                paint.textSize=11f; y=64f
            }
            fun line(s:String,color:Int,fill:Int?=null) {
                for(part in s.split('\n')) {
                    var remaining=part
                    do {
                        if(y>552f) nextPage()
                        val count=if(remaining.isEmpty())0 else paint.breakText(remaining,true,784f,null).coerceAtLeast(1)
                        if(fill!=null) {
                            paint.color=fill
                            page!!.canvas.drawRect(26f,y-11f,816f,y+4f,paint)
                        }
                        paint.color=color; page!!.canvas.drawText(remaining.take(count),30f,y,paint); y+=15
                        remaining=remaining.drop(count)
                    } while(remaining.isNotEmpty())
                }
            }
            nextPage()
            if(diffs.isEmpty()) line("Fark bulunamadı.",ink)
            for(d in diffs) {
                if(y>510f) nextPage()
                val fill=palette[d.kind.ordinal]
                line("${d.kind.title}  |  ${d.sheet}  |  ${d.address}",tones[d.kind.ordinal],fill)
                line("Eski: "+(d.before?.display() ?: "—"),ink,fill)
                line("Yeni: "+(d.after?.display() ?: "—"),ink,fill)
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
    override fun onDestroy() { worker.shutdownNow(); super.onDestroy() }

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
            TapFeedback.style(box,palette[d.kind.ordinal],6,tones[d.kind.ordinal])
            (box.getChildAt(0) as TextView).apply {
                val oldRow=d.oldPos?.row
                val newRow=d.newPos?.row
                val rowLabel=if(oldRow!=null && newRow!=null && oldRow!=newRow) "$oldRow → $newRow" else (newRow ?: oldRow).toString()
                text="${d.sheet}\nSatır $rowLabel · ${d.address}\n${d.kind.title}"
                setTextColor(tones[d.kind.ordinal])
            }
            (box.getChildAt(1) as TextView).apply {
                text=d.before?.display() ?: "—"
                setTextColor(if(d.before==null)gray else tones[d.kind.ordinal])
            }
            (box.getChildAt(2) as TextView).apply {
                text=d.after?.display() ?: "—"
                setTextColor(if(d.after==null)gray else tones[d.kind.ordinal])
            }
            TapFeedback.bind(box) {
                AlertDialog.Builder(this@CompareActivity).setTitle("${d.sheet} • ${d.address}")
                    .setMessage("${d.kind.title}\n\nEski değer:\n${d.before?.display() ?: "—"}\n\nYeni değer:\n${d.after?.display() ?: "—"}").setPositiveButton("Kapat",null).show()
            }
            return box
        }
    }
}
