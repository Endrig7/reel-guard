package com.reelguard.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.View
import android.widget.LinearLayout
import androidx.appcompat.widget.AppCompatButton
import androidx.appcompat.widget.AppCompatEditText
import androidx.appcompat.widget.AppCompatTextView

/** A rectangle with the top-right and bottom-left corners cut at 45 degrees. */
class AngledDrawable(
    private var fill: Int,
    private val stroke: Int,
    private val strokeWidth: Float,
    private val cut: Float,
    private val round: Boolean = false
) : Drawable() {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.MITER
    }
    private val path = Path()
    var pressed = false
        set(v) { if (field != v) { field = v; invalidateSelf() } }

    override fun onBoundsChange(b: android.graphics.Rect) {
        val i = strokeWidth / 2f
        val l = b.left + i
        val t = b.top + i
        val r = b.right - i
        val btm = b.bottom - i
        val c = minOf(cut, (r - l) / 2f, (btm - t) / 2f)
        path.reset()
        if (round) {
            val rad = (btm - t) / 2f
            path.addRoundRect(l, t, r, btm, rad, rad, Path.Direction.CW)
            return
        }
        if (c <= 0f) {
            path.addRect(l, t, r, btm, Path.Direction.CW)
            return
        }
        path.moveTo(l, t)
        path.lineTo(r - c, t)
        path.lineTo(r, t + c)
        path.lineTo(r, btm)
        path.lineTo(l + c, btm)
        path.lineTo(l, btm - c)
        path.close()
    }

    override fun draw(canvas: Canvas) {
        val alpha = if (pressed) 0.72f else 1f
        fillPaint.color = fill
        fillPaint.alpha = (android.graphics.Color.alpha(fill) * alpha).toInt()
        if (android.graphics.Color.alpha(fill) > 0) canvas.drawPath(path, fillPaint)
        if (strokeWidth > 0f && android.graphics.Color.alpha(stroke) > 0) {
            strokePaint.color = stroke
            strokePaint.strokeWidth = strokeWidth
            canvas.drawPath(path, strokePaint)
        }
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

private fun applyAngled(view: View, context: Context, attrs: AttributeSet?): AngledDrawable {
    val a = context.obtainStyledAttributes(attrs, R.styleable.Angled)
    val d = view.resources.displayMetrics.density
    val bg = AngledDrawable(
        a.getColor(R.styleable.Angled_rgFill, 0),
        a.getColor(R.styleable.Angled_rgStroke, 0),
        a.getDimension(R.styleable.Angled_rgStrokeWidth, 1f * d),
        a.getDimension(R.styleable.Angled_rgCut, 0f),
        a.getBoolean(R.styleable.Angled_rgRound, false)
    )
    a.recycle()
    val pl = view.paddingLeft; val pt = view.paddingTop; val pr = view.paddingRight; val pb = view.paddingBottom
    view.background = bg
    view.setPadding(pl, pt, pr, pb)
    return bg
}

class AngledLinearLayout @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : LinearLayout(context, attrs, defStyle) {
    init { applyAngled(this, context, attrs) }
}

class AngledTextView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = android.R.attr.textViewStyle
) : AppCompatTextView(context, attrs, defStyle) {
    private val bg = applyAngled(this, context, attrs)
    fun setColors(fill: Int, stroke: Int, round: Boolean = true) {
        val p = intArrayOf(paddingLeft, paddingTop, paddingRight, paddingBottom)
        background = AngledDrawable(fill, stroke, 1f * resources.displayMetrics.density, 0f, round)
        setPadding(p[0], p[1], p[2], p[3])
    }
}

class AngledButton @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = androidx.appcompat.R.attr.buttonStyle
) : AppCompatButton(context, attrs, defStyle) {
    private val bg = applyAngled(this, context, attrs)
    override fun setPressed(pressed: Boolean) {
        super.setPressed(pressed)
        bg.pressed = pressed
    }
}

class AngledEditText @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = androidx.appcompat.R.attr.editTextStyle
) : AppCompatEditText(context, attrs, defStyle) {
    init { applyAngled(this, context, attrs) }
}
