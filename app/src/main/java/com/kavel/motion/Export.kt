package com.kavel.motion
import android.app.AlertDialog
import android.content.ContentValues
import android.graphics.*
import android.media.*
import android.provider.MediaStore
import android.widget.*

object Exporter {
    fun dialog(e: Editor) {
        val box = LinearLayout(e).apply { orientation = LinearLayout.VERTICAL; setPadding(e.dp(16),0,e.dp(16),0) }
        fun spin(title: String, items: List<String>, def: Int) = Spinner(e).also {
            it.adapter = ArrayAdapter(e, android.R.layout.simple_spinner_dropdown_item, items); it.setSelection(def)
            box.addView(e.label(title)); box.addView(it) }
        val res = listOf(360,480,720,1080,1440,2160); val fps = listOf(5,12,15,24,30,60)
        val r = spin("Resolution", listOf("360p","480p","720p","1080p","1440p","4K"), 3)
        val f = spin("Frame rate (FPS)", fps.map { "$it fps" }, 3)
        val k = spin("Format", listOf("VIDEO MP4","ẢNH PNG"), 0)
        AlertDialog.Builder(e).setTitle("Xuất Dự Án").setView(box).setNegativeButton("Đóng",null).setPositiveButton("XUẤT") { _, _ ->
            val mp4 = k.selectedItemPosition == 0
            if (mp4 && e.p.duration() == 0L) { e.toast("Dự án đang trống"); return@setPositiveButton }
            val project = Project.parse(e.p.json()); val time = e.t
            val ratio = RATIOS[project.ratio].second; val s = res[r.selectedItemPosition]; val rate = fps[f.selectedItemPosition]
            val w = (if (ratio >= 1) (s*ratio).toInt() else s)/2*2
            val h = (if (ratio >= 1) s else (s/ratio).toInt())/2*2
            e.toast("Đang xuất, vui lòng giữ app mở…")
            Thread { val msg = try { save(e,project,w,h,rate,time,mp4); "Đã lưu vào thư viện" } catch (x: Throwable) { "Lỗi xuất: ${x.message}" }
                e.runOnUiThread { e.toast(msg) } }.start()
        }.show()
    }
    private fun save(e: Editor, p: Project, w: Int, h: Int, fps: Int, time: Long, mp4: Boolean) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "kavel_${System.currentTimeMillis()}" + if (mp4) ".mp4" else ".png")
            put(MediaStore.MediaColumns.MIME_TYPE, if (mp4) "video/mp4" else "image/png") }
        val uri = e.contentResolver.insert(if (mp4) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
        val bmp = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888); val canvas = Canvas(bmp)
        if (!mp4) { Media.render(e,canvas,w.toFloat(),h.toFloat(),p,time)
            e.contentResolver.openOutputStream(uri)!!.use { bmp.compress(Bitmap.CompressFormat.PNG,100,it) }; return }
        val format = MediaFormat.createVideoFormat("video/avc",w,h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, w*h*4); setInteger(MediaFormat.KEY_FRAME_RATE, fps); setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1) }
        val codec = MediaCodec.createEncoderByType("video/avc")
        e.contentResolver.openFileDescriptor(uri,"rw")!!.use { fd ->
            val mux = MediaMuxer(fd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                codec.configure(format,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE); codec.start()
                val total = p.duration()*fps/1000; val info = MediaCodec.BufferInfo(); val pixels = IntArray(w*h)
                var n = 0L; var sent = false; var done = false; var track = 0
                while (!done) {
                    if (!sent) { val i = codec.dequeueInputBuffer(10000)
                        if (i >= 0) { val us = n*1_000_000/fps
                            if (n < total) { Media.render(e,canvas,w.toFloat(),h.toFloat(),p,n*1000/fps); bmp.getPixels(pixels,0,w,0,0,w,h)
                                yuv(codec.getInputImage(i)!!,pixels,w,h); codec.queueInputBuffer(i,0,w*h*3/2,us,0); n++ }
                            else { codec.queueInputBuffer(i,0,0,us,MediaCodec.BUFFER_FLAG_END_OF_STREAM); sent = true } } }
                    val o = codec.dequeueOutputBuffer(info,10000)
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { track = mux.addTrack(codec.outputFormat); mux.start() }
                    else if (o >= 0) {
                        if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) mux.writeSampleData(track,codec.getOutputBuffer(o)!!,info)
                        codec.releaseOutputBuffer(o,false)
                        done = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0 }
                }
                mux.stop()
            } finally { codec.release(); mux.release() }
        }
    }
    private fun yuv(img: Image, px: IntArray, w: Int, h: Int) {
        val (y,u,v) = img.planes
        for (j in 0 until h) for (i in 0 until w) {
            val c = px[j*w+i]; val r = c shr 16 and 255; val g = c shr 8 and 255; val b = c and 255
            y.buffer.put(j*y.rowStride+i*y.pixelStride, (((66*r+129*g+25*b+128) shr 8)+16).toByte())
            if (i%2 == 0 && j%2 == 0) {
                u.buffer.put(j/2*u.rowStride+i/2*u.pixelStride, (((-38*r-74*g+112*b+128) shr 8)+128).toByte())
                v.buffer.put(j/2*v.rowStride+i/2*v.pixelStride, (((112*r-94*g-18*b+128) shr 8)+128).toByte()) }
        }
    }
}
