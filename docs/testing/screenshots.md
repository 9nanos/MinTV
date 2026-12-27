# Skärmdumpstester (D5)

Compose-komponenter ritas på JVM:en med Googles **Compose Preview Screenshot Testing**
(`com.android.compose.screenshot`, layoutlib) och jämförs mot incheckade referensbilder.

## Vad som finns

Bara komponenter, inga hela skärmar. En bild visar flera varianter av samma komponent.

| Fil | Komponenter | Varianter |
|---|---|---|
| `StageComponentScreenshots.kt` | StatePanel (tom, fel, offline), OwnTVPlaceholderRows (laddar), StageButton, StageTile, StagePoster (vanlig, kompakt, undertitel, förlopp, sedd) | mörkt; ljust och bärnsten för ett urval |
| `MinTvComponentScreenshots.kt` | TvStatePanel (med/utan åtgärd), TvCard + ChannelCard (vilande, valt), DashboardAction (primär, vanlig, kompakt, tyst), SwedishChannelRow (med/utan EPG, HD/FHD, vald) | mörkt (Min TV-vyerna är bara mörka); 130 % och bärnsten för ett urval |
| `SportsComponentScreenshots.kt` | Lagsidans TeamMatchRow (kommande, nästa + påminnelse, resultat, spoilerfritt), MatchScorecard (kommande, pågår, slut, spoilerfritt) | mörkt, ljust (rader), 130 % |
| `StageLabelScreenshots.kt` | De små etiketterna från E12c (StageTag, spellistmärke, LIVE-märke, spec-chip, flikarnas räknare) och menyerna de sitter i (StageMenu med rubrik, gruppetikett, menyrader med värde, val, inaktiv rad; kategoriark med räknare, tvåradsnamn, grupprad och varning) | mörkt, ljust (etiketter), 130 % och bärnsten för menyerna |
| `SettingsScreenshots.kt` | En hel inställningssida i full skärm (sökvägen, sökrutan, rubriker, alla radvärden: brytare, val, öppnar, stegare, segment, sparade, åtgärd, inaktiv rad, not och hjälppanelen) | mörkt, ljust, 720p, 130 % och bärnsten |

Varianterna styrs i förhandsvisningen: tema via `uiMode` (appens System-tema följer det), fontskala
via `fontScale = LARGE_FONT` (1,3), accent via `Shot(AccentColor.AMBER)`. Hjälparna ligger i
`ScreenshotShot.kt`.

## Var det ligger

- Förhandsvisningar: `app/src/screenshotTest/kotlin/tv/own/owntv/screenshots/` — egen källmängd,
  varken APK:n eller vanliga enhetstester (`:app:testStandardDebugUnitTest`) ser dem.
- Referensbilder: `app/src/screenshotTestStandardDebug/reference/…` (verktygets standard, en PNG per
  `@PreviewTest`-förhandsvisning).
- Rapport och diffar efter en körning: `app/build/reports/screenshotTest/preview/debug/standard/index.html`
  och `app/build/outputs/screenshotTest-results/preview/debug/standard/diffs/`.

## Kommandon

```bash
bash tools/prepare-core.sh
./gradlew :app:updateStandardDebugScreenshotTest    # spela in (skriver om referensbilderna)
./gradlew :app:validateStandardDebugScreenshotTest  # verifiera (faller vid skillnad)
```

Spela bara in när en ändring av utseendet är avsedd, titta på de nya bilderna och checka in dem i
samma PR som ändringen.

## Regler

- **Bara påhittad data.** Repot är publikt: inga riktiga kanalnamn, leverantörer, källor, adresser
  eller personuppgifter i bilderna. Använd t.ex. "Exempelkälla A".
- TV-skärm: `spec:width=1920px,height=1080px,dpi=288`, dvs. densitet 1,8 (1920×1080 vid standardzoom
  90 %, en designpixel = en bildpixel). Bilden får komponentens storlek.
- Inga animationer: en bild per läge.
- Varje förhandsvisning är en enda statisk bild: fokus kan inte begäras (provat: `requestFocus` i
  effekt och tangentbordsläge, fokusstatus kommer via korutiner som inte hinner köras). Fokusläget
  visas därför bara där komponenten har en parameter för det (`StageTile(focusedLook = true)`).
  Fokuserade knappar, kort, rader och affischer kräver ett interaktionstest eller en
  `focusedLook`-parameter i komponenten.
- Tider: bygg dem med `at(…)` i samma zon som komponenten formaterar i, och lägg resultat i det
  förflutna och kommande matcher långt fram, så att bilderna inte ändras med datumet eller maskinens
  tidszon. Layoutlib formaterar klockslag med 12-timmarsklocka ("7:00 em"); det är verktygets
  standard, inte appens.
- Börja med stabila, delade komponenter; hela vyer först när designtråden sagt att de ligger still.

## CI

`.github/workflows/screenshots.yml` kör verifieringen på PR:er som rör UI-koden. Den är rådgivande:
inte en obligatorisk check och jobbet faller aldrig; vid skillnad blir det en varning och artefakten
`mintv-screenshot-diffs`.
