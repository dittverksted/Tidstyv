package no.tidsbruk

import android.app.Activity
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch

/** Liste over alle apper, der du slår av og på hvilke som skal regnes som tidstyver. */
class VelgActivity : Activity() {

    private class Rad(val pakke: String, val navn: String, val ikon: Drawable?, var valgt: Boolean, val auto: Kategori?)

    private lateinit var ui: Ui
    private lateinit var liste: LinearLayout
    private val rader = ArrayList<Pair<Rad, View>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        val innhold = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(18), ui.dp(28), ui.dp(18), ui.dp(36))
        }
        innhold.addView(ui.tekst("Velg tidstyver", 34f).apply { typeface = android.graphics.Typeface.DEFAULT_BOLD })
        innhold.addView(ui.mellomrom(4))
        innhold.addView(ui.tekst(
            "Slå på appene du vil bli spurt om. Facebook, Snapchat, VG, Chrome og spill er valgt automatisk. Apper du legger til selv, får hver sin grense.",
            14f, farge = ui.farge(R.color.tekst2),
        ))
        innhold.addView(ui.mellomrom(14))

        val sok = EditText(this).apply {
            hint = "Søk etter app"
            setSingleLine()
            textSize = 16f
            setTextColor(ui.farge(R.color.tekst))
            setHintTextColor(ui.farge(R.color.tekst2))
            background = ui.rund(ui.farge(R.color.aksent_svak), 10)
            setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(12))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) = filtrer(s?.toString() ?: "")
            })
        }
        innhold.addView(sok)

        liste = ui.kort().apply { setPadding(ui.dp(14), ui.dp(6), ui.dp(14), ui.dp(6)) }
        liste.addView(ui.tekst("Henter apper …", 15f, farge = ui.farge(R.color.tekst2)).apply {
            setPadding(0, ui.dp(12), 0, ui.dp(12))
        })
        innhold.addView(liste)

        setContentView(ScrollView(this).apply { addView(innhold) })

        Thread {
            val pm = packageManager
            val data = Kategori.startbareApper(this).map { p ->
                val info = try { pm.getApplicationInfo(p, 0) } catch (e: Exception) { null }
                Rad(
                    pakke = p,
                    navn = info?.let { pm.getApplicationLabel(it).toString() } ?: p,
                    ikon = info?.let { try { pm.getApplicationIcon(it) } catch (e: Exception) { null } },
                    valgt = Kategori.forPakke(this, p) != null,
                    auto = Kategori.automatisk(pm, p),
                )
            }.sortedWith(compareBy({ !it.valgt }, { it.navn.lowercase() }))
            runOnUiThread { if (!isFinishing) visListe(data) }
        }.start()
    }

    private fun visListe(data: List<Rad>) {
        liste.removeAllViews()
        rader.clear()
        for (r in data) {
            val v = radVisning(r)
            rader += r to v
            liste.addView(v)
        }
    }

    private fun radVisning(r: Rad): View {
        val ikon = ImageView(this).apply {
            setImageDrawable(r.ikon)
            layoutParams = LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)).apply { marginEnd = ui.dp(14) }
        }
        val tekster = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(ui.tekst(r.navn, 16f))
            val under = when {
                r.auto != null -> "${r.auto.navn} · automatisk"
                else -> "Egen grense"
            }
            addView(ui.tekst(under, 12f, farge = ui.farge(R.color.tekst2)))
        }
        val bryter = Switch(this).apply {
            ui.iosBryter(this)
            isChecked = r.valgt
            setOnCheckedChangeListener { _, paa ->
                r.valgt = paa
                Kategori.settValgt(this@VelgActivity, r.pakke, paa)
            }
        }
        return ui.rad(ikon, ui.vekt(tekster), bryter).apply {
            setPadding(0, ui.dp(10), 0, ui.dp(10))
            setOnClickListener { bryter.toggle() }
        }
    }

    private fun filtrer(tekst: String) {
        val t = tekst.trim().lowercase()
        for ((r, v) in rader) v.visibility = if (t.isEmpty() || r.navn.lowercase().contains(t)) View.VISIBLE else View.GONE
    }
}
