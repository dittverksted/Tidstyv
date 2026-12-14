package no.tidsbruk

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import java.util.Calendar

/** Resultatet av en opptelling av dagens bruk. */
class DagensBruk(
    /** Millisekunder per kategori. */
    val perKategori: Map<Kategori, Long>,
    /** Millisekunder per app (bare tidstyver). */
    val perApp: Map<String, Long>,
    /** Appen som er i forgrunnen nå, om noen. */
    val forgrunn: String?,
    /** Bare det Android-statistikken sier (til feilsøking). */
    val statistikk: Map<Kategori, Long> = emptyMap(),
    /** Bare det Tidsbruk selv har målt (til feilsøking). */
    val egenMaalt: Map<Kategori, Long> = emptyMap(),
) {
    fun minutter(k: Kategori): Int = ((perKategori[k] ?: 0L) / 60_000L).toInt()
    fun totaltMinutter(): Int = (perKategori.values.sum() / 60_000L).toInt()
}

object Bruk {
    // Tallverdier fra UsageEvents.Event (brukes direkte for å støtte Android 8 og nyere).
    private const val RESUMED = 1
    private const val PAUSED = 2
    private const val SKJERM_AV = 16
    private const val SKRU_AV = 26

    fun harTilgang(ctx: Context): Boolean {
        val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val modus = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        }
        return modus == AppOpsManager.MODE_ALLOWED
    }

    fun midnatt(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** Teller opp hvor lenge hver tidstyv har vært i forgrunnen siden midnatt. */
    fun idag(ctx: Context): DagensBruk {
        val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val naa = System.currentTimeMillis()
        val hendelser = usm.queryEvents(midnatt(), naa)
        val perApp = HashMap<String, Long>()
        var aktiv: String? = null
        var start = 0L

        fun avslutt(tid: Long) {
            val p = aktiv ?: return
            if (tid > start) perApp[p] = (perApp[p] ?: 0L) + (tid - start)
            aktiv = null
        }

        val h = UsageEvents.Event()
        while (hendelser.hasNextEvent()) {
            hendelser.getNextEvent(h)
            when (h.eventType) {
                RESUMED -> {
                    if (aktiv != h.packageName) {
                        avslutt(h.timeStamp)
                        aktiv = h.packageName
                        start = h.timeStamp
                    }
                }
                PAUSED -> if (h.packageName == aktiv) avslutt(h.timeStamp)
                SKJERM_AV, SKRU_AV -> avslutt(h.timeStamp)
            }
        }
        val forgrunn = aktiv
        avslutt(naa)

        val tyver = HashMap<String, Long>()
        val perKategori = HashMap<Kategori, Long>()
        for ((pakke, ms) in perApp) {
            val k = Kategori.forPakke(ctx, pakke) ?: continue
            tyver[pakke] = ms
            perKategori[k] = (perKategori[k] ?: 0L) + ms
        }
        // Reserve: tiden Tidsbruk selv har målt (f.eks. for apper i en annen profil, som dobbel Snapchat).
        val egen = HashMap(Dagbok.egenTid(ctx))
        VaktTjeneste.aktivGruppe?.let { id ->
            egen[id] = (egen[id] ?: 0L) + (naa - VaktTjeneste.aktivStart).coerceAtLeast(0L)
        }
        val statistikk = HashMap(perKategori)
        val egenMaalt = HashMap<Kategori, Long>()
        for ((id, ms) in egen) {
            val k = Kategori.fraId(ctx, id) ?: continue
            egenMaalt[k] = (egenMaalt[k] ?: 0L) + ms
        }
        for ((k, ms) in egenMaalt) if (ms > (perKategori[k] ?: 0L)) perKategori[k] = ms
        return DagensBruk(perKategori, tyver, forgrunn, statistikk, egenMaalt)
    }
}
