# Chromecast-budget för MinTV

Målenheten är ägarens **Chromecast with Google TV 4K** (kodnamn `sabrina`, 2020). Det står i
`docs/roadmap/min-tv-v017-qa-experience.md` och `docs/sport/v020-tv-first-codex-brief.md`.
Allt nytt i appen ska rymmas i budgeten nedan. Bygg för den här enheten, inte för emulatorn
eller en snabb Google TV Streamer.

## Hårdvaran

| | Chromecast med Google TV 4K (målet) | Chromecast med Google TV HD | Google TV Streamer (2024) |
|---|---|---|---|
| SoC | Amlogic S905D3G (S905X3-familjen) | Amlogic S805X2 | MediaTek MT8696 |
| CPU | 4 × Cortex-A55, ~1,9 GHz | 4 × Cortex-A35 | 4 × Cortex-A55, snabbare |
| GPU | Mali-G31 MP2 | Mali-G31 MP2 | Mali-G57 |
| RAM | 2 GB | 1,5 GB | 4 GB |
| Lagring | 8 GB (ofta < 2 GB fritt) | 8 GB | 32 GB |
| Gränssnitt | 1920 × 1080 (även på 4K-TV) | 1920 × 1080 | 1920 × 1080 |
| Video (hårdvara) | H.264, HEVC Main10, VP9 Profile 2 till 4K60; HDR10, HDR10+, Dolby Vision. Räkna inte med AV1. | H.264, HEVC, VP9 till 1080p60, ingen DV | Även AV1 |

Den största begränsningen är inte CPU:n utan **2 GB RAM, delat mellan GPU, videoavkodare och
Google TV:s egna tjänster**. Bakgrundsappar dödas tidigt, och MinTV kan själv dödas när den
lämnas för en annan app. Mali-G31 MP2 är en instegs-GPU: fyllnadsgraden räcker för ett statiskt
1080p-gränssnitt men inte för helskärmseffekter som ritas om varje bildruta.

Java-heapens tillväxtgräns (`dalvik.vm.heapgrowthlimit`) är inte bekräftad för ägarens enhet.
LineageOS-trädet för Amlogic anger 256 MB, men tillverkares 2 GB-byggen ligger ofta på 192 MB.
**Planera för 192 MB**, och läs värdet med `adb shell getprop dalvik.vm.heapgrowthlimit` när
någon har ADB mot enheten.

## Budget

### Minne
- Total PSS när man bläddrar (Hem, TV-rutnät, Sport): **under 250 MB**. Under helskärmsuppspelning:
  **under 350 MB** inklusive avkodarbuffertar. Emulatorn i v0.17 mätte 265–307 MB, så det finns
  ingen marginal att lägga till fler fasta kostnader.
- Java-heap i drift: **under 96 MB** (halva den antagna gränsen), så GC aldrig behöver blockera.
- Coils minnescache är redan 15 % av heapen, max 64 MB (`OwnTVApp.imageMemoryCacheBytes`).
  Höj den inte.
- `onTrimMemory` ska fortsätta tömma bildcachen. Nya cacher i minnet måste vara begränsade (LRU med
  ett fast tak) och släppas vid `TRIM_MEMORY_RUNNING_LOW`.

### Bilder
- Ladda alltid i visningsstorlek. Coil gör det automatiskt när `AsyncImage` har en fast storlek,
  men ange `.size(...)` uttryckligen i `ImageRequest` som körs utanför layout.
- Riktmärken i 1080p-gränssnittet: kanallogotyp ≤ 256 px bred, affisch ≤ 342 × 513, 16:9-still
  ≤ 480 × 270, hero-bakgrund ≤ 1280 × 720. Ladda aldrig en 4K-bild i full upplösning.
- Ogenomskinliga bilder får använda RGB_565 (redan påslaget). Kopiera inte bitmappar i onödan.
- Oskärpa görs på CPU i liten storlek (160 × 90 eller 384–448 px) och cachas, som i
  `BlurredPoster` och `BlurredBackdropLoader`.

