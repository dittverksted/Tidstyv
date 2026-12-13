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
        innhold.addView(ui.tekst("Tidsbruk", 34f).apply {
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(ui.dp(4), ui.dp(8), 0, ui.dp(8))
        })
        innhold.addView(ui.kort(toppmarg = 4).apply {
            addView(ui.tekst("I dag", 15f, farge = ui.farge(R.color.tekst2)))
            addView(ui.tekst(if (bruk != null) Historikk.timer(bruk.totaltMinutter()) else "–", 40f).apply {
                typeface = android.graphics.Typeface.DEFAULT_BOLD
            })
            addView(ui.tekst("på tidstyver · åpnet $aapninger ${if (aapninger == 1) "gang" else "ganger"}", 15f, farge = ui.farge(R.color.tekst2)))
        })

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

        // Fokusøkt
        innhold.addView(ui.kort().apply {
            if (Innstillinger.erFokus(this@MainActivity)) {
                val igjen = ((Innstillinger.fokusSlutt(this@MainActivity) - System.currentTimeMillis()) / 60_000L + 1).coerceAtLeast(1)
                addView(ui.tekst("Fokusøkt pågår", 17f, fet = true))
                addView(ui.tekst("$igjen min igjen. Alle tidstyver har strenge regler så lenge.", 14f, farge = ui.farge(R.color.tekst2)))
                addView(ui.mellomrom(12))
                addView(ui.knapp("Avslutt fokusøkt", fylt = false) { Innstillinger.stoppFokus(this@MainActivity); tegn() })
            } else {
                val min = Innstillinger.tall(this@MainActivity, Tall.FOKUS)
                addView(ui.tekst("Fokusøkt", 17f, fet = true))
                addView(ui.tekst("I $min min får alle tidstyver strenge regler: alltid spørsmål, lang pustepause og påminnelser.", 14f, farge = ui.farge(R.color.tekst2)))
                addView(ui.mellomrom(12))
                addView(ui.rad(
                    ui.knapp("Start fokus i $min min") { Innstillinger.startFokus(this@MainActivity); tegn() },
                    ui.mellomromBredde(10),
                    ui.knapp("Endre tid", fylt = false) { endreTall(Tall.FOKUS) },
                ))
            }
        })

        // Siste 7 dager
        try { Historikk.lagreIdag(this) } catch (e: Exception) { }
        val uke = Historikk.sisteUke(this)
        if (uke.dager.size >= 2) {
            innhold.addView(ui.kort().apply {
                addView(ui.tekst("Siste 7 dager", 17f, fet = true))
                addView(ui.mellomrom(4))
                addView(ui.tekst(Historikk.rapportTekst(uke), 14f, farge = ui.farge(R.color.tekst2)))
            })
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
        val t = { x: Tall -> Innstillinger.tall(this, x) }
        innhold.addView(overskrift("Innstillinger"))
        innhold.addView(ui.tekst("Trykk på en regel for å endre tidene.", 13f, farge = ui.farge(R.color.tekst2)).apply {
            setPadding(ui.dp(4), 0, 0, ui.dp(8))
        })
        innhold.addView(ui.kort(toppmarg = 0).apply {
            addView(bryter(
                "Spør meg når jeg åpner en tidstyv",
                "«Skal du gjøre noe fornuftig?» Samme økt hvis du er tilbake innen ${t(Tall.SAMME_OKT)} sek. " +
                    "Trykker du «Lukk appen», er appen stengt like lenge.",
                Innstillinger.spoerVedAapning(this@MainActivity),
                listOf(Tall.SAMME_OKT),
            ) { Innstillinger.settSpoerVedAapning(this@MainActivity, it); tegn() })
            if (Innstillinger.spoerVedAapning(this@MainActivity)) {
                addView(skille())
                addView(bryter(
                    "Påminnelse hvert ${t(Tall.PAAMINN_NEI)}. minutt",
                    "Når jeg har svart nei",
                    Innstillinger.paaminnVedNei(this@MainActivity),
                    listOf(Tall.PAAMINN_NEI),
                ) { Innstillinger.settPaaminnVedNei(this@MainActivity, it) })
            }
            addView(skille())
            addView(bryter(
                "Pustepause",
                "Du kan svare først etter ${t(Tall.PUSTEPAUSE)} sekunder. «Lukk appen» virker alltid.",
                Innstillinger.pustepause(this@MainActivity),
                listOf(Tall.PUSTEPAUSE),
            ) { Innstillinger.settPustepause(this@MainActivity, it) })
            addView(skille())
            addView(bryter(
                "Morgenfri",
                "De første ${t(Tall.MORGENFRI)} min etter at du låser opp om morgenen: alltid spørsmål, " +
                    "${t(Tall.STRENG_PAUSE)} sekunders pause og påminnelse hvert ${t(Tall.PAAMINN_NEI)}. minutt",
                Innstillinger.morgenfri(this@MainActivity),
                listOf(Tall.MORGENFRI, Tall.STRENG_PAUSE, Tall.PAAMINN_NEI),
            ) { Innstillinger.settMorgenfri(this@MainActivity, it) })
            addView(skille())
            addView(bryter(
                "Si fra om daglige grenser",
                "Ved ${t(Tall.SNART)} %, når grensen er nådd og hvert ${t(Tall.OVER_GRENSEN)}. min etter",
                Innstillinger.grenseVarsler(this@MainActivity),
                listOf(Tall.SNART, Tall.OVER_GRENSEN),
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

    /** Seksjonsoverskrift i iOS-stil: små, grå versaler over en gruppe. */
    private fun overskrift(s: String) = ui.tekst(s.uppercase(), 13f, farge = ui.farge(R.color.tekst2)).apply {
        setPadding(ui.dp(16), ui.dp(28), 0, ui.dp(6))
    }

    private fun skille() = View(this).apply {
        setBackgroundColor(ui.farge(R.color.skille))
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1).apply {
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

    private fun bryter(
        tittel: String,
        under: String,
        paa: Boolean,
        tider: List<Tall> = emptyList(),
        endret: (Boolean) -> Unit,
    ): View {
        val tekster = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(ui.tekst(tittel, 17f))
            addView(ui.tekst(under, 13f, farge = ui.farge(R.color.tekst2)))
            if (tider.isNotEmpty()) addView(ui.tekst("Endre tid", 13f, fet = true, farge = ui.farge(R.color.aksent)).apply {
                setPadding(0, ui.dp(4), 0, 0)
            })
        }
        val bryter = Switch(this).apply {
            ui.iosBryter(this)
            isChecked = paa
            setOnCheckedChangeListener { _, verdi -> endret(verdi) }
        }
        return ui.rad(ui.vekt(tekster), bryter).apply {
            setOnClickListener { if (tider.isEmpty()) bryter.toggle() else endreTider(tider) }
        }
    }

    /** Velg hvilken tid som skal endres (om flere), og så verdien. */
    private fun endreTider(tider: List<Tall>) {
        if (tider.size == 1) return endreTall(tider[0])
        val navn = tider.map { "${it.tittel}: ${Innstillinger.tall(this, it)} ${it.enhet}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Hvilken tid vil du endre?")
            .setItems(navn) { _, i -> endreTall(tider[i]) }
            .show()
    }

    private fun endreTall(t: Tall) {
        val verdier = (t.min..t.maks step t.steg).toList()
        val velger = android.widget.NumberPicker(this).apply {
            minValue = 0
            maxValue = verdier.size - 1
            displayedValues = verdier.map { "$it ${t.enhet}" }.toTypedArray()
            value = verdier.indexOfFirst { it >= Innstillinger.tall(this@MainActivity, t) }.coerceAtLeast(0)
            wrapSelectorWheel = false
        }
        AlertDialog.Builder(this)
            .setTitle(t.tittel)
            .setView(velger)
            .setPositiveButton("Lagre") { _, _ -> Innstillinger.settTall(this, t, verdier[velger.value]); tegn() }
            .setNegativeButton("Avbryt", null)
            .show()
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
