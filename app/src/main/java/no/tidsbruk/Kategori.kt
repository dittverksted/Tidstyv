package no.tidsbruk

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build

/** Gruppene av "tidstyver" som appen følger med på. */
enum class Kategori(val id: String, val navn: String, val standardMinutter: Int) {
    FACEBOOK("facebook", "Facebook", 20),
    SNAPCHAT("snapchat", "Snapchat", 30),
    VG("vg", "VG", 15),
    CHROME("chrome", "Chrome", 30),
    SPILL("spill", "Spill", 30);

    companion object {
        private val faste = mapOf(
            "com.facebook.katana" to FACEBOOK,
            "com.facebook.lite" to FACEBOOK,
            "com.snapchat.android" to SNAPCHAT,
            "com.android.chrome" to CHROME,
            "com.chrome.beta" to CHROME,
            "com.chrome.dev" to CHROME,
        )

        private val buffer = HashMap<String, Kategori?>()

        /** Finner hvilken kategori en app hører til, eller null om den ikke er en tidstyv. */
        fun forPakke(ctx: Context, pakke: String): Kategori? {
            synchronized(buffer) {
                if (buffer.containsKey(pakke)) return buffer[pakke]
            }
            val svar = finn(ctx.packageManager, pakke)
            synchronized(buffer) { buffer[pakke] = svar }
            return svar
        }

        private fun finn(pm: PackageManager, pakke: String): Kategori? {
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

        fun appNavn(ctx: Context, pakke: String): String = try {
            val pm = ctx.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pakke, 0)).toString()
        } catch (e: Exception) {
            pakke
        }
    }
}

/** Lagrede innstillinger. */
object Innstillinger {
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

    fun flagg(ctx: Context, navn: String): Boolean = prefs(ctx).getBoolean(navn, false)
    fun settFlagg(ctx: Context, navn: String) = prefs(ctx).edit().putBoolean(navn, true).apply()
}
