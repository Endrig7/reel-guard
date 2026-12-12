package com.reelguard.app

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.TextView

/**
 * The "time check" popup. A tap anywhere, the CLOSE pill, the BACK button, the system
 * back key and turning the screen off all dismiss it immediately.
 */
object QuoteView {

    fun create(context: Context, todayCount: Int, onDone: () -> Unit): View {
        val themed = ContextThemeWrapper(context, R.style.Theme_ReelGuard)
        val v = LayoutInflater.from(themed).inflate(R.layout.overlay_quote, null)
        val q = Quotes.random()

        v.findViewById<TextView>(R.id.quoteText).text = "\u201C${q.text}\u201D"
        v.findViewById<TextView>(R.id.quoteAuthor).text = "\u2014 ${q.author.uppercase()}"
        v.findViewById<TextView>(R.id.truthText).text = Quotes.truth()
        v.findViewById<TextView>(R.id.purposeText).text = Quotes.purpose()
        v.findViewById<TextView>(R.id.quoteCount).text =
            if (todayCount <= 1) "BLOCK #1 TODAY" else "BLOCK #$todayCount TODAY"

        val card = v.findViewById<View>(R.id.quoteCard)
        v.alpha = 0f
        card.translationY = 40f
        v.animate().alpha(1f).setDuration(160).start()
        card.animate().translationY(0f).setDuration(300).setInterpolator(DecelerateInterpolator(2f)).start()

        val close = View.OnClickListener { onDone() }
        v.setOnClickListener(close)
        v.findViewById<View>(R.id.btnClose).setOnClickListener(close)
        v.findViewById<View>(R.id.btnBack).setOnClickListener(close)
        return v
    }
}
