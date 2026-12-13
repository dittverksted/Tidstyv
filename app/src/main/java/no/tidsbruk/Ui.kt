package no.tidsbruk

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** Små hjelpere for å bygge et rolig, avrundet grensesnitt uten eksterne biblioteker. */
class Ui(val ctx: Context) {
    fun dp(v: Int): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), ctx.resources.displayMetrics).toInt()
    fun farge(id: Int): Int = ctx.getColor(id)

    fun tekst(s: CharSequence, storrelse: Float = 15f, fet: Boolean = false, farge: Int = farge(R.color.tekst)) =
        TextView(ctx).apply {
            text = s
            textSize = storrelse
            setTextColor(farge)
            setLineSpacing(0f, 1.15f)
            typeface = if (fet) Typeface.create("sans-serif-medium", Typeface.NORMAL) else Typeface.DEFAULT
        }

    fun rund(farge: Int, radius: Int = 12) = GradientDrawable().apply {
        setColor(farge)
        cornerRadius = dp(radius).toFloat()
    }

    fun kort(farge: Int = farge(R.color.kort), toppmarg: Int = 12): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = rund(farge, 12)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(toppmarg) }
    }

    /** Pilleformet knapp. [fylt] = hovedknapp i aksentfarge. */
    fun knapp(s: String, fylt: Boolean = true, klikk: () -> Unit): TextView = TextView(ctx).apply {
        text = s
        textSize = 15f
        gravity = Gravity.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setPadding(dp(20), dp(12), dp(20), dp(12))
        minHeight = dp(48)
        val bak = if (fylt) farge(R.color.aksent) else farge(R.color.aksent_svak)
        setTextColor(if (fylt) farge(R.color.aksent_tekst) else farge(R.color.aksent))
        textSize = 17f
        background = RippleDrawable(ColorStateList.valueOf(Color.argb(50, 128, 128, 128)), rund(bak, 12), null)
        isClickable = true
        setOnClickListener { klikk() }
    }

    fun rad(vararg barn: View): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        barn.forEach { addView(it) }
    }

    fun vekt(v: View, vekt: Float = 1f, marg: Int = 0): View = v.apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, vekt).apply {
            marginStart = dp(marg); marginEnd = dp(marg)
        }
    }

    fun mellomrom(h: Int) = View(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(h))
    }

    /** Tynn, avrundet fremdriftsstolpe. */
    fun stolpe(andel: Float, farge: Int): View {
        val spor = LinearLayout(ctx).apply {
            background = rund(farge(R.color.spor), 4)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(8)).apply {
                topMargin = dp(10); bottomMargin = dp(4)
            }
            weightSum = 1f
        }
        val a = andel.coerceIn(0f, 1f)
        if (a > 0f) {
            spor.addView(View(ctx).apply {
                background = rund(farge, 4)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, a)
            })
        }
        return spor
    }

    fun statusFarge(brukt: Int, grense: Int): Int = when {
        grense <= 0 -> farge(R.color.tekst2)
        brukt >= grense -> farge(R.color.over)
        brukt * 10 >= grense * 8 -> farge(R.color.advarsel)
        else -> farge(R.color.gronn)
    }
}

fun Ui.mellomromBredde(b: Int) = View(ctx).apply {
    layoutParams = LinearLayout.LayoutParams(dp(b), 1)
}

/** iOS-lignende bryter: hvit knott, grønt spor når den er på. */
fun Ui.iosBryter(b: android.widget.Switch) {
    val paa = intArrayOf(android.R.attr.state_checked)
    val av = intArrayOf()
    b.thumbTintList = ColorStateList.valueOf(Color.WHITE)
    b.trackTintList = ColorStateList(arrayOf(paa, av), intArrayOf(farge(R.color.gronn), farge(R.color.spor)))
    b.trackTintMode = android.graphics.PorterDuff.Mode.SRC
}
