package no.tidsbruk

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** Én dag i historikken. */
class Dag(
    val dato: String,
    val minutter: Int,
    val aapnet: Int,
    val nei: Int,
    val perGruppe: Map<String, Int>,
    /** Under alle grensene? null = ukjent (eldre data). */
    val ok: Boolean? = null,
    val grunner: Map<String, Int> = emptyMap(),
)

/** Ukesrapport: denne uken og uken før. */
class Uke(val dager: List<Dag>, val forrigeUkeMinutter: Int?) {
    val minutter get() = dager.sumOf { it.minutter }
    val aapnet get() = dager.sumOf { it.aapnet }
    val nei get() = dager.sumOf { it.nei }
    val snittPerDag get() = if (dager.isEmpty()) 0 else minutter / dager.size
    val stoerstGruppe: Pair<String, Int>? get() {
        val sum = HashMap<String, Int>()
        dager.forEach { d -> d.perGruppe.forEach { (navn, m) -> sum[navn] = (sum[navn] ?: 0) + m } }
        return sum.maxByOrNull { it.value }?.toPair()
    }
}

/** Lagrer dagens tall, slik at vi kan lage ukesrapport. Alt ligger bare på telefonen. */
object Historikk {
    private val format = SimpleDateFormat("yyyyMMdd", Locale.US)
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("historikk", Context.MODE_PRIVATE)

    fun lagreIdag(ctx: Context) {
        if (!Bruk.harTilgang(ctx)) return
        val bruk = Bruk.idag(ctx)
        val grupper = bruk.perKategori.entries.joinToString(";") { "${it.key.navn.replace(";", ",").replace("=", "-")}=${it.value / 60_000}" }
        val dato = format.format(Calendar.getInstance().time)
        val ok = bruk.perKategori.keys.all { k ->
            val g = Innstillinger.grense(ctx, k)
            g <= 0 || bruk.minutter(k) < g
        }
        val grunner = Dagbok.grunner(ctx).entries.joinToString(";") { "${it.key}=${it.value}" }
        prefs(ctx).edit()
            .putString("d_$dato", "${bruk.totaltMinutter()}|${Dagbok.totaltAapnet(ctx)}|${Dagbok.antallNei(ctx)}|$grupper|${if (ok) 1 else 0}|$grunner")
            .apply()
    }

    private fun dag(ctx: Context, dato: String): Dag? {
        val r = prefs(ctx).getString("d_$dato", null) ?: return null
        val deler = r.split("|")
        if (deler.size < 4) return null
        val grupper = deler[3].split(";").filter { it.contains("=") }
            .associate { it.substringBefore("=") to (it.substringAfter("=").toIntOrNull() ?: 0) }
        val ok = deler.getOrNull(4)?.let { it == "1" }
        val grunner = (deler.getOrNull(5) ?: "").split(";").filter { it.contains("=") }
            .associate { it.substringBefore("=") to (it.substringAfter("=").toIntOrNull() ?: 0) }
        return Dag(dato, deler[0].toIntOrNull() ?: 0, deler[1].toIntOrNull() ?: 0, deler[2].toIntOrNull() ?: 0, grupper, ok, grunner)
    }

    /** De 7 siste dagene til og med i dag, og summen for de 7 før det. */
    fun sisteUke(ctx: Context): Uke {
        val c = Calendar.getInstance()
        val dager = ArrayList<Dag>()
        repeat(7) {
            dag(ctx, format.format(c.time))?.let { dager += it }
            c.add(Calendar.DAY_OF_YEAR, -1)
        }
        var forrige = 0
        var fant = false
        repeat(7) {
            dag(ctx, format.format(c.time))?.let { forrige += it.minutter; fant = true }
            c.add(Calendar.DAY_OF_YEAR, -1)
        }
        return Uke(dager.reversed(), if (fant) forrige else null)
    }

    /** De siste [antall] dagene som finnes, etter dato. */
    fun sisteDager(ctx: Context, antall: Int): Map<String, Dag> {
        val c = Calendar.getInstance()
        val ut = HashMap<String, Dag>()
        repeat(antall) {
            val d = format.format(c.time)
            dag(ctx, d)?.let { ut[d] = it }
            c.add(Calendar.DAY_OF_YEAR, -1)
        }
        return ut
    }

    /** Summen av grunnene de siste 7 dagene. */
    fun grunnerSisteUke(ctx: Context): Map<String, Int> {
        val sum = HashMap<String, Int>()
        sisteDager(ctx, 7).values.forEach { d -> d.grunner.forEach { (g, n) -> sum[g] = (sum[g] ?: 0) + n } }
        return sum
    }

    /** Søndag fra kl. 18, én gang per uke. */
    fun boerViseRapport(ctx: Context): Boolean {
        val c = Calendar.getInstance()
        if (c.get(Calendar.DAY_OF_WEEK) != Calendar.SUNDAY || c.get(Calendar.HOUR_OF_DAY) < 18) return false
        return prefs(ctx).getString("rapport_vist", "") != format.format(c.time)
    }

    fun merkRapportVist(ctx: Context) {
        prefs(ctx).edit().putString("rapport_vist", format.format(Calendar.getInstance().time)).apply()
    }

    fun rapportTekst(u: Uke): String = buildString {
        append("${timer(u.minutter)} på tidstyver de siste 7 dagene, i snitt ${timer(u.snittPerDag)} om dagen.")
        u.forrigeUkeMinutter?.let { f ->
            val diff = u.minutter - f
            append(when {
                diff < 0 -> "\n${timer(-diff)} mindre enn uken før. Bra jobbet!"
                diff > 0 -> "\n${timer(diff)} mer enn uken før."
                else -> "\nLike mye som uken før."
            })
        }
        append("\n\nDu åpnet tidstyver ${u.aapnet} ganger og svarte nei ${u.nei} ganger.")
        u.stoerstGruppe?.let { append("\nMest tid: ${it.first}, ${timer(it.second)}.") }
    }

    fun timer(min: Int): String = if (min < 60) "$min min" else "${min / 60} t ${min % 60} min"
}
