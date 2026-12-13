package no.tidsbruk

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** En ny versjon som ligger ute på GitHub. */
class NyVersjon(val nummer: Int, val navn: String, val apkUrl: String, val notater: String)

/**
 * Ser etter nye versjoner under Releases i GitHub-repoet og installerer dem.
 * Krever at repoet er offentlig; ellers finner den rett og slett ingenting.
 */
object Oppdatering {
    private const val REPO = "dittverksted/Tidstyv"
    private const val SJEKK_HVER_MS = 3 * 60 * 60_000L
    private val hoved = Handler(Looper.getMainLooper())

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("oppdatering", Context.MODE_PRIVATE)

    fun minVersjon(ctx: Context): Int {
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        return if (Build.VERSION.SDK_INT >= 28) info.longVersionCode.toInt() else @Suppress("DEPRECATION") info.versionCode
    }

    /** Er det på tide å se etter oppdatering igjen? */
    fun boerSjekke(ctx: Context): Boolean =
        System.currentTimeMillis() - prefs(ctx).getLong("sist_sjekket", 0L) > SJEKK_HVER_MS

    /** Henter siste versjon i bakgrunnen. [svar] får null om det ikke finnes noe nyere. */
    fun sjekk(ctx: Context, svar: (NyVersjon?) -> Unit) {
        val app = ctx.applicationContext
        Thread {
            val ny = try { hentSiste(app) } catch (e: Exception) { null }
            prefs(app).edit().putLong("sist_sjekket", System.currentTimeMillis()).apply()
            hoved.post { svar(ny?.takeIf { it.nummer > minVersjon(app) }) }
        }.start()
    }

    private fun hentSiste(ctx: Context): NyVersjon? {
        val k = URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection
        k.setRequestProperty("Accept", "application/vnd.github+json")
        k.setRequestProperty("User-Agent", "Tidsbruk-app")
        k.connectTimeout = 10_000
        k.readTimeout = 10_000
        try {
            if (k.responseCode != 200) return null
            val json = JSONObject(k.inputStream.bufferedReader().use { it.readText() })
            val tag = json.optString("tag_name")
            val nummer = tag.substringAfterLast('.').toIntOrNull() ?: return null
            val assets = json.optJSONArray("assets") ?: return null
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.optString("name").endsWith(".apk")) {
                    return NyVersjon(nummer, json.optString("name", tag), a.getString("browser_download_url"), json.optString("body"))
                }
            }
            return null
        } finally {
            k.disconnect()
        }
    }

    /** Kan appen installere APK-er? Hvis ikke må brukeren slå det på én gang. */
    fun kanInstallere(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    /** Laster ned og starter installasjonen. Android spør brukeren om å bekrefte. */
    fun lastNedOgInstaller(ctx: Context, ny: NyVersjon, ferdig: (feil: String?) -> Unit) {
        val app = ctx.applicationContext
        Thread {
            val feil = try {
                val fil = File(app.cacheDir, "Tidsbruk-${ny.nummer}.apk")
                lastNed(ny.apkUrl, fil)
                installer(app, fil)
                null
            } catch (e: Exception) {
                e.message ?: "Ukjent feil"
            }
            hoved.post { ferdig(feil) }
        }.start()
    }

    private fun lastNed(url: String, til: File) {
        var adresse = url
        repeat(5) {
            val k = URL(adresse).openConnection() as HttpURLConnection
            k.instanceFollowRedirects = false
            k.setRequestProperty("User-Agent", "Tidsbruk-app")
            k.connectTimeout = 15_000
            k.readTimeout = 30_000
            try {
                when (k.responseCode) {
                    in 300..399 -> adresse = k.getHeaderField("Location") ?: throw Exception("Mangler videresending")
                    200 -> {
                        k.inputStream.use { inn -> til.outputStream().use { ut -> inn.copyTo(ut) } }
                        return
                    }
                    else -> throw Exception("Nedlasting feilet (${k.responseCode})")
                }
            } finally {
                k.disconnect()
            }
        }
        throw Exception("For mange videresendinger")
    }

    private fun installer(ctx: Context, apk: File) {
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
        }
        val id = pi.createSession(params)
        pi.openSession(id).use { okt ->
            okt.openWrite("tidsbruk.apk", 0, apk.length()).use { ut ->
                apk.inputStream().use { it.copyTo(ut) }
                okt.fsync(ut)
            }
            val flagg = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val svar = PendingIntent.getBroadcast(
                ctx, id, Intent(ctx, InstallMottaker::class.java), flagg or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            okt.commit(svar.intentSender)
        }
    }
}

/** Tar imot svar fra Android under installasjon av en ny versjon. */
class InstallMottaker : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val bekreft = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                bekreft.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(bekreft)
            }
            PackageInstaller.STATUS_SUCCESS -> {}
            else -> {
                val melding = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "ukjent årsak"
                Toast.makeText(ctx, "Oppdateringen ble ikke installert: $melding", Toast.LENGTH_LONG).show()
                try {
                    ctx.startActivity(Intent(ctx, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(MainActivity.EKSTRA_FEIL, melding))
                } catch (e: Exception) { }
            }
        }
    }
}
