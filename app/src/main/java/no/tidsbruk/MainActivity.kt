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
        const val EKSTRA_FEIL = "feil"
    }

    private lateinit var ui: Ui
    private lateinit var innhold: LinearLayout
    private lateinit var rulle: ScrollView
    private lateinit var faneLinje: LinearLayout
    private var venterPaaInstallasjon: NyVersjon? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        innhold = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(18), ui.dp(28), ui.dp(18), ui.dp(36))
        }
        rulle = ScrollView(this).apply {
            isFillViewport = true
            addView(innhold)
        }
        faneLinje = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(ui.farge(R.color.kort))
            setPadding(0, ui.dp(6), 0, ui.dp(8))
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(rulle, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(View(this@MainActivity).apply { setBackgroundColor(ui.farge(R.color.skille)) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1))
            addView(faneLinje)
        })
        visFeil(intent)
        if (intent?.getBooleanExtra(EKSTRA_OPPDATER, false) == true) seEtterOppdatering(manuelt = true)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent?.getBooleanExtra(EKSTRA_OPPDATER, false) == true) seEtterOppdatering(manuelt = true)
        visFeil(intent)
    }

    /** Viser en tydelig feilmelding hvis en oppdatering ble stoppet. */
    private fun visFeil(i: Intent?) {
        val feil = i?.getStringExtra(EKSTRA_FEIL) ?: return
        i.removeExtra(EKSTRA_FEIL)
        oppdateringFeilet(feil)
    }

    private fun oppdateringFeilet(feil: String) {
        AlertDialog.Builder(this)
            .setTitle("Oppdateringen ble stoppet")
            .setMessage("Android sa: «$feil».\n\nOfte er det Play Protect som stopper apper som bruker Tilgjengelighet. " +
                "Slå av «Skann apper med Play Protect» en liten stund, eller last ned den nye versjonen i nettleseren og installer den oppå.")
            .setPositiveButton("Last ned i nettleseren") { _, _ ->
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/dittverksted/Tidstyv/releases/latest")))
            }
            .setNegativeButton("Lukk", null)
            .show()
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

    /** Valgt fane: 0 = I dag, 1 = Statistikk, 2 = Innstillinger. */
    private var fane = 0

    private fun tegn() {
        innhold.removeAllViews()
        when (fane) {
            0 -> tegnIdag()
            1 -> tegnStatistikk()
            else -> tegnInnstillinger()
        }
        tegnFaner()
    }

    private fun tittel(s: String) = ui.tekst(s, 34f).apply {
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        setPadding(ui.dp(4), ui.dp(8), 0, ui.dp(8))
    }

    private fun tegnIdag() {
        val harBruk = Bruk.harTilgang(this)
        val vaktPaa = VaktTjeneste.erPaa(this)
        val bruk = if (harBruk) Bruk.idag(this) else null
        val grupper = Kategori.aktive(this)
        val aapninger = grupper.sumOf { Dagbok.aapninger(this, it) }

        // Toppen
        innhold.addView(ui.tekst("I dag", 34f).apply {
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(ui.dp(4), ui.dp(8), 0, ui.dp(8))
        })
        innhold.addView(ui.kort(toppmarg = 4).apply {
            addView(ui.tekst("Tid på tidstyver", 15f, farge = ui.farge(R.color.tekst2)))
            addView(ui.tekst(if (bruk != null) Historikk.timer(bruk.totaltMinutter()) else "–", 40f).apply {
                typeface = android.graphics.Typeface.DEFAULT_BOLD
            })
            addView(ui.tekst("åpnet $aapninger ${if (aapninger == 1) "gang" else "ganger"}", 15f, farge = ui.farge(R.color.tekst2)))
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

        // Kategorier
        innhold.addView(overskrift("Tidstyver"))
        for (k in grupper) innhold.addView(kategoriKort(k, bruk))
        innhold.addView(ui.knapp("Velg tidstyver", fylt = false) {
            startActivity(Intent(this, VelgActivity::class.java))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        })

    }

    private fun tegnStatistikk() {
        innhold.addView(tittel("Statistikk"))
        // Siste 7 dager
        try { Historikk.lagreIdag(this) } catch (e: Exception) { }
        val uke = Historikk.sisteUke(this)
        if (uke.dager.isNotEmpty()) {
            innhold.addView(ui.kort().apply {
                addView(ui.tekst("Siste 7 dager", 17f, fet = true))
                addView(ui.mellomrom(4))
                addView(ui.tekst(Historikk.rapportTekst(uke), 14f, farge = ui.farge(R.color.tekst2)))
            })
        }

        innhold.addView(overskrift("Kalender"))
        innhold.addView(kalenderKort())
        innhold.addView(overskrift("Hvorfor åpnet du?"))
        innhold.addView(grunnKort())
    }

    private fun tegnInnstillinger() {
        innhold.addView(tittel("Innstillinger"))
        // Innstillinger
        val t = { x: Tall -> Innstillinger.tall(this, x) }
        innhold.addView(overskrift("Regler"))
        innhold.addView(ui.tekst("Trykk på en regel for å endre tidene.", 13f, farge = ui.farge(R.color.tekst2)).apply {
            setPadding(ui.dp(4), 0, 0, ui.dp(8))
        })
        val slettet = Innstillinger.slettede(this)
        val rader = ArrayList<View>()
        if ("spoer" !in slettet) rader += bryter(
            "Spør meg når jeg åpner en tidstyv",
            "«Skal du gjøre noe fornuftig?» Samme økt hvis du er tilbake innen ${t(Tall.SAMME_OKT)} sek. " +
                "Trykker du «Lukk appen», er appen stengt like lenge.",
            Innstillinger.spoerVedAapning(this),
            listOf(Tall.SAMME_OKT), "spoer",
        ) { Innstillinger.settSpoerVedAapning(this, it); tegn() }
        if ("paaminn" !in slettet && Innstillinger.spoerVedAapning(this)) rader += bryter(
            "Påminnelse hvert ${t(Tall.PAAMINN_NEI)}. minutt",
            "Når jeg har svart nei",
            Innstillinger.paaminnVedNei(this),
            listOf(Tall.PAAMINN_NEI), "paaminn",
        ) { Innstillinger.settPaaminnVedNei(this, it) }
        if ("pustepause" !in slettet) rader += bryter(
            "Pustepause",
            "Du kan svare først etter ${t(Tall.PUSTEPAUSE)} sekunder. «Lukk appen» virker alltid. Gjelder alltid for spill.",
            Innstillinger.pustepause(this),
            listOf(Tall.PUSTEPAUSE), "pustepause",
        ) { Innstillinger.settPustepause(this, it) }
        if ("morgenfri" !in slettet) rader += bryter(
            "Morgenfri",
            "De første ${t(Tall.MORGENFRI)} min etter at du låser opp om morgenen: alltid spørsmål, " +
                "${t(Tall.STRENG_PAUSE)} sekunders pause og påminnelse hvert ${t(Tall.PAAMINN_NEI)}. minutt",
            Innstillinger.morgenfri(this),
            listOf(Tall.MORGENFRI, Tall.STRENG_PAUSE, Tall.PAAMINN_NEI), "morgenfri",
        ) { Innstillinger.settMorgenfri(this, it) }
        if ("grenser" !in slettet) rader += bryter(
            "Si fra om daglige grenser",
            "Ved ${t(Tall.SNART)} %, når grensen er nådd og hvert ${t(Tall.OVER_GRENSEN)}. min etter",
            Innstillinger.grenseVarsler(this),
            listOf(Tall.SNART, Tall.OVER_GRENSEN), "grenser",
        ) { Innstillinger.settGrenseVarsler(this, it) }
        if (rader.isNotEmpty()) innhold.addView(ui.kort(toppmarg = 0).apply {
            rader.forEachIndexed { i, r -> if (i > 0) addView(skille()); addView(r) }
        })
        innhold.addView(ui.tekst(
            if (slettet.isEmpty()) "Hold inne en innstilling i 2 sekunder for å slette den."
            else "Gjenopprett ${slettet.size} slettet${if (slettet.size == 1) "" else "e"} innstilling${if (slettet.size == 1) "" else "er"}",
            13f, farge = ui.farge(if (slettet.isEmpty()) R.color.tekst2 else R.color.aksent),
        ).apply {
            setPadding(ui.dp(16), ui.dp(8), 0, 0)
            if (slettet.isNotEmpty()) setOnClickListener { Innstillinger.gjenopprettAlle(this@MainActivity); tegn() }
        })

        innhold.addView(overskrift("Tidstyver"))
        innhold.addView(ui.kort(toppmarg = 0).apply {
            addView(ui.rad(
                ui.vekt(ui.tekst("Velg hvilke apper som er tidstyver", 17f)),
                ui.tekst("›", 22f, farge = ui.farge(R.color.tekst2)),
            ).apply { setOnClickListener { startActivity(Intent(this@MainActivity, VelgActivity::class.java)) } })
        })
        // Feilsøking: siste apper tjenesten så
        val logg = synchronized(VaktTjeneste.LOGG) { VaktTjeneste.LOGG.toList() }
        if (logg.isNotEmpty() && Innstillinger.visFeilsoking(this)) {
            innhold.addView(overskrift("Feilsøking"))
            innhold.addView(ui.kort(toppmarg = 0).apply {
                addView(ui.tekst("Siste apper Tidsbruk har sett (nyeste øverst):", 13f, farge = ui.farge(R.color.tekst2)))
                addView(ui.mellomrom(6))
                addView(ui.tekst(logg.take(15).joinToString("\n"), 12f).apply {
                    typeface = android.graphics.Typeface.MONOSPACE
                })
                if (Bruk.harTilgang(this@MainActivity)) {
                    val b = Bruk.idag(this@MainActivity)
                    addView(ui.mellomrom(12))
                    addView(ui.tekst("Tid i dag: Android-statistikk / Tidsbruks egen måling", 13f, farge = ui.farge(R.color.tekst2)))
                    addView(ui.mellomrom(6))
                    val linjer = Kategori.aktive(this@MainActivity).map { k ->
                        "${k.navn.take(12).padEnd(12)} ${(b.statistikk[k] ?: 0L) / 60_000} / ${(b.egenMaalt[k] ?: 0L) / 60_000} min"
                    }
                    addView(ui.tekst(linjer.joinToString("\n"), 12f).apply { typeface = android.graphics.Typeface.MONOSPACE })
                }
            })
        }

        // Versjon
        innhold.addView(ui.kort().apply {
            addView(ui.rad(
                ui.vekt(ui.tekst("Versjon 1.0.${Oppdatering.minVersjon(this@MainActivity)}", 15f, farge = ui.farge(R.color.tekst2))),
                ui.knapp("Se etter oppdatering", fylt = false) { seEtterOppdatering(manuelt = true) },
            ))
            val vis = Innstillinger.visFeilsoking(this@MainActivity)
            addView(ui.tekst(if (vis) "Skjul feilsøking" else "Vis feilsøking", 13f, farge = ui.farge(R.color.aksent)).apply {
                setPadding(0, ui.dp(12), 0, 0)
                setOnClickListener { Innstillinger.settVisFeilsoking(this@MainActivity, !vis); tegn() }
            })
        })
    }

    private fun tegnFaner() {
        faneLinje.removeAllViews()
        val faner = listOf(
            Triple("I dag", R.drawable.ic_fane_idag, 0),
            Triple("Statistikk", R.drawable.ic_fane_stat, 1),
            Triple("Innstillinger", R.drawable.ic_fane_innst, 2),
        )
        for ((navn, ikon, nr) in faner) {
            val farge = ui.farge(if (nr == fane) R.color.aksent else R.color.tekst2)
            faneLinje.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                addView(android.widget.ImageView(this@MainActivity).apply {
                    setImageResource(ikon)
                    setColorFilter(farge)
                }, LinearLayout.LayoutParams(ui.dp(26), ui.dp(26)))
                addView(ui.tekst(navn, 11f, farge = farge).apply { gravity = Gravity.CENTER })
                setOnClickListener {
                    if (fane != nr) { fane = nr; tegn(); rulle.scrollTo(0, 0) }
                }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    /** De siste 28 dagene: grønn = under alle grensene, rød = over en grense, grå = ingen data. */
    /** Hvilken måned kalenderen viser: 0 = denne, -1 = forrige osv. */
    private var kalenderMaaned = 0

    private fun kalenderKort(): View = ui.kort(toppmarg = 0).apply {
        val C = java.util.Calendar.getInstance()
        val idagC = java.util.Calendar.getInstance()
        C.set(java.util.Calendar.DAY_OF_MONTH, 1)
        C.add(java.util.Calendar.MONTH, kalenderMaaned)
        val maanedNavn = java.text.SimpleDateFormat("LLLL yyyy", java.util.Locale("nb", "NO")).format(C.time)
            .replaceFirstChar { it.uppercase() }
        val aar = C.get(java.util.Calendar.YEAR)
        val mnd = C.get(java.util.Calendar.MONTH)

        // Toppen: ‹  Desember 2026  ›
        val pil = { s: String, aktiv: Boolean, endring: Int ->
            ui.tekst(s, 22f, fet = true, farge = ui.farge(if (aktiv) R.color.aksent else R.color.spor)).apply {
                gravity = Gravity.CENTER
                setPadding(ui.dp(12), 0, ui.dp(12), 0)
                if (aktiv) setOnClickListener { kalenderMaaned += endring; tegn() }
            }
        }
        addView(ui.rad(
            pil("‹", kalenderMaaned > -11, -1),
            ui.vekt(ui.tekst(maanedNavn, 17f, fet = true).apply { gravity = Gravity.CENTER }),
            pil("›", kalenderMaaned < 0, 1),
        ))
        addView(ui.mellomrom(8))

        addView(LinearLayout(this@MainActivity).apply {
            listOf("man", "tir", "ons", "tor", "fre", "lør", "søn").forEach { d ->
                addView(ui.tekst(d, 12f, farge = ui.farge(R.color.tekst2)).apply { gravity = Gravity.CENTER },
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
        })

        // Mandag = 0 … søndag = 6
        val tomme = (C.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7
        val antallDager = C.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
        val fmt = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
        val idag = fmt.format(idagC.time)
        var antallOk = 0
        var antallOver = 0
        var rad: LinearLayout? = null
        val celler = ((tomme + antallDager + 6) / 7) * 7
        for (i in 0 until celler) {
            if (i % 7 == 0) {
                rad = LinearLayout(this@MainActivity).apply { setPadding(0, ui.dp(6), 0, 0) }
                addView(rad)
            }
            val dagNr = i - tomme + 1
            val holder = android.widget.FrameLayout(this@MainActivity)
            if (dagNr in 1..antallDager) {
                val c = java.util.Calendar.getInstance().apply { set(aar, mnd, dagNr) }
                val dato = fmt.format(c.time)
                val fremtid = dato > idag
                val dag = if (fremtid) null else Historikk.dag(this@MainActivity, dato)
                val (bak, tekstFarge) = when {
                    dag?.ok == true -> { antallOk++; ui.farge(R.color.gronn) to android.graphics.Color.WHITE }
                    dag?.ok == false -> { antallOver++; ui.farge(R.color.over) to android.graphics.Color.WHITE }
                    fremtid -> android.graphics.Color.TRANSPARENT to ui.farge(R.color.skille)
                    else -> android.graphics.Color.TRANSPARENT to ui.farge(R.color.tekst)
                }
                val celle = ui.tekst(dagNr.toString(), 14f, fet = dato == idag, farge = tekstFarge).apply {
                    gravity = Gravity.CENTER
                    background = android.graphics.drawable.GradientDrawable().apply {
                        shape = android.graphics.drawable.GradientDrawable.OVAL
                        setColor(bak)
                        if (dato == idag) setStroke(ui.dp(2), ui.farge(R.color.aksent))
                    }
                }
                holder.addView(celle, android.widget.FrameLayout.LayoutParams(ui.dp(34), ui.dp(34), Gravity.CENTER))
            }
            rad!!.addView(holder, LinearLayout.LayoutParams(0, ui.dp(38), 1f))
        }
        addView(ui.mellomrom(10))
        val del = if (kalenderMaaned == 0) "denne måneden" else "i ${maanedNavn.substringBefore(' ').lowercase()}"
        addView(ui.tekst("Grønn = under alle grensene ($antallOk dager), rød = over ($antallOver dager) $del. " +
            "Dagen i dag har blå ring og blir farget når den er over eller du låser opp neste gang.", 13f,
            farge = ui.farge(R.color.tekst2)))
    }

    /** Hvorfor du åpnet tidstyver (når du svarte nei), siste 7 dager. */
    private fun grunnKort(): View = ui.kort(toppmarg = 0).apply {
        val grunner = Historikk.grunnerSisteUke(this@MainActivity)
        val sum = grunner.values.sum()
        if (sum == 0) {
            addView(ui.tekst("Når du svarer nei, kan du velge hvorfor du åpnet appen. Mønstrene vises her.", 14f,
                farge = ui.farge(R.color.tekst2)))
            return@apply
        }
        addView(ui.tekst("Siste 7 dager, $sum svar", 13f, farge = ui.farge(R.color.tekst2)))
        for ((navn, antall) in grunner.entries.sortedByDescending { it.value }) {
            addView(ui.mellomrom(10))
            addView(ui.rad(ui.vekt(ui.tekst(navn, 16f)), ui.tekst("$antall", 16f, fet = true)))
            addView(ui.stolpe(antall.toFloat() / sum, ui.farge(R.color.aksent)))
        }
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
        noekkel: String? = null,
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
            if (noekkel != null) holdInne(this) { spoerOmSletting(tittel, noekkel) }
        }
    }

    /**
     * Kaller [handling] når viewet holdes inne i 2 sekunder. Vanlig trykk virker som før.
     * Etter et lite øyeblikk tar raden over berøringen, så listen ikke begynner å rulle.
     */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun holdInne(v: View, handling: () -> Unit) {
        var utlost = false
        var startX = 0f
        var startY = 0f
        val grense = ui.dp(20).toFloat()
        val ferdig = Runnable {
            utlost = true
            v.alpha = 1f
            v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            v.isPressed = false
            handling()
        }
        val holder = Runnable {
            // Brukeren holder fingeren i ro: hindre at listen ruller, og vis at noe skjer.
            v.parent?.requestDisallowInterceptTouchEvent(true)
            v.animate().alpha(0.5f).setDuration(1700).start()
        }
        fun avbryt() {
            v.removeCallbacks(ferdig)
            v.removeCallbacks(holder)
            v.animate().cancel()
            v.alpha = 1f
            v.isPressed = false
        }
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    utlost = false
                    startX = e.rawX; startY = e.rawY
                    v.isPressed = true
                    v.postDelayed(holder, 300)
                    v.postDelayed(ferdig, 2000)
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    if (!utlost && (Math.abs(e.rawX - startX) > grense || Math.abs(e.rawY - startY) > grense)) {
                        avbryt()
                        v.parent?.requestDisallowInterceptTouchEvent(false)
                    }
                }
                android.view.MotionEvent.ACTION_UP -> {
                    val varKort = !utlost && v.isPressed
                    avbryt()
                    if (varKort) v.performClick()
                }
                android.view.MotionEvent.ACTION_CANCEL -> avbryt()
            }
            true
        }
    }

    private fun spoerOmSletting(tittel: String, noekkel: String) {
        AlertDialog.Builder(this)
            .setTitle("Slette «$tittel»?")
            .setMessage("Regelen slås av og fjernes fra listen. Du kan få den tilbake med «Gjenopprett» under innstillingene.")
            .setPositiveButton("Slett") { _, _ ->
                when (noekkel) {
                    "spoer" -> Innstillinger.settSpoerVedAapning(this, false)
                    "paaminn" -> Innstillinger.settPaaminnVedNei(this, false)
                    "pustepause" -> Innstillinger.settPustepause(this, false)
                    "morgenfri" -> Innstillinger.settMorgenfri(this, false)
                    "grenser" -> Innstillinger.settGrenseVarsler(this, false)
                }
                Innstillinger.slett(this, noekkel)
                tegn()
            }
            .setNegativeButton("Avbryt", null)
            .show()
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
            if (feil != null) oppdateringFeilet(feil)
        }
    }
}
