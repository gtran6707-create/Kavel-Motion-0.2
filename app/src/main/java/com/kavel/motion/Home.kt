package com.kavel.motion
import android.app.*
import android.content.*
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.*
import android.widget.*
import java.io.File

fun Context.dp(v: Int) = (v*resources.displayMetrics.density).toInt()
fun Context.card(stroke: Int = 0xFF343A46.toInt()) = GradientDrawable().apply { setColor(0xFF232833.toInt()); cornerRadius = dp(10).toFloat(); setStroke(dp(1),stroke) }
fun Context.label(s: String, size: Float = 14f) = TextView(this).apply { text = s; textSize = size; setTextColor(Color.WHITE); setPadding(dp(8),dp(8),dp(8),dp(8)) }

class Home : Activity() {
    override fun onResume() { super.onResume(); draw() }
    private fun open(id: String, export: Boolean = false) = startActivity(Intent(this,Editor::class.java).putExtra("id",id).putExtra("export",export))
    private fun newId() = System.currentTimeMillis().toString()
    private fun draw() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16),dp(16),dp(16),dp(16)); setBackgroundColor(0xFF181C23.toInt()) }
        fun add(v: View) = root.addView(v, LinearLayout.LayoutParams(-1,-2).apply { bottomMargin = dp(12) })
        add(label("Kavel Motion 0.2",18f))
        add(label("Welcome to\nKavel Motion",22f).apply { background = card(); setCompoundDrawablesWithIntrinsicBounds(R.drawable.logo,0,0,0); compoundDrawablePadding = dp(12); setPadding(dp(16),dp(16),dp(16),dp(16)) })
        add(label("⊕  Tạo Dự Án",16f).apply { gravity = Gravity.CENTER; background = card(0xFF8B6CF6.toInt()); setPadding(0,dp(16),0,dp(16))
            setOnClickListener { val p = Project(newId(),"Dự án ${Project.all(this@Home).size+1}"); p.save(this@Home); open(p.id) } })
        add(label("Danh Sách Dự Án",16f))
        val all = Project.all(this)
        if (all.isEmpty()) add(label("🗂\nHiện Tại bạn chưa có dự án nào").apply { gravity = Gravity.CENTER; alpha = .6f })
        for (p in all) {
            val row = LinearLayout(this).apply { background = card(); gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8),dp(8),dp(8),dp(8)); setOnClickListener { open(p.id) } }
            val img = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(Color.BLACK) }
            p.layers.firstOrNull { it.kind != 2 }?.let { img.setImageBitmap(Media.frame(this,it,0)) }
            row.addView(img, dp(56), dp(56))
            row.addView(label(p.name,16f), LinearLayout.LayoutParams(0,-2,1f))
            row.addView(label("⋮",22f).apply { setOnClickListener { a -> PopupMenu(this@Home,a).apply {
                listOf("Đổi tên","Coppy Dự Án","Xoá Dự Án","Xuất Dự Án").forEach { menu.add(it) }
                setOnMenuItemClickListener { m -> when (m.title.toString()) {
                    "Đổi tên" -> { val e = EditText(this@Home).apply { setText(p.name) }
                        AlertDialog.Builder(this@Home).setView(e).setPositiveButton("Lưu") { _, _ -> p.name = e.text.toString(); p.save(this@Home); draw() }.show() }
                    "Coppy Dự Án" -> { Project.parse(p.json(),newId()).apply { name += " (copy)" }.save(this@Home); draw() }
                    "Xoá Dự Án" -> AlertDialog.Builder(this@Home).setMessage("Xoá ${p.name}?").setNegativeButton("Huỷ",null)
                        .setPositiveButton("Xoá") { _, _ -> File(filesDir,"${p.id}.kavel").delete(); draw() }.show()
                    else -> open(p.id,true) }; true }
                show() } } })
            add(row)
        }
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; setBackgroundColor(0xFF181C23.toInt()); addView(root) })
    }
}
