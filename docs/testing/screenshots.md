# Skärmdumpstester (D5)

Compose-komponenter ritas på JVM:en med Googles **Compose Preview Screenshot Testing**
(`com.android.compose.screenshot`, layoutlib) och jämförs mot incheckade referensbilder.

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
- TV-skärm: `spec:width=1920px,height=1080px,dpi=288` (1920×1080 vid standardzoom 90 %, en
  designpixel = en bildpixel). Bilden får komponentens storlek.
- Varje förhandsvisning är en enda statisk bild: fokus kan inte begäras. Visa fokusläget bara där
  komponenten har en parameter för det (t.ex. `StageTile(focusedLook = true)`).
- Börja med stabila, delade komponenter; hela vyer först när designtråden sagt att de ligger still.

## CI

`.github/workflows/screenshots.yml` kör verifieringen på PR:er som rör UI-koden. Den är rådgivande:
inte en obligatorisk check och jobbet faller aldrig; vid skillnad blir det en varning och artefakten
`mintv-screenshot-diffs`.
