package com.reelguard.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

/** Bar chart of blocks per day with a 7-day moving-average line. */
class BlockChartView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private var data: List<Pair<Date, Int>> = emptyList()
    private var progress = 1f

    private val d = resources.displayMetrics.density
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val todayPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x22FFFFFF; strokeWidth = 1f * d
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE9EEEC.toInt(); strokeWidth = 2.2f * d; style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF2F2F7.toInt(); textSize = 10f * d; textAlign = Paint.Align.CENTER
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF9A9AB0.toInt(); textSize = 10f * d; textAlign = Paint.Align.CENTER
    }
    private val dayFmt = SimpleDateFormat("EEEEE", Locale.getDefault())
    private val dateFmt = SimpleDateFormat("d", Locale.getDefault())

    fun setData(points: List<Pair<Date, Int>>, animate: Boolean = true) {
        data = points
        if (animate) {
            progress = 0f
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 900
                interpolator = DecelerateInterpolator(1.6f)
                addUpdateListener { progress = it.animatedValue as Float; invalidate() }
                start()
            }
        } else {
            progress = 1f
            invalidate()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        barPaint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFF1FD67F.toInt(), 0xFF0B5A36.toInt(), Shader.TileMode.CLAMP)
        todayPaint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFFFFFFFF.toInt(), 0xFF1FD67F.toInt(), Shader.TileMode.CLAMP)
    }

    override fun onDraw(c: Canvas) {
        if (data.isEmpty()) return
        val w = width.toFloat()
        val h = height.toFloat()
        val padTop = 20f * d
        val padBottom = 30f * d
        val chartH = h - padTop - padBottom
        val n = data.size
        val maxV = max(4, data.maxOf { it.second })
        val slot = w / n
        val barW = slot * 0.58f

        for (i in 0..3) {
            val y = padTop + chartH * i / 3f
            c.drawLine(0f, y, w, y, gridPaint)
        }

        val avgPts = ArrayList<Pair<Float, Float>>()
        data.forEachIndexed { i, (date, v) ->
            val cx = slot * i + slot / 2f
            val bh = chartH * (v.toFloat() / maxV) * progress
            val top = padTop + chartH - bh
            val isToday = i == n - 1
            if (v > 0) {
                val r = RectF(cx - barW / 2, top, cx + barW / 2, padTop + chartH)
                c.drawRect(r, if (isToday) todayPaint else barPaint)
                if (n <= 16 && progress > 0.9f) c.drawText(v.toString(), cx, top - 4f * d, valuePaint)
            } else {
                val r = RectF(cx - barW / 2, padTop + chartH - 2f * d, cx + barW / 2, padTop + chartH)
                c.drawRect(r, gridPaint)
            }
            val showLabel = n <= 16 || i % 5 == 0 || isToday
            if (showLabel) {
                val lbl = if (n <= 9) dayFmt.format(date) else dateFmt.format(date)
                c.drawText(lbl, cx, h - 8f * d, labelPaint)
            }
            // trailing 7-day average
            val from = max(0, i - 6)
            val avg = data.subList(from, i + 1).map { it.second }.average().toFloat()
            avgPts.add(cx to padTop + chartH - chartH * (avg / maxV) * progress)
        }

        if (n >= 4) {
            val path = Path()
            avgPts.forEachIndexed { i, (x, y) -> if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
            c.drawPath(path, linePaint)
            val last = avgPts.last()
            c.drawCircle(last.first, last.second, 4f * d, dotPaint)
        }
    }
}
