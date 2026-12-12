package no.tidsbruk

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    companion object {
        const val EKSTRA_OPPDATER = "oppdater"
    }

    private lateinit var ui: Ui
    private lateinit var innhold: LinearLayout
    private var venterPaaInstallasjon: NyVersjon? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        innhold = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(18), ui.dp(28), ui.dp(18), ui.dp(36))
        }
        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(innhold)
        })
        if (intent?.getBooleanExtra(EKSTRA_OPPDATER, false) == true) seEtterOppdatering(manuelt = true)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent?.getBooleanExtra(EKSTRA_OPPDATER, false) == true) seEtterOppdatering(manuelt = true)
    }

    override fun onResume() {
        super.onResume()
        tegn()
        venterPaaInstallasjon?.let { ny ->
            if (Oppdatering.kanInstallere(this)) {
                venterPaaInstallasjon = null
                installer(ny)
            }
        }
        if (Oppdatering.boerSjekke(this)) seEtterOppdatering(manuelt = false)
    }

    // ---------------- Tegning ----------------

    private fun tegn() {
        innhold.removeAllViews()
        val harBruk = Bruk.harTilgang(this)
        val vaktPaa = VaktTjeneste.erPaa(this)
        val bruk = if (harBruk) Bruk.idag(this) else null
        val grupper = Kategori.aktive(this)
        val aapninger = grupper.sumOf { Dagbok.aapninger(this, it) }

        // Toppen
        innhold.addView(ui.tekst("TIDSBRUK", 13f, fet = true, farge = ui.farge(R.color.aksent)))
        innhold.addView(ui.mellomrom(6))
        innhold.addView(ui.tekst(if (bruk != null) "${bruk.totaltMinutter()} min" else "–", 44f, fet = true))
        innhold.addView(ui.tekst("på tidstyver i dag · åpnet $aapninger ${if (aapninger == 1) "gang" else "ganger"}", 15f, farge = ui.farge(R.color.tekst2)))
        innhold.addView(ui.mellomrom(8))

        // Oppsett
        if (!harBruk) {
            innhold.addView(oppsettKort(
                "Gi tilgang til bruksstatistikk",
                "Tidsbruk må kunne se hvor lenge appene er åpne. Finn Tidsbruk i listen og slå på «Tillat tilgang til bruk».",
                "Åpne innstillingen",
            ) { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) })
        }
        if (!vaktPaa) {
            innhold.addView(oppsettKort(
                "Slå på Tidsbruk under Tilgjengelighet",
                "Dette trengs for å spørre deg når du åpner en tidstyv. Gå til Installerte apper (eller Nedlastede apper), velg Tidsbruk og slå den på.\n\n" +
                    "Står det «Begrenset innstilling»? Trykk «Appinfo» under, så ⋮ øverst til høyre og «Tillat begrensede innstillinger». Prøv så igjen.",
                "Åpne Tilgjengelighet",
                andreKnapp = "Appinfo" to {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                },
            ) { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        }

        // Kategorier
        innhold.addView(overskrift("I dag"))
        for (k in grupper) innhold.addView(kategoriKort(k, bruk))
        innhold.addView(ui.knapp("Velg tidstyver", fylt = false) {
            startActivity(Intent(this, VelgActivity::class.java))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        })

        // Innstillinger
        innhold.addView(overskrift("Innstillinger"))
        innhold.addView(ui.kort(toppmarg = 0).apply {
            addView(bryter(
                "Spør meg når jeg åpner en tidstyv",
                "«Skal du gjøre noe fornuftig?»",
                Innstillinger.spoerVedAapning(this@MainActivity),
            ) { Innstillinger.settSpoerVedAapning(this@MainActivity, it); tegn() })
            if (Innstillinger.spoerVedAapning(this@MainActivity)) {
                addView(skille())
                addView(bryter(
                    "Påminnelse hvert 2. minutt",
                    "Når jeg har svart nei",
                    Innstillinger.paaminnVedNei(this@MainActivity),
                ) { Innstillinger.settPaaminnVedNei(this@MainActivity, it) })
            }
            addView(skille())
            addView(bryter(
                "Pustepause",
                "Du kan svare først etter 5 sekunder. «Lukk appen» virker alltid.",
                Innstillinger.pustepause(this@MainActivity),
            ) { Innstillinger.settPustepause(this@MainActivity, it) })
            addView(skille())
            addView(bryter(
                "Morgenfri",
                "De første 30 min etter at du låser opp om morgenen: alltid spørsmål, 15 sekunders pause og påminnelse hvert 2. minutt",
                Innstillinger.morgenfri(this@MainActivity),
            ) { Innstillinger.settMorgenfri(this@MainActivity, it) })
            addView(skille())
            addView(bryter(
                "Si fra om daglige grenser",
                "Ved 80 %, når grensen er nådd og hvert 10. min etter",
                Innstillinger.grenseVarsler(this@MainActivity),
            ) { Innstillinger.settGrenseVarsler(this@MainActivity, it) })
        })

        // Feilsøking: siste apper tjenesten så
        val logg = synchronized(VaktTjeneste.LOGG) { VaktTjeneste.LOGG.toList() }
        if (logg.isNotEmpty()) {
            innhold.addView(overskrift("Feilsøking"))
            innhold.addView(ui.kort(toppmarg = 0).apply {
                addView(ui.tekst("Siste apper Tidsbruk har sett (nyeste øverst):", 13f, farge = ui.farge(R.color.tekst2)))
                addView(ui.mellomrom(6))
                addView(ui.tekst(logg.take(15).joinToString("\n"), 12f).apply {
                    typeface = android.graphics.Typeface.MONOSPACE
                })
            })
        }

        // Versjon
        innhold.addView(ui.kort().apply {
            addView(ui.rad(
                ui.vekt(ui.tekst("Versjon 1.0.${Oppdatering.minVersjon(this@MainActivity)}", 15f, farge = ui.farge(R.color.tekst2))),
                ui.knapp("Se etter oppdatering", fylt = false) { seEtterOppdatering(manuelt = true) },
            ))
        })
    }

    private fun overskrift(s: String) = ui.tekst(s, 17f, fet = true).apply {
        setPadding(ui.dp(4), ui.dp(24), 0, ui.dp(8))
    }

    private fun skille() = View(this).apply {
        setBackgroundColor(ui.farge(R.color.spor))
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(1)).apply {
            topMargin = ui.dp(12); bottomMargin = ui.dp(12)
        }
    }

    private fun oppsettKort(
        tittel: String,
        tekst: String,
        knapp: String,
        andreKnapp: Pair<String, () -> Unit>? = null,
        klikk: () -> Unit,
    ) = ui.kort(farge = ui.farge(R.color.aksent_svak)).apply {
        addView(ui.tekst(tittel, 17f, fet = true))
        addView(ui.mellomrom(6))
        addView(ui.tekst(tekst, 14f))
        addView(ui.mellomrom(14))
        val hoved = ui.knapp(knapp) { klikk() }
        if (andreKnapp == null) addView(hoved)
        else addView(ui.rad(hoved, ui.mellomromBredde(10), ui.knapp(andreKnapp.first, fylt = false) { andreKnapp.second() }))
    }

    private fun bryter(tittel: String, under: String, paa: Boolean, endret: (Boolean) -> Unit): View {
        val tekster = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(ui.tekst(tittel, 16f))
            addView(ui.tekst(under, 13f, farge = ui.farge(R.color.tekst2)))
        }
        val bryter = Switch(this).apply {
            isChecked = paa
            setOnCheckedChangeListener { _, verdi -> endret(verdi) }
        }
        return ui.rad(ui.vekt(tekster), bryter).apply {
            setOnClickListener { bryter.toggle() }
        }
    }

    private fun kategoriKort(k: Kategori, bruk: DagensBruk?): View = ui.kort(toppmarg = 0).apply {
        (layoutParams as LinearLayout.LayoutParams).bottomMargin = ui.dp(10)
        val brukt = bruk?.minutter(k) ?: 0
        val grense = Innstillinger.grense(this@MainActivity, k)
        val farge = ui.statusFarge(brukt, grense)

        addView(ui.rad(
            ui.vekt(ui.tekst(k.navn, 18f, fet = true)),
            ui.tekst(if (grense > 0) "$brukt / $grense min" else "$brukt min", 16f, fet = true, farge = farge),
        ))
        addView(ui.stolpe(if (grense > 0) brukt.toFloat() / grense else 0f, farge))

        val n = Dagbok.aapninger(this@MainActivity, k)
        val apper = bruk?.perApp?.filter { Kategori.forPakke(this@MainActivity, it.key) == k }
            ?.entries?.sortedByDescending { it.value }?.take(3)
            ?.joinToString(", ") { "${Kategori.appNavn(this@MainActivity, it.key)} ${it.value / 60_000} min" }
        val linje = buildString {
            append("Åpnet $n ${if (n == 1) "gang" else "ganger"}")
            if (k == Kategori.SPILL && !apper.isNullOrEmpty()) append(" · ").append(apper)
        }
        addView(ui.tekst(linje, 13f, farge = ui.farge(R.color.tekst2)))
        addView(ui.mellomrom(8))

        addView(ui.rad(
            ui.vekt(ui.tekst(if (grense > 0) "Grense $grense min per dag" else "Ingen grense", 14f, farge = ui.farge(R.color.tekst2))),
            rundKnapp("−") { Innstillinger.settGrense(this@MainActivity, k, grense - 5); tegn() },
            ui.mellomromBredde(8),
            rundKnapp("+") { Innstillinger.settGrense(this@MainActivity, k, grense + 5); tegn() },
        ))
    }

    private fun rundKnapp(s: String, klikk: () -> Unit): TextView = ui.knapp(s, fylt = false, klikk = klikk).apply {
        textSize = 20f
        setPadding(0, 0, 0, 0)
        gravity = Gravity.CENTER
        minHeight = 0
        layoutParams = LinearLayout.LayoutParams(ui.dp(44), ui.dp(44))
    }

    // ---------------- Oppdatering ----------------

    private fun seEtterOppdatering(manuelt: Boolean) {
        Oppdatering.sjekk(this) { ny ->
            if (isFinishing) return@sjekk
            if (ny == null) {
                if (manuelt) Toast.makeText(this, "Du har nyeste versjon.", Toast.LENGTH_SHORT).show()
                return@sjekk
            }
            AlertDialog.Builder(this)
                .setTitle("Ny versjon tilgjengelig")
                .setMessage("${ny.navn} er klar. Vil du laste ned og installere den nå?" +
                    if (ny.notater.isNotBlank()) "\n\n${ny.notater}" else "")
                .setPositiveButton("Last ned og installer") { _, _ -> installer(ny) }
                .setNegativeButton("Ikke nå", null)
                .show()
        }
    }

    private fun installer(ny: NyVersjon) {
        if (!Oppdatering.kanInstallere(this)) {
            venterPaaInstallasjon = ny
            AlertDialog.Builder(this)
                .setTitle("Én gang: tillat oppdateringer")
                .setMessage("For at Tidsbruk skal kunne oppdatere seg selv, må du slå på «Tillat fra denne kilden» for Tidsbruk. Trykk tilbake når du er ferdig.")
                .setPositiveButton("Åpne innstillingen") { _, _ ->
                    if (Build.VERSION.SDK_INT >= 26) {
                        startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
                    }
                }
                .setNegativeButton("Avbryt") { _, _ -> venterPaaInstallasjon = null }
                .show()
            return
        }
        Toast.makeText(this, "Laster ned ${ny.navn} …", Toast.LENGTH_SHORT).show()
        Oppdatering.lastNedOgInstaller(this, ny) { feil ->
            if (feil != null) Toast.makeText(this, "Kunne ikke oppdatere: $feil", Toast.LENGTH_LONG).show()
        }
    }
}