### Video
- **Högst en ström i 4K.** Allt annat ska begränsas till 1080p eller lägre.
- Multiview: standard är **2 rutor**. Högst 4 (`MAX_MULTIVIEW_TILES`), och då bara med begränsad
  upplösning för rutor utan ljud (`LiveEnginePool.BACKGROUND_TILE_HEIGHT`, i dag 720). En ruta i
  ett 2 × 2-rutnät är bara 960 × 540 stor, så 540 räcker. Amlogic har ett begränsat antal
  avkodarinstanser. Fel ska visas som `DecoderExhausted`, aldrig som ett tyst svart fönster.
- Förhandsvisningar (Fortsätt titta, kanalkort) får spela **en** ström åt gången, och först efter
  att fokus har stannat (i dag 3 s).
- Avkodning i mjukvara (mpv/FFmpeg) av 1080p H.264 klarar fyra A55-kärnor bara med nöd och näppe.
  HEVC och 4K i mjukvara klarar de inte. Använd hårdvaruavkodaren som förstahandsval.

### Animationer och ritning
- Ett stillastående gränssnitt ska rita **0 bildrutor per sekund**. Allt som ritar om kontinuerligt
  (puls, glöd, skimmer, laddningsindikator) är ett undantag som måste kunna stängas av och vara
  avstängt när video spelar i helskärm.
- Timer-tillstånd (förlopp, klockor, nedräkningar) ska **läsas i ritfasen**, med en lambda eller
  `drawBehind` och inte som parameter till en composable. Annars komponeras hela den förälder som
  läser värdet om vid varje tick. Exempel: hero-karusellens förloppsstapel i `HomeScreen.kt`.
- Klockor som visar minuter uppdateras högst var 15:e sekund. Nätverksbaserade uppdateringar sker
  högst en gång per minut, och bara när kortet syns.
- Fokusanimationer: skala och alfa via `graphicsLayer`, högst cirka 150 ms, inga fjädrar med
  långa svängningar. Animera inte `padding`, `size` eller layout. Det ger omlayout varje bildruta.
- **Undvik:** `Modifier.blur` (bara GPU, och dyrt på Mali-G31), `RenderEffect`, `Modifier.shadow`
  på listobjekt, helskärmsgradienter som `Brush` och ritas om varje bildruta (använd cachade
  texturer som i `GradientTextures.kt`), genomskinliga lager ovanpå video i helskärm, och
  `AnimatedContent`/`Crossfade` runt stora listor.

### Compose-mönster
- Lazy-listor ska ha stabila `key` och `contentType`. Gör inga tunga beräkningar i `items { }`.
  Filtrera och sortera i ViewModel, utanför huvudtråden.
- Skicka inte instabila typer (`List`, lambdas som fångar ändrat tillstånd) till kort i stora
  rutnät, om de inte är `@Immutable`-modeller.
- `collectAsStateWithLifecycle` överallt, så flöden stannar när appen är i bakgrunden.
- Inga `while (true)`-loopar i en composable utan `delay` på minst 1 s, om de inte bara ritar
  (som spinnern).
- Starttiden mäts med A/B-metoden i `tools/performance/profile-ab.sh`. Nya beroenden eller
  initieringar i `Application.onCreate` kräver en mätning före och efter.

## Hur budgeten kontrolleras
- Kallstart, PSS och CPU: CI:s prestandajobb (`performance.yml`) och A/B-skriptet på emulatorn.
  Emulatorn mäter starttid och minne rimligt, men inte GPU, eftersom den ritar i mjukvara.
- På riktig enhet, när ADB finns: `adb shell dumpsys meminfo tv.mintv.app`,
  `adb shell dumpsys gfxinfo tv.mintv.app framestats` och `adb shell getprop | grep dalvik`.
  Resultaten ska in i den här filen.
