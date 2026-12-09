package no.tidsbruk

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Går i bakgrunnen, teller opp dagens bruk med jevne mellomrom og sender påminnelser.
 * Blokkerer aldri noe.
 */
class VaktService : Service() {

    companion object {
        private const val KANAL_STATUS = "status"
        private const val KANAL_PAAMINNELSE = "paaminnelser"
        private const val ID_STATUS = 1
        private const val INTERVALL_MS = 10_000L
        private const val GJENTA_OVER_GRENSEN_MS = 10 * 60_000L

        fun start(ctx: Context) {
            val i = Intent(ctx, VaktService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
            } catch (e: Exception) {
                // Kan feile om systemet ikke tillater oppstart akkurat nå; prøver igjen når appen åpnes.
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var forrigeForgrunn: String? = null
    private var kjorer = false

    private val runde = object : Runnable {
        override fun run() {
            try { sjekk() } catch (e: Exception) { }
            handler.postDelayed(this, INTERVALL_MS)
        }
    }

    private val skjermMottaker = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_ON -> startRunder()
                Intent.ACTION_SCREEN_OFF -> stoppRunder()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        lagKanaler()
        val n = statusVarsel("Følger med på skjermtiden din")
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(ID_STATUS, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(ID_STATUS, n)
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        registerReceiver(skjermMottaker, filter)
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (pm.isInteractive) startRunder()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        handler.post { try { sjekk() } catch (e: Exception) { } }
        return START_STICKY
    }

    override fun onDestroy() {
        stoppRunder()
        try { unregisterReceiver(skjermMottaker) } catch (e: Exception) { }
        super.onDestroy()
    }

    private fun startRunder() {
        if (kjorer) return
        kjorer = true
        handler.post(runde)
    }

    private fun stoppRunder() {
        kjorer = false
        handler.removeCallbacks(runde)
    }

    private fun nm() = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun lagKanaler() {
        if (Build.VERSION.SDK_INT < 26) return
        val status = NotificationChannel(KANAL_STATUS, "Status", NotificationManager.IMPORTANCE_MIN).apply {
            description = "Viser dagens skjermtid. Kan skjules."
            setShowBadge(false)
        }
        val paaminnelse = NotificationChannel(KANAL_PAAMINNELSE, "Påminnelser", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Påminnelser når du åpner en tidstyv eller nærmer deg grensen."
        }
        nm().createNotificationChannel(status)
        nm().createNotificationChannel(paaminnelse)
    }

    private fun aapneAppIntent(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun bygger(kanal: String): Notification.Builder =
        if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, kanal)
        else Notification.Builder(this)

    private fun statusVarsel(tekst: String): Notification = bygger(KANAL_STATUS)
        .setSmallIcon(R.drawable.ic_varsel)
        .setContentTitle("Tidsbruk")
        .setContentText(tekst)
        .setStyle(Notification.BigTextStyle().bigText(tekst))
        .setOngoing(true)
        .setShowWhen(false)
        .setContentIntent(aapneAppIntent())
        .build()

    private fun paaminn(id: Int, tittel: String, tekst: String) {
        val n = bygger(KANAL_PAAMINNELSE)
            .setSmallIcon(R.drawable.ic_varsel)
            .setContentTitle(tittel)
            .setContentText(tekst)
            .setStyle(Notification.BigTextStyle().bigText(tekst))
            .setAutoCancel(true)
            .setTimeoutAfter(60_000L)
            .setContentIntent(aapneAppIntent())
            .build()
        try { nm().notify(id, n) } catch (e: SecurityException) { }
    }

    // ---- Tilstand per dag, så hver påminnelse bare kommer én gang ----

    private fun tilstand() = getSharedPreferences("tilstand", Context.MODE_PRIVATE)

    private fun idagNokkel() = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

    private fun nullstillVedNyDag() {
        val t = tilstand()
        val idag = idagNokkel()
        if (t.getString("dato", "") != idag) {
            t.edit().clear().putString("dato", idag).apply()
        }
    }

    private fun sjekk() {
        if (!Bruk.harTilgang(this)) {
            nm().notify(ID_STATUS, statusVarsel("Trykk her og gi Tidsbruk tilgang til bruksstatistikk."))
            return
        }
        nullstillVedNyDag()
        val bruk = Bruk.idag(this)
        val t = tilstand()
        val naa = System.currentTimeMillis()

        // Statuslinje med dagens tall
        val deler = Kategori.values().mapNotNull { k ->
            val brukt = bruk.minutter(k)
            val grense = Innstillinger.grense(this, k)
            if (brukt == 0 && grense == 0) null else "${k.navn} $brukt/$grense"
        }
        val statusTekst = "I dag: ${bruk.totaltMinutter()} min på tidstyver" +
            if (deler.isEmpty()) "" else "\n" + deler.joinToString(" · ")
        nm().notify(ID_STATUS, statusVarsel(statusTekst))

        val forgrunn = bruk.forgrunn
        val forgrunnKat = forgrunn?.let { Kategori.forPakke(this, it) }

        // 1) Påminnelse når en tidstyv åpnes
        if (forgrunn != null && forgrunn != forrigeForgrunn && forgrunnKat != null &&
            Innstillinger.varsleVedAapning(this)
        ) {
            val brukt = bruk.minutter(forgrunnKat)
            val grense = Innstillinger.grense(this, forgrunnKat)
            val rest = grense - brukt
            val tekst = when {
                grense <= 0 -> "Du har brukt $brukt min på ${forgrunnKat.navn} i dag."
                rest > 0 -> "Brukt i dag: $brukt av $grense min. Du har $rest min igjen. Er dette det du vil bruke tiden på nå?"
                else -> "Du har allerede brukt $brukt min, og grensen din er $grense min. Er dette viktig nå?"
            }
            paaminn(100 + forgrunnKat.ordinal, "Du åpnet ${Kategori.appNavn(this, forgrunn)}", tekst)
        }
        forrigeForgrunn = forgrunn

        // 2) Påminnelser om grensen
        for (k in Kategori.values()) {
            val grense = Innstillinger.grense(this, k)
            if (grense <= 0) continue
            val brukt = bruk.minutter(k)
            val id = 200 + k.ordinal
            if (brukt >= grense) {
                if (!t.getBoolean("naadd_${k.id}", false)) {
                    paaminn(id, "Grensen for ${k.navn} er nådd", "Du har brukt $brukt av $grense min i dag. Kanskje tid for noe annet?")
                    t.edit().putBoolean("naadd_${k.id}", true).putLong("sist_${k.id}", naa).apply()
                } else if (forgrunnKat == k && naa - t.getLong("sist_${k.id}", 0L) >= GJENTA_OVER_GRENSEN_MS) {
                    paaminn(id, "Fortsatt på ${k.navn}", "Du har brukt $brukt min i dag, ${brukt - grense} min over grensen din på $grense min.")
                    t.edit().putLong("sist_${k.id}", naa).apply()
                }
            } else if (brukt * 10 >= grense * 8 && !t.getBoolean("snart_${k.id}", false)) {
                paaminn(id, "Snart brukt opp: ${k.navn}", "Du har brukt $brukt av $grense min i dag. ${grense - brukt} min igjen.")
                t.edit().putBoolean("snart_${k.id}", true).apply()
            }
        }
    }
}
