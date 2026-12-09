# Tidsbruk

En gratis Android-app som minner deg på hvor mye tid du bruker på tidstyvene dine:
Facebook, Snapchat, VG, Chrome og spill. Appen blokkerer ingenting. Den sender bare påminnelser.

## Hva den gjør

- Teller opp hvor lenge du har hatt hver tidstyv åpen i dag (fra midnatt).
- Gir deg en påminnelse når du åpner en tidstyv, med hvor mye tid du har brukt og hvor mye du har igjen.
- Sier fra når du har brukt 80 % av grensen, når grensen er nådd, og hvert 10. minutt du fortsetter etter det.
- Viser en oversikt med dagens tall, og der kan du justere grensene med −5 og +5.
- Spill finnes automatisk ut fra Android sin «spill»-kategori.
- Alt lagres bare på telefonen. Appen bruker ikke nett og trenger ingen konto.

Standardgrenser per dag: Facebook 20 min, Snapchat 30, VG 15, Chrome 30, spill 30 (alle spill til sammen).

## Installere (gratis, uten Play Butikk)

1. Gå til **Releases** i dette repoet på telefonen (logg inn på GitHub). Last ned `Tidsbruk.apk` fra den nyeste versjonen.
2. Åpne filen. Telefonen spør om nettleseren eller Filer-appen får lov til å installere ukjente apper. Trykk **Innstillinger**, slå på **Tillat fra denne kilden** og gå tilbake.
3. Trykk **Installer**. Hvis Play Protect advarer, velger du **Installer likevel**. Den advarer fordi appen ikke kommer fra Play Butikk.
4. Åpne Tidsbruk og trykk **Åpne innstillingen**. Finn Tidsbruk og slå på **Tillat tilgang til bruk**.
5. Tillat varsler når du blir spurt.
6. Trykk **Tillat i bakgrunnen** slik at telefonen ikke stopper påminnelsene.

Samsung: Gå også til Innstillinger → Batteri → Bakgrunnsbegrensninger og sørg for at Tidsbruk ikke ligger under «Sovende apper».

Nye versjoner installeres oppå den gamle på samme måte, og innstillingene dine blir beholdt.

## Bygging

GitHub Actions bygger en ny APK ved hver push til `main` og legger den ut som release.
