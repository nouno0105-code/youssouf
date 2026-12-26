package com.youssouf.keymapper

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.hypot

class EditorActivity : Activity() {
    private lateinit var board: Board
    private val prefs by lazy { getSharedPreferences("mapper", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        board = Board(this)
        board.items = Binding.decodeAll(prefs.getString("config", "") ?: "")
        setContentView(board)
        val saved = prefs.getString("image", null)
        if (saved == null || !load(Uri.parse(saved))) pickImage()
    }

    private fun pickImage() {
        Toast.makeText(this, "اختر لقطة شاشة من اللعبة", Toast.LENGTH_LONG).show()
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
        }
        startActivityForResult(intent, 1)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) {
            if (board.image == null) finish()
            return
        }
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
        }
        if (load(uri)) prefs.edit().putString("image", uri.toString()).apply()
    }

    private fun load(uri: Uri): Boolean = try {
        val bitmap = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
        board.image = bitmap
        board.invalidate()
        bitmap != null
    } catch (_: Exception) {
        false
    }

    private fun save() {
        prefs.edit().putString("config", Binding.encodeAll(board.items)).apply()
        board.invalidate()
    }

    private fun addAt(x: Int, y: Int) {
        val image = board.image ?: return
        val names = listOf("عصا الحركة WASD", "كاميرا الماوس", "صورة أخرى للخلفية") +
            Keys.all.map { it.first }
        AlertDialog.Builder(this)
            .setTitle("ماذا تضع هنا؟")
            .setItems(names.toTypedArray()) { _, which ->
                when (which) {
                    0 -> {
                        board.items.removeAll { it.type == "j" }
                        board.items.add(Binding("j", x, y, image.height / 8))
                    }
                    1 -> {
                        board.items.removeAll { it.type == "c" }
                        board.items.add(Binding("c", x, y, 100))
                    }
                    2 -> pickImage()
                    else -> {
                        val code = Keys.all[which - 3].second
                        board.items.removeAll { it.type == "k" && it.value == code }
                        board.items.add(Binding("k", x, y, code))
                    }
                }
                save()
            }
            .show()
    }

    private fun options(b: Binding) {
        val choices = if (b.type == "k") arrayOf("حذف") else arrayOf("حذف", "زيادة +", "نقصان -")
        val title = when (b.type) {
            "j" -> "WASD (الحجم ${b.value})"
            "c" -> "الكاميرا (الحساسية ${b.value}%)"
            else -> Keys.name(b.value)
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(choices) { _, which ->
                when (which) {
                    0 -> board.items.remove(b)
                    1 -> b.value += 20
                    2 -> b.value = (b.value - 20).coerceAtLeast(20)
                }
                save()
            }
            .show()
    }

    /** Coordinates are stored in screenshot pixels, which equal screen pixels. */
    private inner class Board(context: Context) : View(context) {
        var image: Bitmap? = null
        var items: MutableList<Binding> = mutableListOf()
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var dragged: Binding? = null
        private var startX = 0f
        private var startY = 0f
        private var moved = false

        private fun sx() = (image?.width ?: width).toFloat() / width
        private fun sy() = (image?.height ?: height).toFloat() / height

        override fun onDraw(canvas: Canvas) {
            canvas.drawColor(Color.BLACK)
            val img = image ?: return
            canvas.drawBitmap(img, null, RectF(0f, 0f, width.toFloat(), height.toFloat()), null)
            for (b in items) {
                val x = b.x / sx()
                val y = b.y / sy()
                val radius = if (b.type == "j") b.value / sx() else 45f
                paint.color = Color.argb(150, 0, 0, 0)
                canvas.drawCircle(x, y, radius, paint)
                paint.color = Color.GREEN
                paint.textSize = 30f
                paint.textAlign = Paint.Align.CENTER
                val label = when (b.type) {
                    "j" -> "WASD"
                    "c" -> "CAM"
                    else -> Keys.name(b.value).replace("Mouse ", "M-")
                }
                canvas.drawText(label, x, y + 10f, paint)
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (image == null) {
                if (event.action == MotionEvent.ACTION_UP) pickImage()
                return true
            }
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.x
                    startY = event.y
                    moved = false
                    dragged = items.lastOrNull {
                        hypot(it.x / sx() - event.x, it.y / sy() - event.y) < 60f
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(event.x - startX) > 20 || abs(event.y - startY) > 20) moved = true
                    val b = dragged
                    if (b != null && moved) {
                        b.x = (event.x.coerceIn(0f, width.toFloat()) * sx()).toInt()
                        b.y = (event.y.coerceIn(0f, height.toFloat()) * sy()).toInt()
                        invalidate()
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val b = dragged
                    dragged = null
                    if (moved) save()
                    else if (b != null) options(b)
                    else addAt((event.x * sx()).toInt(), (event.y * sy()).toInt())
                }
            }
            return true
        }
    }
}
