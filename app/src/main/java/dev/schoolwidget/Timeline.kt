package dev.schoolwidget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

/** Рисует таймлайн уроков: блоки пропорциональны длительности, текущий — акцентом. */
object Timeline {
    private const val W = 1000
    private const val H = 40

    fun lessons(blocks: List<Pair<Int, Int>>, nowMinute: Int, accent: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        val barTop = H * 0.30f
        val barBottom = H * 0.70f
        val radius = (barBottom - barTop) * 0.35f

        // выходной: тихая пунктирная линия на всю ширину
        if (blocks.isEmpty()) {
            paint.color = 0x2EFFFFFF
            var x = 0f
            while (x < W) {
                canvas.drawCircle(x + 2f, H / 2f, 2f, paint)
                x += 14f
            }
            return bitmap
        }

        val start = blocks.minOf { it.first }
        val end = blocks.maxOf { it.second }
        val span = (end - start).coerceAtLeast(1).toFloat()

        blocks.forEach { (from, to) ->
            if (to <= from) return@forEach
            val left = (from - start) / span * W
            val right = (to - start) / span * W
            paint.color = when {
                nowMinute >= to -> 0x59FFFFFF
                nowMinute in from until to -> accent
                else -> 0x33FFFFFF
            }
            canvas.drawRoundRect(RectF(left, barTop, right, barBottom), radius, radius, paint)
        }

        if (nowMinute in start..end) {
            val x = ((nowMinute - start) / span * W).coerceIn(1f, W - 1f)
            paint.color = 0xE6FFFFFF.toInt()
            paint.strokeWidth = 2.5f
            canvas.drawLine(x, H * 0.10f, x, H * 0.90f, paint)
        }
        return bitmap
    }
}
