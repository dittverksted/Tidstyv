package no.tidsbruk

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build

/**
 * En gruppe tidstyver med felles daglig grense. De fem innebygde gruppene finnes automatisk;
 * apper du legger til selv som ikke passer i noen av dem, får hver sin egen gruppe.
 */
data class Kategori(val id: String, val navn: String, val standardMinutter: Int) {

    companion object {
        val FACEBOOK = Kategori("facebook", "Facebook", 20)
        val SNAPCHAT = Kategori("snapchat", "Snapchat", 30)
        val VG = Kategori("vg", "VG", 15)
        val CHROME = Kategori("chrome", "Chrome", 30)
        val SPILL = Kategori("spill", "Spill", 30)
        val INNEBYGDE = listOf(FACEBOOK, SNAPCHAT, VG, CHROME, SPILL)

        private val faste = mapOf(
            "com.facebook.katana" to FACEBOOK,
            "com.facebook.lite" to FACEBOOK,
            "com.snapchat.android" to SNAPCHAT,
            "com.android.chrome" to CHROME,
            "com.chrome.beta" to CHROME,
            "com.chrome.dev" to CHROME,
        )

        private val buffer = HashMap<String, Kategori?>()

        private fun valg(ctx: Context) = ctx.getSharedPreferences("tidstyver", Context.MODE_PRIVATE)
        private fun lagtTil(ctx: Context): Set<String> = valg(ctx).getStringSet("lagt_til", emptySet()) ?: emptySet()
        private fun fjernet(ctx: Context): Set<String> = valg(ctx).getStringSet("fjernet", emptySet()) ?: emptySet()

        /** Finner hvilken gruppe en app hører til, eller null om den ikke er en tidstyv. */
        fun forPakke(ctx: Context, pakke: String): Kategori? {
            synchronized(buffer) {
                if (buffer.containsKey(pakke)) return buffer[pakke]
            }
            val svar = when {
                pakke == ctx.packageName -> null
                pakke in fjernet(ctx) -> null
                else -> automatisk(ctx.packageManager, pakke)
                    ?: if (pakke in lagtTil(ctx)) Kategori("app:$pakke", appNavn(ctx, pakke), 30) else null
            }
            synchronized(buffer) { buffer[pakke] = svar }
            return svar
        }

        /** Gruppen appen ville fått automatisk, uten dine egne valg. */
        fun automatisk(pm: PackageManager, pakke: String): Kategori? {
            faste[pakke]?.let { return it }
            if (pakke.startsWith("no.vg.") || pakke == "no.vg") return VG
            val info = try {
                pm.getApplicationInfo(pakke, 0)
            } catch (e: PackageManager.NameNotFoundException) {
                return null
            }
            val navn = try { pm.getApplicationLabel(info).toString().trim() } catch (e: Exception) { "" }
            if (navn.equals("VG", ignoreCase = true) || navn.equals("VG+", ignoreCase = true)) return VG
            @Suppress("DEPRECATION")
            val erSpill = (Build.VERSION.SDK_INT >= 26 && info.category == ApplicationInfo.CATEGORY_GAME) ||
                (info.flags and ApplicationInfo.FLAG_IS_GAME) != 0
            return if (erSpill) SPILL else null
        }

        /** Finner gruppen ut fra id-en. */
        fun fraId(ctx: Context, id: String): Kategori? =
            INNEBYGDE.firstOrNull { it.id == id }
                ?: if (id.startsWith("app:")) forPakke(ctx, id.removePrefix("app:")) else null

        /** Gjør en app til tidstyv, eller fjerner den. */
        fun settValgt(ctx: Context, pakke: String, valgt: Boolean) {
            val auto = automatisk(ctx.packageManager, pakke) != null
            val til = lagtTil(ctx).toMutableSet()
            val fra = fjernet(ctx).toMutableSet()
            if (valgt) { fra.remove(pakke); if (!auto) til.add(pakke) }
            else { til.remove(pakke); if (auto) fra.add(pakke) }
            valg(ctx).edit().putStringSet("lagt_til", til).putStringSet("fjernet", fra).apply()
            synchronized(buffer) { buffer.clear() }
        }

        /** Alle apper som kan startes fra appskuffen, utenom Tidsbruk selv. */
        fun startbareApper(ctx: Context): List<String> {
            val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            @Suppress("DEPRECATION")
            return ctx.packageManager.queryIntentActivities(i, 0)
                .map { it.activityInfo.packageName }
                .filter { it != ctx.packageName }
                .distinct()
        }

        /** Gruppene som har minst én installert app, innebygde først. */
        fun aktive(ctx: Context): List<Kategori> {
            val grupper = startbareApper(ctx).mapNotNull { forPakke(ctx, it) }.toSet()
            return INNEBYGDE.filter { it in grupper } +
                grupper.filter { it !in INNEBYGDE }.sortedBy { it.navn.lowercase() }
        }

        fun appNavn(ctx: Context, pakke: String): String = try {
            val pm = ctx.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pakke, 0)).toString()
        } catch (e: Exception) {
            pakke
        }
    }
}

