# Tidsbruk

En gratis Android-app som minner deg på hvor mye tid du bruker på tidstyvene dine:
Facebook, Snapchat, VG, Chrome og spill. Appen blokkerer ingenting. Den sender bare påminnelser.

## Hva den gjør

- **Spør deg hver gang du åpner en tidstyv:** «Skal du gjøre noe fornuftig?» Du svarer ja eller nei, eller lukker appen.
- **Spørsmålet og alle påminnelser dekker hele skjermen.** Du kommer ikke inn i appen før du har svart.
- **Svarer du nei**, kommer en ny påminnelse hvert 2. minutt så lenge du er i appen.
- **Daglige grenser:** sier fra ved 80 %, når grensen er nådd og hvert 10. minutt etter det.
- Teller tid og antall åpninger per dag, og viser alt i en oversikt. Grensene justerer du med − og +.
- **Pustepause:** Ja/Nei og «Fortsett likevel» blir aktive først etter 5 sekunder. «Lukk appen» virker alltid.
- **Velg tidstyver selv:** Legg til apper som TikTok eller YouTube (hver får sin egen grense), eller fjern apper som er valgt automatisk.
- **Morgenfri:** de første 30 minuttene etter at du låser opp om morgenen kommer spørsmålet alltid, med 15 sekunders pause og påminnelse hvert 2. minutt.
- **«Lukk appen» huskes:** åpner du appen igjen innen 10 sekunder, får du bare en nedtelling og «Lukk appen».
- **Fokusøkt:** start en økt (25 min som standard) der alle tidstyver har strenge regler.
- **Ukesrapport:** søndag kveld får du en oppsummering av uken. Siste 7 dager vises også i appen.
- **Alle tider kan endres:** trykk på en regel i appen.
- Du kan slå hver funksjon av og på i appen.
- Følger telefonens mørke eller lyse modus, og bruker fargene fra bakgrunnsbildet på Android 12 og nyere.
- Ingen faste varsler. Alt lagres bare på telefonen, og appen blokkerer aldri noe.
- Ser selv etter nye versjoner og spør om du vil installere dem.

Standardgrenser per dag: Facebook 20 min, Snapchat 30, VG 15, Chrome 30, spill 30 (alle spill til sammen).

## Installere (gratis, uten Play Butikk)

1. Last ned `Tidsbruk.apk` fra nyeste versjon under **Releases** på telefonen.
2. Åpne filen. Gi nettleseren eller Filer-appen lov til å installere ukjente apper.
3. Trykk **Installer**. Advarer Play Protect, velger du **Installer likevel**.
4. Åpne Tidsbruk og følg de to stegene øverst:
   - **Bruksstatistikk:** slå på «Tillat tilgang til bruk» for Tidsbruk.
   - **Tilgjengelighet:** slå på Tidsbruk. Står det «Begrenset innstilling»? Trykk **Appinfo** i Tidsbruk, så ⋮ øverst til høyre og **Tillat begrensede innstillinger**. Prøv deretter igjen.
5. Første gang appen oppdaterer seg selv, ber den deg slå på «Tillat fra denne kilden». Det gjør du bare én gang.

Tidsbruk leser ikke innholdet på skjermen. Den ser bare hvilken app som er åpen.

## Bygging

GitHub Actions bygger en ny APK ved hver push til `main` og legger den ut som release.

Signeringsnøkkelen ligger som hemmelighetene `KEYSTORE_B64` og `KEYSTORE_PASSWORD` under Settings → Secrets and variables → Actions, aldri i repoet.
