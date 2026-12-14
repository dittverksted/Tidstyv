package no.tidsbruk

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Ser hvilken app som kommer i forgrunnen. Når en tidstyv åpnes, spør den
 * "Skal du gjøre noe fornuftig?". Svarer du nei, kommer en påminnelse hvert 2. minutt.
 * Blokkerer aldri noe, og leser ikke innholdet på skjermen.
 */
class VaktTjeneste : AccessibilityService() {

    companion object {
        /** Kommer du tilbake til samme app innen denne tiden, regnes det som samme økt. */
        private const val SJEKK_MS = 10_000L
        private const val BANNER_VARIGHET_MS = 12_000L

        /** Gruppen som er åpen nå, og siden når (for egen tidtaking). */
        @Volatile var aktivGruppe: String? = null
        @Volatile var aktivStart = 0L

        /** Siste hendelser, til feilsøking i appen. */
        val LOGG = java.util.ArrayDeque<String>()

        fun erPaa(ctx: Context): Boolean {
            val paa = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            val meg = ComponentName(ctx, VaktTjeneste::class.java)
            return paa.split(':').any {
                it.equals(meg.flattenToString(), ignoreCase = true) || it.equals(meg.flattenToShortString(), ignoreCase = true)
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private lateinit var ui: Ui
    private val ignorer = HashSet<String>()

    private var naaPakke: String? = null
    private var naaKat: Kategori? = null
    private var sistPakke: String? = null
    private val hjemApper = HashSet<String>()
    /** Har brukeren vært innom hjemskjermen eller app-oversikten siden sist? Da er det en ny økt. */
    private var varHjemme = false
    /** Tidstyven som har et ubesvart spørsmål (f.eks. hvis et spill åpnet noe annet over det). */
    private var ventendeSporsmaal: String? = null
    private var svartIMorgenfri = false

    /** Morgenfri eller fokusøkt: strengere regler. */
    private fun erMorgenfri(): Boolean =
        (Innstillinger.morgenfri(this) && Dagbok.erMorgenfri(this)) || Innstillinger.erFokus(this)

    private fun strengTekst(): String? = when {
        Innstillinger.erFokus(this) -> {
            val min = ((Innstillinger.fokusSlutt(this) - System.currentTimeMillis()) / 60_000L + 1).coerceAtLeast(1)
            "Fokusøkt: $min min igjen."
        }
        Innstillinger.morgenfri(this) && Dagbok.erMorgenfri(this) ->
            "Morgenfri: de første ${Innstillinger.tall(this, Tall.MORGENFRI)} minuttene av dagen."
        else -> null
    }

    private fun ms(t: Tall): Long = Innstillinger.tall(this, t) * when (t.enhet) { "min" -> 60_000L; "sek" -> 1000L; else -> 1L }

    /** Appen du sist valgte «Lukk appen» i, og når. */
    private var lukketPakke: String? = null
    private var lukketTid = 0L
    private var forlotTid = 0L
    private var oktStart = 0L
    private var svarteNei = false
    private var sistPaaminnelse = 0L
    private var sistOverGrensen = 0L

    private var sporsmaal: View? = null
    private var banner: View? = null
    private val fjernBannerOppgave = Runnable { fjernBanner() }

    private val sjekkOppgave = object : Runnable {
        override fun run() {
            try { sjekk() } catch (e: Exception) { }
            if (naaPakke != null) handler.postDelayed(this, SJEKK_MS)
        }
    }

    private val skjermMottaker = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_OFF -> if (naaPakke != null) forlat()
                Intent.ACTION_USER_PRESENT -> handler.postDelayed({
                    Dagbok.registrerMorgen(this@VaktTjeneste)
                    try { Historikk.lagreIdag(this@VaktTjeneste) } catch (e: Exception) { }
                    if (Historikk.boerViseRapport(this@VaktTjeneste)) visRapport() else sjekkOppdatering()
                    val app = synligApp() ?: try {
                        if (Bruk.harTilgang(this@VaktTjeneste)) Bruk.idag(this@VaktTjeneste).forgrunn else null
                    } catch (e: Exception) { null }
                    logg("låst opp: ${app ?: "ukjent app"}")
                    app?.let { byttTil(it) }
                }, 700)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        ui = Ui(this)
        ignorer += listOf(
            packageName, "com.android.systemui", "android",
            // Små vinduer som spill og apper åpner over seg selv
            "com.google.android.gms", "com.google.android.play.games", "com.android.vending",
            "com.google.android.permissioncontroller", "com.android.permissioncontroller",
            "com.samsung.android.game.gametools", "com.samsung.android.game.gos",
        )
        try {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
                .forEach { hjemApper += it.activityInfo.packageName }
        } catch (e: Exception) { }
        hjemApper += "com.samsung.android.game.gamehome"
        try {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.enabledInputMethodList.forEach { ignorer += it.packageName }
        } catch (e: Exception) { }
        registerReceiver(skjermMottaker, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        })
    }

    override fun onDestroy() {
        try { unregisterReceiver(skjermMottaker) } catch (e: Exception) { }
        fjernSporsmaal()
        fjernBanner()
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e == null || e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pakke = e.packageName?.toString() ?: return
        // En tidstyv blir aldri ignorert, selv om den også har et tastatur (som Snapchat).
        if (pakke in ignorer && (pakke == packageName || Kategori.forPakke(this, pakke) == null)) {
            logg("$pakke (ignorert)"); return
        }
        val naa = naaPakke
        if (naa != null && pakke != naa && pakke !in hjemApper &&
            Kategori.forPakke(this, pakke) == null && Bruk.harTilgang(this)
        ) {
            // Et vindu fra en annen app (f.eks. en popup). Sjekk om tidstyven fortsatt er appen som er åpen.
            handler.removeCallbacks(bekreftForlat)
            ventendeBytte = pakke
            handler.postDelayed(bekreftForlat, 1000)
            logg("$pakke (sjekker)")
            return
        }
        handler.removeCallbacks(bekreftForlat)
        logg(pakke)
        byttTil(pakke)
    }

    private var ventendeBytte: String? = null
    private val bekreftForlat = Runnable {
        val ny = ventendeBytte ?: return@Runnable
        ventendeBytte = null
        // Vinduene på skjermen er sikrest: Android-statistikken ser ikke apper i en annen profil (som dobbel Snapchat).
        val forgrunn = synligApp() ?: try { Bruk.idag(this).forgrunn } catch (e: Exception) { null }
        if (forgrunn != null && forgrunn == naaPakke) {
            logg("$ny var bare en popup over ${Kategori.appNavn(this, forgrunn)}")
        } else {
            byttTil(forgrunn ?: ny)
        }
    }

    /** Appen som faktisk vises på skjermen nå, ut fra vinduene (virker også for apper i en annen profil). */
    private fun synligApp(): String? = try {
        val vinduer = windows
        val app = vinduer.firstOrNull { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION && it.isActive }
            ?: vinduer.firstOrNull { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused }
            ?: vinduer.firstOrNull { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }
        val pakke = app?.root?.packageName?.toString() ?: rootInActiveWindow?.packageName?.toString()
        pakke?.takeIf { it != packageName && it != "com.android.systemui" }
    } catch (e: Exception) { null }

    private fun logg(tekst: String) {
        val tid = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
        synchronized(LOGG) {
            LOGG.addFirst("$tid  $tekst")
            while (LOGG.size > 25) LOGG.removeLast()
        }
    }

    private fun byttTil(pakke: String) {
        val k = Kategori.forPakke(this, pakke)
        if (k == null) {
            if (pakke in hjemApper) varHjemme = true
            if (naaPakke != null) forlat()
            return
        }
        if (pakke == naaPakke) return
        if (naaPakke != null) forlat()

        val naa = System.currentTimeMillis()
        val sammeOkt = pakke == sistPakke && naa - forlotTid < ms(Tall.SAMME_OKT)
        val nyligLukket = pakke == lukketPakke && naa - lukketTid < ms(Tall.SAMME_OKT)
        varHjemme = false
        naaPakke = pakke
        naaKat = k
        aktivGruppe = k.id
        aktivStart = naa
        if (nyligLukket) {
            // Du valgte nettopp å lukke denne appen: husk valget til tiden er ute.
            oktStart = naa
            svarteNei = false
            sistPaaminnelse = naa
            svartIMorgenfri = false
            visNektet(pakke, k, lukketTid + ms(Tall.SAMME_OKT))
        } else if (sammeOkt && (ventendeSporsmaal == pakke || (erMorgenfri() && !svartIMorgenfri))) {
            visSporsmaal(pakke, k, Dagbok.aapninger(this, k))
        } else if (!sammeOkt) {
            oktStart = naa
            svarteNei = false
            sistPaaminnelse = naa
            svartIMorgenfri = false
            val gang = Dagbok.registrerAapning(this, k)
            if (Innstillinger.spoerVedAapning(this) || erMorgenfri()) visSporsmaal(pakke, k, gang)
        }
        handler.removeCallbacks(sjekkOppgave)
        handler.postDelayed(sjekkOppgave, SJEKK_MS)
    }

    private fun forlat() {
        aktivGruppe?.let { id ->
            val ms = System.currentTimeMillis() - aktivStart
            Dagbok.leggTilTid(this, id, ms)
            logg("${naaKat?.navn ?: id}: +${ms / 1000} sek")
        }
        aktivGruppe = null
        handler.post { try { Historikk.lagreIdag(this) } catch (e: Exception) { } }
        sistPakke = naaPakke
        forlotTid = System.currentTimeMillis()
        naaPakke = null
        naaKat = null
        handler.removeCallbacks(sjekkOppgave)
        fjernSporsmaal()
        fjernBanner()
    }

    // ---------- Spørsmålet ved åpning ----------

    private fun visSporsmaal(pakke: String, k: Kategori, gang: Int) {
        ventendeSporsmaal = pakke
        fjernSporsmaal()
        fjernBanner()

        val info = StringBuilder("$gang. gang du åpner ${k.navn} i dag")
        strengTekst()?.let { info.insert(0, "$it\n") }
        if (Bruk.harTilgang(this)) {
            val brukt = try { Bruk.idag(this).minutter(k) } catch (e: Exception) { 0 }
            val grense = Innstillinger.grense(this, k)
            info.append(if (grense > 0) "\nBrukt $brukt av $grense min" else "\nBrukt $brukt min")
        }

        if (k == Kategori.SPILL) return visSpillSporsmaal(pakke, info.toString())

        val kort = ui.kort(toppmarg = 0).apply {
            setPadding(ui.dp(24), ui.dp(24), ui.dp(24), ui.dp(20))
            addView(ui.tekst(Kategori.appNavn(this@VaktTjeneste, pakke).uppercase(), 13f, fet = true, farge = ui.farge(R.color.aksent)))
            addView(ui.mellomrom(6))
            addView(ui.tekst("Skal du gjøre noe fornuftig?", 24f, fet = true))
            addView(ui.mellomrom(8))
            addView(ui.tekst(info, 15f, farge = ui.farge(R.color.tekst2)))
            addView(ui.mellomrom(22))
            addView(ui.knapp("Ja, noe fornuftig") {
                svarteNei = erMorgenfri() // i morgenfri kommer påminnelsen uansett svar
                svartIMorgenfri = erMorgenfri()
                ventendeSporsmaal = null
                fjernSporsmaal()
            }.vent().fullBredde())
            addView(ui.mellomrom(10))
            addView(ui.knapp("Nei, bare tidsfordriv", fylt = false) {
                svarteNei = Innstillinger.paaminnVedNei(this@VaktTjeneste) || erMorgenfri()
                Dagbok.registrerNei(this@VaktTjeneste)
                svartIMorgenfri = erMorgenfri()
                sistPaaminnelse = System.currentTimeMillis()
                ventendeSporsmaal = null
                velgGrunn()
            }.vent().fullBredde())
            addView(ui.mellomrom(6))
            addView(ui.tekst("Lukk appen", 15f, fet = true, farge = ui.farge(R.color.tekst2)).apply {
                gravity = Gravity.CENTER
                setPadding(0, ui.dp(12), 0, ui.dp(4))
                setOnClickListener { lukkApp() }
            }.fullBredde())
        }

        visDekkende(kort)
    }

    /**
     * Viser et kort over hele skjermen. Appen under er skjult og kan ikke brukes
     * før man har trykket på en av knappene (tilbake-knappen gjør ingenting).
     */
    private fun visDekkende(kort: View) {
        fjernSporsmaal()
        fjernBanner()
        // iOS-lignende varsel: midtstilt tekst og litt rundere hjørner.
        if (kort is LinearLayout) {
            kort.background = ui.rund(ui.farge(R.color.kort), 14)
            for (i in 0 until kort.childCount) (kort.getChildAt(i) as? TextView)?.gravity = Gravity.CENTER_HORIZONTAL
        }
        val rot = object : FrameLayout(this) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK) return true
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            setBackgroundColor(ui.farge(R.color.bakgrunn))
            isClickable = true
            isFocusable = true
            isFocusableInTouchMode = true
            addView(kort, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER,
            ).apply { setMargins(ui.dp(28), 0, ui.dp(28), 0) })
        }
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE,
        )
        try {
            wm.addView(rot, p)
            rot.requestFocus()
            sporsmaal = rot
            if (erMorgenfri()) startPustepause(rot, Innstillinger.tall(this, Tall.STRENG_PAUSE))
            else if (Innstillinger.pustepause(this) || tvingPause) startPustepause(rot, Innstillinger.tall(this, Tall.PUSTEPAUSE))
        } catch (e: Exception) { }
    }

    /** Dekkende påminnelse mens man er i en tidstyv. */
    private fun visPaaminnelse(merke: String, tittel: String, tekst: String) {
        val kort = ui.kort(toppmarg = 0).apply {
            setPadding(ui.dp(24), ui.dp(24), ui.dp(24), ui.dp(20))
            addView(ui.tekst(merke.uppercase(), 13f, fet = true, farge = ui.farge(R.color.aksent)))
            addView(ui.mellomrom(6))
            addView(ui.tekst(tittel, 24f, fet = true))
            addView(ui.mellomrom(8))
            addView(ui.tekst(tekst, 15f, farge = ui.farge(R.color.tekst2)))
            addView(ui.mellomrom(22))
            addView(ui.knapp("Lukk appen") { lukkApp() }.fullBredde())
            addView(ui.mellomrom(10))
            addView(ui.knapp("Fortsett likevel", fylt = false) { fjernSporsmaal() }.vent().fullBredde())
        }
        visDekkende(kort)
    }

    private fun fjernSporsmaal() {
        sporsmaal?.let { try { wm.removeView(it) } catch (e: Exception) { } }
        sporsmaal = null
    }

    // ---------- Små påminnelser øverst på skjermen ----------

    private fun visBanner(
        tittel: String,
        tekst: String,
        hovedKnapp: String = "Lukk appen",
        hovedHandling: () -> Unit = { lukkApp() },
        andreKnapp: String = "Fortsett",
    ) {
        if (sporsmaal != null) return
        fjernBanner()
        val kort = ui.kort(toppmarg = 0).apply {
            elevation = ui.dp(8).toFloat()
            addView(ui.tekst(tittel, 17f, fet = true))
            addView(ui.mellomrom(4))
            addView(ui.tekst(tekst, 14f, farge = ui.farge(R.color.tekst2)))
            addView(ui.mellomrom(12))
            addView(ui.rad(
                ui.vekt(ui.knapp(hovedKnapp) { hovedHandling() }, marg = 0),
                ui.mellomromBredde(10),
                ui.vekt(ui.knapp(andreKnapp, fylt = false) { fjernBanner() }, marg = 0),
            ))
        }
        val rot = FrameLayout(this).apply {
            setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12))
            addView(kort)
        }
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP
            y = ui.dp(28)
        }
        try {
            wm.addView(rot, p)
            banner = rot
            handler.postDelayed(fjernBannerOppgave, BANNER_VARIGHET_MS)
        } catch (e: Exception) { }
    }

    private fun fjernBanner() {
        handler.removeCallbacks(fjernBannerOppgave)
        banner?.let { try { wm.removeView(it) } catch (e: Exception) { } }
        banner = null
    }

    private fun lukkApp() {
        ventendeSporsmaal = null
        (naaPakke ?: sistPakke)?.let { p ->
            val naa = System.currentTimeMillis()
            // Trykker du «Lukk appen» på nektet-skjermen, forlenges ikke tiden.
            if (p != lukketPakke || naa - lukketTid >= ms(Tall.SAMME_OKT)) {
                lukketPakke = p
                lukketTid = naa
            }
        }
        if (naaPakke != null) forlat()
        sistPakke = null // åpner du appen igjen, blir du spurt på nytt
        fjernSporsmaal()
        fjernBanner()
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    /** Spill er alltid tidsfordriv: ingen ja/nei, men tid til å bestemme seg (pustepausen gjelder alltid). */
    private fun visSpillSporsmaal(pakke: String, info: String) {
        val kort = ui.kort(toppmarg = 0).apply {
            setPadding(ui.dp(24), ui.dp(24), ui.dp(24), ui.dp(20))
            addView(ui.tekst(Kategori.appNavn(this@VaktTjeneste, pakke).uppercase(), 13f, fet = true, farge = ui.farge(R.color.aksent)))
            addView(ui.mellomrom(6))
            addView(ui.tekst("Vil du spille nå?", 24f, fet = true))
            addView(ui.mellomrom(8))
            addView(ui.tekst("Spill er alltid tidsfordriv. Ta et øyeblikk og bestem deg.\n\n$info", 15f, farge = ui.farge(R.color.tekst2)))
            addView(ui.mellomrom(22))
            addView(ui.knapp("Lukk spillet") { lukkApp() }.fullBredde())
            addView(ui.mellomrom(10))
            addView(ui.knapp("Spill likevel", fylt = false) {
                svarteNei = Innstillinger.paaminnVedNei(this@VaktTjeneste) || erMorgenfri()
                Dagbok.registrerNei(this@VaktTjeneste)
                svartIMorgenfri = erMorgenfri()
                sistPaaminnelse = System.currentTimeMillis()
                ventendeSporsmaal = null
                velgGrunn()
            }.vent().fullBredde())
        }
        tvingPause = true
        visDekkende(kort)
        tvingPause = false
    }

    private var tvingPause = false

    /** Etter nei: hvorfor åpnet du appen? Lagres for mønstrene under Statistikk. */
    private fun velgGrunn() {
        val grunner = listOf("Kjedsomhet", "Vane", "Varsel", "Nyttig")
        val kort = ui.kort(toppmarg = 0).apply {
            setPadding(ui.dp(24), ui.dp(24), ui.dp(24), ui.dp(20))
            addView(ui.tekst("Hvorfor åpnet du?", 24f, fet = true))
            addView(ui.mellomrom(8))
            addView(ui.tekst("Svaret ditt hjelper deg å se mønstre under Statistikk.", 15f, farge = ui.farge(R.color.tekst2)))
            addView(ui.mellomrom(18))
            grunner.forEachIndexed { i, g ->
                if (i > 0) addView(ui.mellomrom(8))
                addView(ui.knapp(g, fylt = false) {
                    Dagbok.registrerGrunn(this@VaktTjeneste, g)
                    handler.post { try { Historikk.lagreIdag(this@VaktTjeneste) } catch (e: Exception) { } }
                    fjernSporsmaal()
                }.fullBredde())
            }
            addView(ui.mellomrom(6))
            addView(ui.tekst("Hopp over", 15f, fet = true, farge = ui.farge(R.color.tekst2)).apply {
                gravity = Gravity.CENTER
                setPadding(0, ui.dp(12), 0, ui.dp(4))
                setOnClickListener { fjernSporsmaal() }
            }.fullBredde())
        }
        visDekkende(kort)
    }

    // ---------- Nektet etter «Lukk appen» ----------

    private fun visNektet(pakke: String, k: Kategori, aapnesKl: Long) {
        val navn = Kategori.appNavn(this, pakke)
        val nedtelling = ui.tekst("", 15f, farge = ui.farge(R.color.tekst2))
        val kort = ui.kort(toppmarg = 0).apply {
            setPadding(ui.dp(24), ui.dp(24), ui.dp(24), ui.dp(20))
            addView(ui.tekst(navn.uppercase(), 13f, fet = true, farge = ui.farge(R.color.aksent)))
            addView(ui.mellomrom(6))
            addView(ui.tekst("Du valgte nettopp å lukke $navn", 24f, fet = true))
            addView(ui.mellomrom(8))
            addView(nedtelling)
            addView(ui.mellomrom(22))
            addView(ui.knapp("Lukk appen") { lukkApp() }.fullBredde())
        }
        visDekkende(kort)
        val rot = sporsmaal ?: return
        val tikk = object : Runnable {
            override fun run() {
                if (sporsmaal !== rot) return
                val igjen = ((aapnesKl - System.currentTimeMillis() + 999) / 1000).toInt()
                if (igjen <= 0) {
                    lukketPakke = null
                    visSporsmaal(pakke, k, Dagbok.registrerAapning(this@VaktTjeneste, k))
                    return
                }
                nedtelling.text = "Valget ditt gjelder i $igjen sekunder til. Deretter kan du velge på nytt."
                handler.postDelayed(this, 1000)
            }
        }
        tikk.run()
    }

    // ---------- Ukesrapport ----------

    private fun visRapport() {
        if (naaPakke != null) return
        val uke = Historikk.sisteUke(this)
        if (uke.dager.isEmpty()) return
        Historikk.merkRapportVist(this)
        val kort = ui.kort(toppmarg = 0).apply {
            setPadding(ui.dp(24), ui.dp(24), ui.dp(24), ui.dp(20))
            addView(ui.tekst("UKESRAPPORT", 13f, fet = true, farge = ui.farge(R.color.aksent)))
            addView(ui.mellomrom(6))
            addView(ui.tekst(Historikk.timer(uke.minutter), 34f, fet = true))
            addView(ui.mellomrom(8))
            addView(ui.tekst(Historikk.rapportTekst(uke), 15f, farge = ui.farge(R.color.tekst2)))
            addView(ui.mellomrom(22))
            addView(ui.knapp("Ferdig") { fjernSporsmaal() }.fullBredde())
        }
        visDekkende(kort)
    }

    // ---------- Ny versjon ----------

    private fun sjekkOppdatering() {
        if (!Oppdatering.boerSjekke(this)) return
        Oppdatering.sjekk(this) { ny ->
            if (ny != null && naaPakke == null) {
                visBanner(
                    "Ny versjon av Tidsbruk",
                    "${ny.navn} er klar. Vil du laste den ned og installere den?",
                    hovedKnapp = "Oppdater",
                    hovedHandling = {
                        fjernBanner()
                        startActivity(Intent(this, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            .putExtra(MainActivity.EKSTRA_OPPDATER, true))
                    },
                    andreKnapp = "Ikke nå",
                )
            }
        }
    }

    // ---------- Jevnlig sjekk mens en tidstyv er åpen ----------

    private fun sjekk() {
        val k = naaKat ?: return
        // Selvretting: har vi gått glipp av at du forlot appen?
        val synlig = synligApp()
        if (synlig != null && synlig != naaPakke && (synlig !in ignorer || Kategori.forPakke(this, synlig) != null) &&
            Kategori.forPakke(this, synlig) != naaKat
        ) {
            logg("${Kategori.appNavn(this, synlig)} vises nå (rettet)")
            byttTil(synlig)
            return
        }
        val naa = System.currentTimeMillis()

        if (svarteNei && (Innstillinger.paaminnVedNei(this) || erMorgenfri()) && naa - sistPaaminnelse >= ms(Tall.PAAMINN_NEI) && sporsmaal == null) {
            val min = ((naa - oktStart) / 60_000L).coerceAtLeast(1)
            if (k == Kategori.SPILL) visPaaminnelse(k.navn, "Du har spilt i $min min", "Er det på tide å legge bort telefonen?")
            else visPaaminnelse(k.navn, "$min min på ${k.navn} nå", "Du sa at dette bare var tidsfordriv. Er det på tide å legge bort telefonen?")
            sistPaaminnelse = naa
            return
        }

        if (sporsmaal != null || !Innstillinger.grenseVarsler(this) || !Bruk.harTilgang(this)) return
        val grense = Innstillinger.grense(this, k)
        if (grense <= 0) return
        val brukt = Bruk.idag(this).minutter(k)
        when {
            brukt >= grense && !Dagbok.flagg(this, "naadd_${k.id}") -> {
                Dagbok.settFlagg(this, "naadd_${k.id}")
                sistOverGrensen = naa
                visPaaminnelse(k.navn, "Dagens grense er nådd", "Du har brukt $brukt av $grense min i dag.")
            }
            brukt >= grense && naa - sistOverGrensen >= ms(Tall.OVER_GRENSEN) -> {
                sistOverGrensen = naa
                visPaaminnelse(k.navn, "Fortsatt på ${k.navn}", "$brukt min i dag, ${brukt - grense} min over grensen din på $grense min.")
            }
            brukt < grense && brukt * 100 >= grense * Innstillinger.tall(this, Tall.SNART) && !Dagbok.flagg(this, "snart_${k.id}") -> {
                Dagbok.settFlagg(this, "snart_${k.id}")
                visPaaminnelse(k.navn, "Snart brukt opp", "$brukt av $grense min brukt i dag. ${grense - brukt} min igjen.")
            }
        }
    }

    /** Merker en knapp som skal vente under pustepausen. */
    private fun <T : View> T.vent(): T = apply { tag = "vent" }

    private fun ventKnapper(v: View, ut: MutableList<TextView>) {
        if (v is TextView && v.tag == "vent") ut += v
        if (v is ViewGroup) for (i in 0 until v.childCount) ventKnapper(v.getChildAt(i), ut)
    }

    /** Knappene merket med vent() er grået ut og teller ned før de kan trykkes. */
    private fun startPustepause(rot: View, sekunder: Int) {
        val knapper = ArrayList<TextView>()
        ventKnapper(rot, knapper)
        val tekster = knapper.map { it.text }
        knapper.forEach { it.isEnabled = false; it.alpha = 0.45f }
        var igjen = sekunder
        val tikk = object : Runnable {
            override fun run() {
                if (sporsmaal !== rot) return
                if (igjen <= 0) {
                    knapper.forEachIndexed { i, k -> k.text = tekster[i]; k.isEnabled = true; k.alpha = 1f }
                    return
                }
                knapper.forEachIndexed { i, k -> k.text = "${tekster[i]} ($igjen)" }
                igjen--
                handler.postDelayed(this, 1000)
            }
        }
        tikk.run()
    }

    private fun <T : View> T.fullBredde(): T = apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
    }
}
