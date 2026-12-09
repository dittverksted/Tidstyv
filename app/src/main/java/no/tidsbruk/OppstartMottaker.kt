package no.tidsbruk

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Starter påminnelsene igjen etter omstart av telefonen eller oppdatering av appen. */
class OppstartMottaker : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            VaktService.start(context)
        }
    }
}