/** Alle tider og tall i reglene, som kan endres i appen. */
enum class Tall(val noekkel: String, val standard: Int, val min: Int, val maks: Int, val steg: Int, val enhet: String, val tittel: String) {
    SAMME_OKT("t_samme_okt", 10, 0, 120, 5, "sek", "Samme økt hvis du er tilbake innen"),
    PAAMINN_NEI("t_paaminn_nei", 2, 1, 30, 1, "min", "Påminnelse etter nei-svar, hvert"),
    PUSTEPAUSE("t_pustepause", 5, 1, 30, 1, "sek", "Pustepause"),
    MORGENFRI("t_morgenfri", 30, 5, 180, 5, "min", "Lengde på morgenfri"),
    STRENG_PAUSE("t_streng_pause", 15, 1, 60, 1, "sek", "Pustepause i morgenfri og fokusøkt"),
    FOKUS("t_fokus", 25, 5, 240, 5, "min", "Lengde på fokusøkt"),
    SNART("t_snart", 80, 50, 95, 5, "%", "Varsel når du har brukt"),
    OVER_GRENSEN("t_over_grensen", 10, 1, 60, 1, "min", "Påminnelse over grensen, hvert"),
}

/** Lagrede innstillinger. */
object Innstillinger {
    /** Innstillinger brukeren har slettet fra listen (holdt inne i 2 sekunder). */
    fun slettede(ctx: Context): Set<String> = prefs(ctx).getStringSet("slettet", emptySet()) ?: emptySet()
    fun slett(ctx: Context, noekkel: String) =
        prefs(ctx).edit().putStringSet("slettet", slettede(ctx) + noekkel).apply()
    fun gjenopprettAlle(ctx: Context) = prefs(ctx).edit().putStringSet("slettet", emptySet()).apply()

    fun visFeilsoking(ctx: Context): Boolean = prefs(ctx).getBoolean("vis_feilsoking", false)
    fun settVisFeilsoking(ctx: Context, paa: Boolean) = prefs(ctx).edit().putBoolean("vis_feilsoking", paa).apply()

    fun tall(ctx: Context, t: Tall): Int = prefs(ctx).getInt(t.noekkel, t.standard)
    fun settTall(ctx: Context, t: Tall, verdi: Int) = prefs(ctx).edit().putInt(t.noekkel, verdi.coerceIn(t.min, t.maks)).apply()

    /** Når en fokusøkt slutter (0 = ingen). */
    fun fokusSlutt(ctx: Context): Long = prefs(ctx).getLong("fokus_slutt", 0L)
    fun startFokus(ctx: Context) = prefs(ctx).edit()
        .putLong("fokus_slutt", System.currentTimeMillis() + tall(ctx, Tall.FOKUS) * 60_000L).apply()
    fun stoppFokus(ctx: Context) = prefs(ctx).edit().putLong("fokus_slutt", 0L).apply()
    fun erFokus(ctx: Context): Boolean = System.currentTimeMillis() < fokusSlutt(ctx)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("innstillinger", Context.MODE_PRIVATE)

    fun grense(ctx: Context, k: Kategori): Int = prefs(ctx).getInt("grense_${k.id}", k.standardMinutter)

    fun settGrense(ctx: Context, k: Kategori, minutter: Int) {
        prefs(ctx).edit().putInt("grense_${k.id}", minutter.coerceIn(0, 600)).apply()
    }

    /** Spør "Skal du gjøre noe fornuftig?" når en tidstyv åpnes. */
    fun spoerVedAapning(ctx: Context): Boolean = prefs(ctx).getBoolean("spoer_aapning", true)
    fun settSpoerVedAapning(ctx: Context, paa: Boolean) = prefs(ctx).edit().putBoolean("spoer_aapning", paa).apply()

