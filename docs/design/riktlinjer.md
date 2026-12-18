# Designriktlinjer för MinTV

Gäller all ny och ändrad UI i MinTV. Målenhet: Chromecast with Google TV 4K (Android 14),
fjärrkontroll, 3 meter från en tv. Hemmets godkända layout och Film & serier ändras inte utan
ägarens ord (se `docs/design/v0111/owner-chromecast-feedback.md`). Mönster och källor från
andra tv-appar finns i `docs/design/ui-research-tv-appar.md`.

## Mått

Allt ritas i designpixlar, `mpx` / `stageText(size, …)`, på en 1920×1080-yta.

## Typografi

Använd `TvType` (Min TV-skärmar, `TvText`) eller samma storlekar i `stageText`.

| Roll | px | Används till |
| --- | --- | --- |
| `Label` | 18 | LIVE, HD, korta etiketter ovanför rubriker, chip-text |
| `Meta` | 20 | Tider, "Nästa", källa, status, knapptext |
| `Body` | 22 | Programtitlar i listor, beskrivningar |
| `Title` | 26 | Kortrubriker, kanalnamn i hero |
| `Headline` | 36 | Hero-titel, sidrubrik |

- Inget under 18 px. TV Materials minsta brödtext (12 sp) motsvarar cirka 22 px här.
- Högst tre storlekar per kort. Hierarkin bärs av storlek och vikt, inte av fler gråtoner.
- Sekundär text i `StageColors.Muted`; aldrig ljusare grå än den på mörk panel.
- Begränsa rader (`lines`) och låt texten ellipsera, så att ett långt namn aldrig flyttar fokus.

## Fokus

- Ett fokuserat element har ram i `stageAccent.focus`, ljusare yta och förstoring högst 1,02
  (1,05 är tillåtet för små kort, till exempel kanallogotyper, där 1,02 inte syns).
- Ingen skugga, glöd, blur eller animerad ram vid fokus. Förstoring sker i `graphicsLayer`, aldrig
  genom ändrad layout.
- Fokus startar aldrig uppspelning (ingen autoplay på fokus).
- Tillbaka går detalj → lista → toppmeny → Hem. Spara och återställ fokus vid retur.

## Färg

- Text, paneler och bakgrund från `StageColors` / `StagePalette`; accent från `stageAccent`.
- Nya `Color(0x…)` i features/ behöver en kommentar om varför en token inte räcker.
- Status: `Ok` grön, `Warn` bärnsten, `Danger` röd. LIVE i accent.

## Avstånd och former

- Sidmarginal 56–96 px, mellanrum mellan kort 14–22 px, inre utfyllnad i kort 20 px.
- Hörnradier från `StageRadii` (kort 16, knappar 12–22).

## Tillstånd

- Tomt, fel och offline: en mening om orsaken och en fokuserbar åtgärd. Visa cachat innehåll
  märkt med tid ("Guide från 14:05") hellre än en felskärm.
- Platshållare i kortets slutliga storlek, utan shimmer-animation.

## Prestanda (Chromecast)

- Inga nya oändliga animationer; befintliga följer inställningen Animationer.
- Inga nya bildnedladdningar eller typsnittsfiler för dekoration.
- Ändringar på Hem A/B-mäts för kallstart före merge (se `docs/ROADMAP.md`).
