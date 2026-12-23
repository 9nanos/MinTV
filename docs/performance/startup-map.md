# Uppstartskarta (roadmap A2)

Uppmätt 2026-12-18 med Startup A/B (körning 50190238846): emulator API 34
tv_1080p x86_64, seedade data, speed-profile, 16 kallstarter. Tider är median i
ms från `OwnTVApp.onCreate` (OwnTVPerf, `adb logcat -s OwnTVPerf`).

| Stämpel | ms | Block före stämpeln |
|---|---:|---|
| process-begin | 0 | – |
| crash-recorder-installed | 3 | CoreBuildInfo, FfmpegAudioSetting, CrashRecorder, SportsDiagnostics |
| koin-started | 70 | `startKoin` (**~65 ms**, största blocket i `onCreate`) |
| autostart-registered | 72 | AppIconSwitcher, AutoStart, AutoStartProfileGate |
| playback-startup-done | 72 | PlaybackStartup |
| app-oncreate-end | 80 | Stage-standard, Sport, LocalAutoSyncStarter |
| activity-created | 88 | `installSplashScreen` + `super.onCreate` |
| db-probed | 100 | PiP-fönster, deep link, DB-sonden (huvudtråden väntar) |
| engines-reset | 104 | spelarmotorer nollställs |
| first-composition | 116 | `setContent` |
| profile-id-loaded | 264 | **~150 ms** väntan på profil-id |
| profiles-loaded / destination-ready | 336 | ~70 ms profillistan |
| startup-settled / shell-composed | 338 | splash släpps |
| epg-preload | 1752 | EPG-förladdning efter start (påverkar inte TTID) |

`am start -W` TotalTime är ~1345 ms, men appens egen tidslinje är klar efter
~340 ms. Ungefär **1 000 ms ligger alltså utanför `onCreate`-tidslinjen**:
processstart, klassladdning, `attachBaseContext` (låser upp språket),
ContentProviders/androidx.startup före `onCreate`, och första ritningen efter
att splashen släpps.

## Slutsatser för A2b

1. Största kända blocket: profil-id (~150 ms från första komposition). Se om
   senaste profil kan läsas synkront/cachat eller förhämtas i `onCreate`.
2. `startKoin` ~65 ms: se om tunga moduler kan laddas lat. (A9 del 1,
   2026-12-19: eager-singletons skapas nu på IO, stämpel `koin-eager-created`.)
3. Mät det okända: stämpel i `attachBaseContext` och process-starttid
   (`Process.getStartElapsedRealtime()`), och lista ContentProviders i
   manifestet.
4. Små block (AutoStart, ikonbyte, DB-sond) är under 15 ms; att flytta dem ger
   inget mätbart (bekräftat tidigare: ingen vinst).

## A2b del 1: I/O eller huvudtråd? (2026-12-18)

Startup A/B körning 50258858308 (n=16). Kallstart A 1626 ms, B 1632 ms (+6 ms,
inom bruset), så stämplarna kostar inget mätbart.

| Stämpel | ms (B) |
|---|---:|
| engines-reset | 146 |
| profile-id-read-io | 148 |
| profiles-read-io | 148 |
| first-composition | 161 |
| profile-id-loaded | 318 |
| profiles-loaded / destination-ready | 358 |
| main-idle | 2456 |

Profil-id och profillistan går att läsa från disk på ~2 ms, redan innan första
kompositionen. De ~200 ms fram till `destination-ready` är alltså väntan på
huvudtråden, inte på databasen eller DataStore. Nästa steg (A2b2) är att ge
första kompositionen värdena direkt. Huvudtråden är inte ledig förrän efter
~2,5 s (A2d).

## Före `onCreate` (A2c, 2026-12-18)

Startup A/B-körning 50307162326, n=16, ms relativt `OwnTVApp.onCreate`:

| Stämpel | ms |
|---|---:|
| process-requested (`Process.getStartRequestedElapsedRealtime`) | −156 |
| process-start (`Process.getStartElapsedRealtime`) | −48 |
| attach-base-context | −5 |
| providers-start (ContentProviders/androidx.startup till `onCreate`) | −3 |

Processbegäran → `shell-composed` är alltså ~440 ms, men `am start -W` TotalTime
är ~1 200–1 400 ms. Resten (~800–900 ms) ligger efter att splashen släppts: första
mätningen/ritningen av skalet och Hem på huvudtråden. Det är nästa mål (A2d/A2e).

## A2b2: förhämtat profil-id och profillista (2026-12-18)

