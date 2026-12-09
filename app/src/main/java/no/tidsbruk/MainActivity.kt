package no.tidsbruk

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {

    private val gronn = Color.parseColor("#2E7D6B")
    private val oransje = Color.parseColor("#E08A00")
    private val rod = Color.parseColor("#C62828")
    private lateinit var innhold: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        innhold = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(32))
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#F4F6F5"))
            addView(innhold)
        })
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        VaktService.start(this)
        tegn()
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun tekst(s: String, storrelse: Float = 15f, fet: Boolean = false, farge: Int = Color.parseColor("#1D2321")) =
        TextView(this).apply {
            text = s
            textSize = storrelse
            setTextColor(farge)
            if (fet) setTypeface(typeface, Typeface.BOLD)
        }

    private fun kort(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadius = dp(14).toFloat()
        }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(12) }
    }

    private fun knapp(s: String, klikk: () -> Unit) = Button(this).apply {
        text = s
        isAllCaps = false
        setOnClickListener { klikk() }
    }

    private fun tegn() {
        innhold.removeAllViews()
        innhold.addView(tekst("Tidsbruk", 28f, fet = true, farge = gronn))
        innhold.addView(tekst("Påminnelser om tiden du bruker på tidstyvene. Ingenting blir blokkert.", 14f, farge = Color.GRAY))

        if (!Bruk.harTilgang(this)) {
            innhold.addView(kort().apply {
                addView(tekst("Steg 1: Gi tilgang til bruksstatistikk", 17f, fet = true))
                addView(tekst("Tidsbruk må kunne se hvor lenge appene er åpne. Finn Tidsbruk i listen og slå på «Tillat tilgang til bruk».", 14f))
                addView(knapp("Åpne innstillingen") {
                    startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                })
            })
            return
        }

        val bruk = Bruk.idag(this)

        innhold.addView(kort().apply {
            addView(tekst("I dag", 14f, farge = Color.GRAY))
            addView(tekst("${bruk.totaltMinutter()} min på tidstyver", 24f, fet = true))
        })

        for (k in Kategori.values()) innhold.addView(kategoriKort(k, bruk))

        innhold.addView(kort().apply {
            addView(Switch(this@MainActivity).apply {
                text = "Påminnelse hver gang jeg åpner en tidstyv"
                textSize = 15f
                isChecked = Innstillinger.varsleVedAapning(this@MainActivity)
                setOnCheckedChangeListener { _, paa -> Innstillinger.settVarsleVedAapning(this@MainActivity, paa) }
            })
        })

        val pm = getSystemService(POWER_SERVICE) as PowerManager
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            innhold.addView(kort().apply {
                addView(tekst("Anbefalt: Unngå at telefonen stopper påminnelsene", 16f, fet = true))
                addView(tekst("Noen telefoner slår av apper i bakgrunnen for å spare batteri. Tillat at Tidsbruk kjører i bakgrunnen.", 14f))
                addView(knapp("Tillat i bakgrunnen") {
                    try {
                        startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
                    } catch (e: Exception) {
                        startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                    }
                })
            })
        }
    }

    private fun kategoriKort(k: Kategori, bruk: DagensBruk): View = kort().apply {
        val brukt = bruk.minutter(k)
        val grense = Innstillinger.grense(this@MainActivity, k)
        val farge = when {
            grense <= 0 -> Color.GRAY
            brukt >= grense -> rod
            brukt * 10 >= grense * 8 -> oransje
            else -> gronn
        }

        addView(LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(tekst(k.navn, 18f, fet = true).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(tekst(if (grense > 0) "$brukt / $grense min" else "$brukt min", 16f, fet = true, farge = farge))
        })

        addView(ProgressBar(this@MainActivity, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = if (grense > 0) grense else 1
            progress = if (grense > 0) brukt.coerceAtMost(grense) else 0
            progressTintList = android.content.res.ColorStateList.valueOf(farge)
        })

        val apper = bruk.perApp.filter { Kategori.forPakke(this@MainActivity, it.key) == k }
            .entries.sortedByDescending { it.value }
            .take(4)
            .joinToString(", ") { "${Kategori.appNavn(this@MainActivity, it.key)} ${it.value / 60_000} min" }
        if (apper.isNotEmpty()) addView(tekst(apper, 13f, farge = Color.GRAY))

        addView(LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(tekst(if (grense > 0) "Daglig grense: $grense min" else "Ingen grense", 14f).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(knapp("−5") {
                Innstillinger.settGrense(this@MainActivity, k, grense - 5); tegn()
            })
            addView(knapp("+5") {
                Innstillinger.settGrense(this@MainActivity, k, grense + 5); tegn()
            })
        })
    }
}
