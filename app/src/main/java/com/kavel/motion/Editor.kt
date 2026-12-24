package com.kavel.motion
import android.app.*
import android.content.Intent
import android.graphics.*
import android.net.Uri
import android.media.MediaMetadataRetriever
import android.os.*
import android.view.*
import android.widget.*
import kotlin.math.*

class Editor : Activity() {
    lateinit var p: Project; var sel = -1; var t = 0L
    private var playing = false; private var last = 0L
    private val undo = ArrayDeque<String>(); private val redo = ArrayDeque<String>()
    private lateinit var preview: View; private lateinit var time: TextView; private lateinit var line: Timeline
    fun layer() = p.layers.getOrNull(sel)
    fun snapshot() { undo.addLast(p.json()); if (undo.size > 50) undo.removeFirst(); redo.clear() }
    fun change(f: () -> Unit) { snapshot(); f(); p.save(this); refresh() }
    fun refresh() { preview.invalidate(); line.requestLayout(); line.invalidate(); time.text = "%.2fs / %.2fs".format(t/1000f,p.duration()/1000f) }
    private fun history(from: ArrayDeque<String>, to: ArrayDeque<String>) { val s = from.removeLastOrNull() ?: return; to.addLast(p.json()); p = Project.parse(s); sel = -1; p.save(this); refresh() }
    private val tick = object : Runnable { override fun run() {
        if (!playing) return
        val now = SystemClock.elapsedRealtime(); t += now-last; last = now
        if (t >= p.duration()) { t = p.duration(); playing = false } else preview.postDelayed(this,33)
        refresh() } }
    private fun bar(vararg items: Pair<String,() -> Unit>) = LinearLayout(this).apply { items.forEach { (s,f) ->
        addView(label(s,12f).apply { gravity = Gravity.CENTER; setOnClickListener { f() } }, LinearLayout.LayoutParams(0,-2,1f)) } }
    private fun choose(names: Array<String>, f: (Int) -> Unit) { AlertDialog.Builder(this).setItems(names) { _, i -> f(i) }.show() }
    private fun need(f: (Layer) -> Unit) { val l = layer(); if (l == null || l.locked) toast("Hãy chọn một lớp chưa khoá") else f(l) }
    fun toast(s: String) = Toast.makeText(this,s,Toast.LENGTH_LONG).show()
    private fun pick(type: String) = startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type)
        .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*","video/*")), 1)
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        val uri: Uri = data?.data ?: return
        contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val video = contentResolver.getType(uri)?.startsWith("video") == true
        val len = if (video) MediaMetadataRetriever().use { it.setDataSource(this,uri); it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 3000L } else 3000L
        change { p.layers.add(Layer(if (video) 1 else 0, uri.toString(), t, t+len)); sel = p.layers.lastIndex }
    }
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        p = Project.load(this, intent.getStringExtra("id")!!)
        time = label("",12f); line = Timeline(this)
        preview = object : View(this) {
            val box = RectF(); var px = 0f; var py = 0f; var dist = 0f; var ang = 0f
            override fun onDraw(c: Canvas) {
                val r = RATIOS[p.ratio].second
                val w = min(width.toFloat(), height*r); val h = w/r
                box.set((width-w)/2,(height-h)/2,(width+w)/2,(height+h)/2)
                c.save(); c.translate(box.left,box.top); c.clipRect(0f,0f,w,h); Media.render(this@Editor,c,w,h,p,t); c.restore()
            }
            override fun onTouchEvent(e: MotionEvent): Boolean {
                val l = layer() ?: return true
                if (l.locked || t < l.start || t > l.end) return true
                val two = e.pointerCount > 1
                val d = if (two) hypot(e.getX(1)-e.getX(0), e.getY(1)-e.getY(0)) else 0f
                val a = if (two) Math.toDegrees(atan2(e.getY(1)-e.getY(0), e.getX(1)-e.getX(0)).toDouble()).toFloat() else 0f
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> snapshot()
                    MotionEvent.ACTION_MOVE -> {
                        val v = l.at(t)
                        if (two && dist > 0) { v[2] *= d/dist; v[3] += a-ang } else if (!two) { v[0] += (e.x-px)/box.width(); v[1] += (e.y-py)/box.height() }
                        l.put(t,v)
                    }
                    MotionEvent.ACTION_UP -> p.save(this@Editor)
                }
                px = e.x; py = e.y; dist = d; ang = a
                if (e.actionMasked == MotionEvent.ACTION_POINTER_UP) { val o = if (e.actionIndex == 0) 1 else 0; px = e.getX(o); py = e.getY(o); dist = 0f }
                refresh(); return true
            }
        }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xFF181C23.toInt()); fitsSystemWindows = true }
        root.addView(bar("←" to { finish() }, "Tỉ lệ" to { choose(RATIOS.map { it.first }.toTypedArray()) { i -> change { p.ratio = i } } },
            "Xuất ⇪" to { Exporter.dialog(this) }))
        root.addView(preview, LinearLayout.LayoutParams(-1,0,1f))
        root.addView(bar("⏮" to { t = 0; refresh() }, "▶ / ⏸" to { playing = !playing; if (playing) { if (t >= p.duration()) t = 0; last = SystemClock.elapsedRealtime(); preview.post(tick) } },
            "⏭" to { t = p.duration(); refresh() }, "↶" to { history(undo,redo) }, "↷" to { history(redo,undo) }))
        root.addView(time)
        root.addView(ScrollView(this).apply { addView(line) }, LinearLayout.LayoutParams(-1,dp(210)))
        root.addView(bar("Media" to { pick("*/*") }, "Overlay" to { pick("*/*") },
            "Text" to { val e = EditText(this); AlertDialog.Builder(this).setView(e).setPositiveButton("Thêm") { _, _ ->
                change { p.layers.add(Layer(2,e.text.toString(),t,t+3000)); sel = p.layers.lastIndex } }.show() },
            "Keyframe" to { need { l -> choose(arrayOf("Thêm keyframe","Xoá tất cả","Độ mờ 0%","Độ mờ 100%") + EASES.map { "Easing: $it" }) { i -> change {
                if (i == 0) l.put(t,l.at(t),true) else if (i == 1) l.keys.clear()
                else if (i < 4) { val v = l.at(t); v[4] = if (i == 2) 0f else 1f; l.put(t,v) }
                else l.keys.lastOrNull { it.t <= t-l.start }?.ease = i-4
                Unit } } } },
            "Effect" to { need { l -> choose(FX) { i -> change { l.fx = i } } } },
            "Filter" to { need { l -> choose(FILTERS) { i -> change { l.filter = i } } } }))
        setContentView(root); refresh()
        if (intent.getBooleanExtra("export",false)) Exporter.dialog(this)
    }
    override fun onPause() { playing = false; p.save(this); super.onPause() }
}