Startup A/B körning 50307051338 (n=16, main mot PR #83). `profile-prefetched`
(IO, efter `startKoin`) är klar vid 98 ms, före första kompositionen.

| Stämpel | A (main) | B (#83) |
|---|---:|---:|
| first-composition | 174 | 167 |
| profiles-loaded / destination-ready | 497 | 390 |
| startup-settled | 498 | 396 |
| Kallstart (TotalTime, median) | 1916 | 1878 |

Splashen släpps ~100 ms tidigare. Resten fram till `destination-ready` är
första kompositionen och ritningen (A2e).

## A2e/A2d: första bildrutorna (2026-12-19, PR #113)

Nya stämplar: `theme-entered`, `shell-composing`, `home-composing`,
`first-layout`, `first-predraw`, `splash-released`, `first-draw`. Med
`am start --ez owntv.traceMain true` loggar `MainLooperTrace` huvudtrådens
meddelanden ≥ 16 ms och FrameMetrics för sex bildrutor (tagg OwnTVMain).
Startup A/B kör tre sådana starter av B och en Perfetto-spårad start
(`tools/performance/trace-start.sh`, sammanfattning i jobbloggen).

Före fixen (körning 50444281885): skal och Hem komponeras och layoutas på
~80 ms (`first-composition` → `first-layout`), men splashen släpptes först
~150 ms senare, eftersom `contentReady`/`startupSettled` sattes i
`LaunchedEffect`, som körs efter nästa bildruta. Fixen sätter dem i
`SideEffect` (körning 50508699684, n=24):

| | A | B |
|---|---:|---:|
| destination-ready | 321 | 162 |
| splash-released | 404 | 220 |
| first-draw | 407 | 223 |
| Kallstart (TotalTime, median) | 1647 | 1368 |

Efter `first-draw` blockeras huvudtråden ~1,1 s och ~0,6 s i två bildrutor.
FrameMetrics: layout ~150 ms, draw ~35 ms, men COMMAND_ISSUE ~650 och ~550 ms
och lång väntan (`postAndWait`) på RenderThread. Perfetto (körning
50509911034): RenderThread `Drawing 1920×1080` 950 ms, `FillRectOp` ×218 =
660 ms, `CircularRRectOp` 245 ms, `TextureOp` 150 ms. Det är emulatorns
mjukvaru-GPU och överdriver kostnaden, men överritning kostar även på
Chromecastens Mali-G31. Nästa steg: A2f.

## A2f: överritning under Hem (2026-12-20, PR #127)

Hem målar en egen opak sida (`DesignLabBackground`) över hela innehållsytan.
Under den ritade skalet sidfärgen, `stageBackground` (gradienttextur + tre
ljus) och fönstret sin bakgrund, i varje bildruta. Nu hoppas de över på Hem,
och fönsterbakgrunden släpps efter första ritningen. Körning 50568671677
(n=24): kallstart 1236 → 1185 ms (−52 ms), `main-idle` 1498 → 1366 ms,
janky-bildrutor vid D-pad 55 → 44. Perfetto: `FillRectOp` 660 → 300 ms,
andra bildrutan COMMAND_ISSUE ~550 → ~130 ms. Kvar: första bildrutan ~600 ms
COMMAND_ISSUE (kortytor och rundade hörn), A2g.

### Vad som återstår i första bildrutan (Perfetto, körning 50568671677)

Huvudtråden gör nu bara ~150 ms eget arbete i första bildrutan
(`Compose:recompose` 34 ms, `measure` 29 ms, `Record View#draw` 14 ms) och
sover resten (`postAndWait`, 773 ms i tillstånd S). RenderThread lägger ~550
av sina ~710 ms på `shader_compile` med `cache_miss`, ett program per ny
ritoperation (FillRect 106 + 41 + 68, AAConvexPath 91, Texture 76, FillRRect
56, CircularRRect 41, DrawAtlasPath 39, AtlasText 38 ms). Emulatorn får cachemiss
vid varje kallstart, så den sparar inte shadercachen. En riktig enhet betalar
det bara vid första starten efter installation eller uppdatering. Se A2g.

### A2g del 1: ikonerna i första bildrutan som bitmappar (2026-12-22, A/B väntar)

Stigarna i Hems första bildruta är fem `OwnTVIcon` (sidhuvudet: REFRESH, EPG,
SEARCH; Twitch-rutan: HEADPHONES; kanalkortens favoritstjärna). Streckade och
konkava stigar rastreras i Skias stigatlas (`PathStencilCover` in i atlasen,
`DrawAtlasPath` ut). De ritas nu via `OwnTVIconRaster`: samma ritkod en gång på
CPU:n till en bitmapp i ikonens pixelstorlek, cachad per ikon, storlek och färg,
och sedan som bild (Texture). `tools/performance/summarize-trace.py` skriver nu
avsnittet `shader_compile on RenderThread` med antal slices, total tid och ett
program per rad, namngivet efter ritoperationen ovanför (t.ex. `FillRectOp`).
Jämför det avsnittet mellan A och B i jobbets `trace-summary.txt`.
