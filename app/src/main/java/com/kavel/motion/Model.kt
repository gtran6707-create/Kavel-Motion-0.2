package com.kavel.motion
import android.content.Context
import android.graphics.*
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import org.json.*
import java.io.File
import kotlin.math.*

val RATIOS = listOf("16:9" to 16f/9, "9:16" to 9f/16, "1:1" to 1f, "4:3" to 4f/3, "4:5" to .8f)
val EASES = arrayOf("Linear","Ease In","Ease Out","Bounce","Elastic")
val FX = arrayOf("Không","Rung","Xoay","Zoom","Lắc","Sóng ngang")
val FILTERS = arrayOf("Gốc","Đen trắng","Sepia","Ấm","Lạnh")

class Key(val t: Long, var v: FloatArray, var ease: Int = 0)
class Layer(var kind: Int, var src: String, var start: Long, var end: Long) {
    var hidden = false; var locked = false; var fx = 0; var filter = 0
    var v = floatArrayOf(0f,0f,1f,0f,1f) // x,y,scale,rotate,opacity
    val keys = mutableListOf<Key>()
    fun at(time: Long): FloatArray {
        if (keys.isEmpty()) return v.clone()
        val r = time - start; val i = keys.indexOfLast { it.t <= r }
        if (i < 0) return keys[0].v.clone()
        if (i == keys.lastIndex) return keys[i].v.clone()
        val a = keys[i]; val b = keys[i+1]
        val f = ease(a.ease, (r-a.t).toFloat()/(b.t-a.t))
        return FloatArray(5) { a.v[it] + (b.v[it]-a.v[it])*f }
    }
    fun put(time: Long, n: FloatArray, force: Boolean = false) {
        if (keys.isEmpty() && !force) { v = n; return }
        val r = time - start; val old = keys.find { abs(it.t-r) < 50 }
        if (old != null) old.v = n else { keys.add(Key(r,n)); keys.sortBy { it.t } }
    }
}
fun ease(e: Int, x: Float): Float = when (e) {
    1 -> x*x
    2 -> 1-(1-x)*(1-x)
    3 -> { var p = x; val n = 7.5625f
        if (p < 1/2.75f) n*p*p else if (p < 2/2.75f) { p -= 1.5f/2.75f; n*p*p+.75f }
        else if (p < 2.5f/2.75f) { p -= 2.25f/2.75f; n*p*p+.9375f } else { p -= 2.625f/2.75f; n*p*p+.984375f } }
    4 -> if (x <= 0f || x >= 1f) x else 2f.pow(-10*x)*sin((x*10-.75f)*2.0944f)+1
    else -> x
}
class Project(val id: String, var name: String) {
    var ratio = 0; val layers = mutableListOf<Layer>()
    fun duration() = layers.maxOfOrNull { it.end } ?: 0L
    fun json(): String = JSONObject().put("id",id).put("name",name).put("ratio",ratio).put("layers", JSONArray(layers.map { l ->
        JSONObject().put("kind",l.kind).put("src",l.src).put("start",l.start).put("end",l.end)
            .put("hidden",l.hidden).put("locked",l.locked).put("fx",l.fx).put("filter",l.filter).put("v",arr(l.v))
            .put("keys",JSONArray(l.keys.map { JSONObject().put("t",it.t).put("e",it.ease).put("v",arr(it.v)) }))
    })).toString()
    private fun arr(a: FloatArray) = JSONArray(a.map { it.toDouble() })
    fun save(c: Context) = File(c.filesDir,"$id.kavel").writeText(json())
    companion object {
        private fun floats(a: JSONArray) = FloatArray(5) { a.getDouble(it).toFloat() }
        fun parse(s: String, newId: String? = null): Project {
            val o = JSONObject(s); val p = Project(newId ?: o.getString("id"), o.getString("name")); p.ratio = o.getInt("ratio")
            val ls = o.getJSONArray("layers")
            for (i in 0 until ls.length()) { val j = ls.getJSONObject(i)
                val l = Layer(j.getInt("kind"),j.getString("src"),j.getLong("start"),j.getLong("end"))
                l.hidden = j.getBoolean("hidden"); l.locked = j.getBoolean("locked"); l.fx = j.getInt("fx"); l.filter = j.getInt("filter"); l.v = floats(j.getJSONArray("v"))
                val ks = j.getJSONArray("keys")
                for (k in 0 until ks.length()) ks.getJSONObject(k).let { l.keys.add(Key(it.getLong("t"),floats(it.getJSONArray("v")),it.getInt("e"))) }
                p.layers.add(l) }
            return p
        }
        fun load(c: Context, id: String) = parse(File(c.filesDir,"$id.kavel").readText())
        fun all(c: Context) = (c.filesDir.listFiles() ?: emptyArray<File>()).filter { it.extension == "kavel" }
            .sortedByDescending { it.lastModified() }.map { parse(it.readText()) }
    }
}
object Media {
    private val cache = object : LruCache<String,Bitmap>(96*1024*1024) { override fun sizeOf(k: String, b: Bitmap) = b.byteCount }
    fun frame(c: Context, l: Layer, ms: Long): Bitmap? {
        if (l.kind == 2) return null
        val key = l.src + if (l.kind == 1) "@${ms/33}" else ""
        cache.get(key)?.let { return it }
        return try {
            val b = if (l.kind == 0) ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, Uri.parse(l.src))) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val m = max(info.size.width, info.size.height); if (m > 2048) d.setTargetSampleSize(m/2048+1)
            } else MediaMetadataRetriever().use { it.setDataSource(c, Uri.parse(l.src)); it.getScaledFrameAtTime(ms*1000, MediaMetadataRetriever.OPTION_CLOSEST, 1280, 1280) }
            b?.also { cache.put(key,it) }
        } catch (e: Exception) { null }
    }
    fun render(c: Context, cv: Canvas, w: Float, h: Float, p: Project, t: Long) {
        cv.drawRect(0f,0f,w,h,Paint())
        for (l in p.layers) {
            if (l.hidden || t < l.start || t > l.end) continue
            val v = l.at(t); val s = (t-l.start)/1000f
            when (l.fx) { 1 -> { v[0] += sin(s*60)*.01f; v[1] += cos(s*47)*.01f }; 2 -> v[3] += s*180
                3 -> v[2] *= 1+s*.1f; 4 -> v[3] += sin(s*6)*12; 5 -> v[0] += sin(s*4)*.08f }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = Color.WHITE; alpha = (v[4].coerceIn(0f,1f)*255).toInt() }
            if (l.filter > 0) paint.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { when (l.filter) {
                1 -> setSaturation(0f); 2 -> { setSaturation(0f); postConcat(ColorMatrix().apply { setScale(1.15f,1f,.75f,1f) }) }
                3 -> setScale(1.15f,1.03f,.85f,1f); else -> setScale(.85f,1f,1.18f,1f) } })
            cv.save(); cv.translate(w*(.5f+v[0]), h*(.5f+v[1])); cv.rotate(v[3]); cv.scale(v[2],v[2])
            if (l.kind == 2) { paint.textSize = w*.09f; paint.textAlign = Paint.Align.CENTER; paint.setShadowLayer(8f,3f,3f,Color.BLACK); cv.drawText(l.src,0f,0f,paint) }
            else frame(c,l,t-l.start)?.let { val bh = w*it.height/it.width; cv.drawBitmap(it,null,RectF(-w/2,-bh/2,w/2,bh/2),paint) }
            cv.restore()
        }
    }
}
