package com.kavel.motion
import android.graphics.*
import android.view.*
import android.widget.PopupMenu
import kotlin.math.*

class Timeline(private val e: Editor) : View(e) {
    private val pps = e.dp(60).toFloat(); private val left = e.dp(40).toFloat()
    private val top = e.dp(24); private val row = e.dp(56)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = e.dp(11).toFloat() }
    private var off = 0f; private var mode = 0; private var downX = 0f; private var lastX = 0f
    private var s0 = 0L; private var e0 = 0L
    private fun x(ms: Long) = left + ms*pps/1000 - off
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), max(e.dp(180), top + row*e.p.layers.size))
    private fun box(c: Canvas, l: Float, t: Float, r: Float, b: Float, col: Int) { paint.color = col; c.drawRect(l,t,r,b,paint) }
    override fun onDraw(c: Canvas) {
        paint.color = Color.GRAY
        for (s in 0..(e.p.duration()/1000+10).toInt()) if (x(s*1000L) >= left) c.drawText("${s}s", x(s*1000L), e.dp(16).toFloat(), paint)
        e.p.layers.forEachIndexed { i, l ->
            val y = (top+i*row).toFloat(); val a = x(l.start); val b = x(l.end); val t = y+e.dp(16); val bt = y+row-e.dp(4)
            paint.color = Color.LTGRAY; c.drawText("Lớp ${i+1}" + (if (l.locked) " 🔒" else ""), left, y+e.dp(12), paint)
            c.save(); c.clipRect(left,y,width.toFloat(),y+row)
            box(c,a,t,b,bt,if (i == e.sel) 0xFF8B6CF6.toInt() else 0xFF2A8C86.toInt())
            val bmp = Media.frame(e,l,0); val size = bt-t
            if (bmp != null) { var px = a; c.save(); c.clipRect(a,t,b,bt)
                while (px < min(b,width.toFloat())) { if (px+size > left) c.drawBitmap(bmp,null,RectF(px,t,px+size,bt),null); px += size }
                c.restore() } else { paint.color = Color.WHITE; c.drawText(l.src,a+e.dp(14),t+size/2,paint) }
            box(c,a,t,a+e.dp(10),bt,Color.WHITE); box(c,b-e.dp(10),t,b,bt,Color.WHITE)
            paint.color = Color.YELLOW; l.keys.forEach { c.drawCircle(x(l.start+it.t),bt-e.dp(5),e.dp(4).toFloat(),paint) }
            c.restore()
            paint.color = Color.WHITE; c.drawText(if (l.hidden) "🚫 ⋮" else "👁 ⋮", e.dp(4).toFloat(), t+e.dp(22), paint)
        }
        box(c,x(e.t),0f,x(e.t)+e.dp(2),height.toFloat(),0xFFFF5A5A.toInt())
    }
    private fun seek(px: Float) { e.t = ((px-left+off)*1000/pps).toLong().coerceAtLeast(0); e.refresh() }
    private fun menu() { val l = e.p.layers[e.sel]
        PopupMenu(e,this).apply { listOf("Ẩn/Hiện","Khoá/Mở khoá","Nhân bản","Đưa lên trên","Xoá").forEach { menu.add(it) }
            setOnMenuItemClickListener { m -> e.change { val ls = e.p.layers; val i = e.sel; when (m.title.toString()) {
                "Ẩn/Hiện" -> l.hidden = !l.hidden
                "Khoá/Mở khoá" -> l.locked = !l.locked
                "Nhân bản" -> { val copy = Project.parse(e.p.json()).layers[i]; ls.add(i+1,copy) }
                "Đưa lên trên" -> { ls.removeAt(i); ls.add(l) }
                else -> { ls.removeAt(i); e.sel = -1 } }; Unit }; true }
            show() } }
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val i = if (ev.y < top) -1 else ((ev.y-top)/row).toInt()
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x; lastX = ev.x; mode = 0
                val l = e.p.layers.getOrNull(i)
                if (i < 0) mode = 4 else if (l != null) {
                    e.sel = i
                    if (ev.x < left) { menu(); mode = -1 }
                    else if (!l.locked && ev.x >= x(l.start)-e.dp(12) && ev.x <= x(l.end)+e.dp(12)) {
                        mode = if (ev.x < x(l.start)+e.dp(18)) 1 else if (ev.x > x(l.end)-e.dp(18)) 2 else 3
                        s0 = l.start; e0 = l.end; e.snapshot()
                    }
                }
                if (mode != 0) parent.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                val d = ((ev.x-downX)*1000/pps).toLong()
                val l = e.p.layers.getOrNull(e.sel)
                if (mode == 4) seek(ev.x)
                else if (mode == 0) off = max(0f, off+lastX-ev.x)
                else if (l != null && mode == 1) l.start = (s0+d).coerceIn(0,e0-200)
                else if (l != null && mode == 2) l.end = max(s0+200,e0+d)
                else if (l != null && mode == 3) { l.start = max(0,s0+d); l.end = l.start+e0-s0 }
                lastX = ev.x
            }
            MotionEvent.ACTION_UP -> { if ((mode == 0 || mode == 4) && abs(ev.x-downX) < e.dp(8) && ev.x > left) seek(ev.x); e.p.save(e) }
        }
        e.refresh(); return true
    }
}
