package com.reelguard.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.TextView

/**
 * Builds the "time check" popup. It stays until you tap it; taps are ignored for the
 * first [LOCK_MS] so a stray swipe can't dismiss it before you've read it.
 */
object QuoteView {
    private const val LOCK_MS = 2000L

    fun create(context: Context, todayCount: Int, onDone: () -> Unit): View {
        val themed = ContextThemeWrapper(context, R.style.Theme_ReelGuard)
        val v = LayoutInflater.from(themed).inflate(R.layout.overlay_quote, null)
        val q = Quotes.random()

        v.findViewById<TextView>(R.id.quoteText).text = "\u201C${q.text}\u201D"
        v.findViewById<TextView>(R.id.quoteAuthor).text = "\u2014 ${q.author.uppercase()}"
        v.findViewById<TextView>(R.id.truthText).text = Quotes.truth()
        v.findViewById<TextView>(R.id.quoteCount).text = when {
            todayCount <= 1 -> "Caught one. Make today count."
            else -> "Block #$todayCount today. Your future self is watching."
        }

        val card = v.findViewById<View>(R.id.quoteCard)
        val hint = v.findViewById<AngledTextView>(R.id.tapHint)
        val accent = themed.getColor(R.color.accent1)

        v.alpha = 0f
        card.alpha = 0f
        card.translationY = 90f
        card.translationX = -30f
        v.animate().alpha(1f).setDuration(200).start()
        card.animate().alpha(1f).translationY(0f).translationX(0f)
            .setDuration(380).setInterpolator(DecelerateInterpolator(2f)).start()

        var armed = false
        v.setOnClickListener { if (armed) onDone() }
        Handler(Looper.getMainLooper()).postDelayed({
            armed = true
            hint.text = "TAP TO CONTINUE"
            hint.setTextColor(themed.getColor(R.color.bg0))
            hint.setColors(accent, accent)
        }, LOCK_MS)
        return v
    }
}