    /** Påminnelse hvert 2. minutt etter at man har svart nei. */
    fun paaminnVedNei(ctx: Context): Boolean = prefs(ctx).getBoolean("paaminn_nei", true)
    fun settPaaminnVedNei(ctx: Context, paa: Boolean) = prefs(ctx).edit().putBoolean("paaminn_nei", paa).apply()

    /** Knappene på spørsmålsskjermen blir aktive først etter noen sekunder. */
    fun pustepause(ctx: Context): Boolean = prefs(ctx).getBoolean("pustepause", true)
    fun settPustepause(ctx: Context, paa: Boolean) = prefs(ctx).edit().putBoolean("pustepause", paa).apply()

    /** Strengere de første 30 minuttene etter første opplåsing om morgenen. */
    fun morgenfri(ctx: Context): Boolean = prefs(ctx).getBoolean("morgenfri", true)
    fun settMorgenfri(ctx: Context, paa: Boolean) = prefs(ctx).edit().putBoolean("morgenfri", paa).apply()

    /** Si fra ved 80 % av grensen og når grensen er nådd. */
    fun grenseVarsler(ctx: Context): Boolean = prefs(ctx).getBoolean("grense_varsler", true)
    fun settGrenseVarsler(ctx: Context, paa: Boolean) = prefs(ctx).edit().putBoolean("grense_varsler", paa).apply()
}

/** Teller per dag: hvor mange ganger hver tidstyv er åpnet, og hvilke påminnelser som er gitt. */
object Dagbok {
    private fun prefs(ctx: Context): android.content.SharedPreferences {
        val p = ctx.getSharedPreferences("dagbok", Context.MODE_PRIVATE)
        val idag = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
        if (p.getString("dato", "") != idag) p.edit().clear().putString("dato", idag).apply()
        return p
    }

    fun aapninger(ctx: Context, k: Kategori): Int = prefs(ctx).getInt("aapnet_${k.id}", 0)

    fun registrerAapning(ctx: Context, k: Kategori): Int {
        val p = prefs(ctx)
        val n = p.getInt("aapnet_${k.id}", 0) + 1
        p.edit().putInt("aapnet_${k.id}", n).apply()
        return n
    }

    /** Første opplåsing etter kl. 04 starter dagens morgenfri. */
    fun registrerMorgen(ctx: Context) {
        val p = prefs(ctx)
        if (p.getLong("morgen_start", 0L) != 0L) return
        if (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) < 4) return
        p.edit().putLong("morgen_start", System.currentTimeMillis()).apply()
    }

    fun erMorgenfri(ctx: Context): Boolean {
        val start = prefs(ctx).getLong("morgen_start", 0L)
        return start != 0L && System.currentTimeMillis() - start < Innstillinger.tall(ctx, Tall.MORGENFRI) * 60_000L
    }

    /** Tid Tidsbruk selv har målt i en gruppe i dag (reserve når bruksstatistikken mangler). */
    fun leggTilTid(ctx: Context, gruppeId: String, ms: Long) {
        if (ms <= 0) return
        val p = prefs(ctx)
        p.edit().putLong("tid_$gruppeId", p.getLong("tid_$gruppeId", 0L) + ms).apply()
    }

    fun egenTid(ctx: Context): Map<String, Long> =
        prefs(ctx).all.filterKeys { it.startsWith("tid_") }
            .mapKeys { it.key.removePrefix("tid_") }
            .mapValues { (it.value as? Long) ?: 0L }

    fun registrerNei(ctx: Context) {
        val p = prefs(ctx)
        p.edit().putInt("nei", p.getInt("nei", 0) + 1).apply()
    }

    fun registrerGrunn(ctx: Context, grunn: String) {
        val p = prefs(ctx)
        p.edit().putInt("grunn_$grunn", p.getInt("grunn_$grunn", 0) + 1).apply()
    }

    fun grunner(ctx: Context): Map<String, Int> =
        prefs(ctx).all.filterKeys { it.startsWith("grunn_") }
            .mapKeys { it.key.removePrefix("grunn_") }
            .mapValues { (it.value as? Int) ?: 0 }

    fun antallNei(ctx: Context): Int = prefs(ctx).getInt("nei", 0)

    fun totaltAapnet(ctx: Context): Int =
        prefs(ctx).all.filterKeys { it.startsWith("aapnet_") }.values.sumOf { (it as? Int) ?: 0 }

    fun flagg(ctx: Context, navn: String): Boolean = prefs(ctx).getBoolean(navn, false)
    fun settFlagg(ctx: Context, navn: String) = prefs(ctx).edit().putBoolean(navn, true).apply()
}
