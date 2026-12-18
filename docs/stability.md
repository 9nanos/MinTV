# Stabilitet: kända kraschvägar (B1)

Lägesbild 2026-12-17, från `origin/main` (911a17f). Källor: PR #45, B7, mergade PR:er och commits
med fix/krasch/crash, issues (inga egna krasch-issues finns), äldre docs och en snabb sökning i
`app/src/main/java`. Uppdatera status här när en punkt fixas.

Status: **Fixad** (i main) · **Öppen PR #45** · **Pågår (Bn)** (arbete pågår i roadmap-punkt Bn) ·
**Öppen risk** (hittad, ingen åtgärd ännu).

## Kända kraschvägar

| # | Område | Symptom | Orsak | Status |
|---|---|---|---|---|
| 1 | Start, release-build | Appen kraschar direkt vid start (0.21.0-beta.1, Android 14-tv) | `VerifyError`: R8:s optimerare gav ogiltig bytekod i en stor inlinad Composable | Fixad i [#5](https://github.com/9nanos/mintv/pull/5) (`-dontoptimize`); optimering påslagen igen i [#16](https://github.com/9nanos/mintv/pull/16) efter ny CI-grind i [#15](https://github.com/9nanos/mintv/pull/15) (startar R8-builden två gånger, AOT-verifierar) |
| 2 | Start, Hem (v0.8 QA) | Krasch när kanalraderna fylls på Hem | `LazyRow`-nyckel `SwedishRowKey` (data class) gick inte att spara i `Bundle` (`IllegalArgumentException` i `SaveableStateHolder`) | Fixad (nyckeln är en `String`), se [min-tv-v08-startup-fix.md](min-tv-v08-startup-fix.md); täcks av `ProductionStartupTest` |
| 3 | Databasåterställning (`MainActivity`) | Krasch från återställningsskärmen när databasen inte går att öppna | `onStart`/`onResume`/synlighetslyssnaren läser ändå databasen | Öppen PR [#45](https://github.com/9nanos/mintv/pull/45) |
| 4 | Bildfrekvensbyte (`FrameRateController`) | Minnesläcka, aktiviteten hålls kvar (risk för OOM över tid) | `DisplayListener` avregistreras inte efter ett riktigt skärmbyte | Öppen PR [#45](https://github.com/9nanos/mintv/pull/45) |
| 5 | Multiview (`MultiviewState.clear`) | Hela gridden blir tyst när rutan med ljud tas bort | Ljudet lämnas inte vidare till nästa spelande ruta | Öppen PR [#45](https://github.com/9nanos/mintv/pull/45) |
| 6 | Live "nu visas" (`LiveViewModel`) | Kanaler visar för alltid "ingen guide" | `runCatching` fångar avbrott och sparar `null`; listor avbryter varandras hämtning | Öppen PR [#45](https://github.com/9nanos/mintv/pull/45) |
| 7 | Mina lag (`MinTvCompanions`) | Tom lista utan felmeddelande | `withTimeout` behandlas som avbrott | Öppen PR [#45](https://github.com/9nanos/mintv/pull/45) |
| 8 | Serier (`SeriesViewModel.openSeries`) | Fel säsong/avsnitt/fel visas för ny serie | Inaktuell laddning skriver över nyare | Öppen PR [#45](https://github.com/9nanos/mintv/pull/45) |
| 9 | Companion-server på LAN (OwnTV_Core) | Appen kraschar av en request från LAN, före PIN-kontroll | Negativ `Content-Length` i `CompanionHttpProtocol` | Pågår (B7): fix i 9nanos/owntv_core, sedan Core-bump i MinTV |
| 10 | CI/signering | Signeringsbygget stoppas ibland (inte appkrasch) | Tidsberoende `ExoLiveLadderTest` | Fixad i [#20](https://github.com/9nanos/mintv/pull/20) (Core) och [#25](https://github.com/9nanos/mintv/pull/25) (Core-pin) |

## Öppna risker (kodsökning)

Snabb sökning, inte en fullständig granskning. Inga `lateinit`, inga `GlobalScope` och inga
`StrictMode` hittades i `app/src/main/java`. De flesta `!!` (55 st.) kommer direkt efter en
null-kontroll, och nästan alla `require(`/`error(` ligger i avsiktlig validering inuti
`runCatching` (uppdatering, sportkällor). Nedan det som ser ut att kunna krascha.

| Område | Fil:rad | Risk | Status |
|---|---|---|---|
| Mer-sidan, VOD-lista | `features/more/MorePages.kt:360`, `:363`–`:364` | Hård cast `item as SeriesEntity` och `series!!` i `key`: ett tredje objektslag ger `ClassCastException`/NPE | Öppen risk |
| Massbyte av namn | `features/customize/BulkRenameDialogs.kt:284`, `:302`, `:316` | `editing!!` och `draft[...]` läses i `onSelect`-callback; har dialogen stängts eller listan krympt blir det NPE/`IndexOutOfBounds` | Öppen risk |
| Live-sök, fokus | `features/live/LiveScreen.kt:1465` | `results!!` läses efter `delay(60)` | Pågår (B2), låg risk |
| Hem, sportdata | `features/home/SportsModels.kt:88`, `SportsFetch.kt:40`, `:48`, `SportsDataStatus.kt:50` | `!!` på resultat/`retryAt`; skyddade i dag, sköra vid ändring | Pågår (B2) |
| Spelare, `player/` | `player/RecordingConflict.kt:46` | Egen `CoroutineScope` i `remember` som aldrig avbryts och saknar felhanterare: ett undantag i `manager.stop` kraschar processen | Pågår (B3) |
| Appomfattande scopes | `OwnTVApp.kt:46`, `di/AppModule.kt:98`, `features/update/MinTvUpdater.kt:51` | `SupervisorJob` utan `CoroutineExceptionHandler`: ett ofångat undantag i en `launch` kraschar appen | Pågår (B3) |
| Coroutines i ViewModels | 435 `viewModelScope.launch`, 651 `runCatching`, 73 `catch (Exception/Throwable)` | Samma mönster som #45 rad 6: `runCatching` runt suspend-anrop fångar avbrott; nätverksfel utan `catch` i `launch` | Pågår (B3) |
| EPG/XMLTV | Tolkningen sker i OwnTV_Core; appsidan `features/epg/EpgViewModel.kt`, `features/live/SwedishRowEpgStore.kt`, `features/settings/EpgSourcesViewModel.kt` | Trasig eller enorm XMLTV, fel tidszoner, saknade fält | Pågår (B4) |
| Processdöd/sparat tillstånd | 88 `rememberSaveable`, 2 `SavedStateHandle` | Samma klass som rad 2: ej Bundle-bara nycklar/värden; tillstånd som förutsätts finnas efter processdöd | Pågår (B5) |
| StrictMode | Saknas helt (även i debug) | Disk/nät på huvudtråden och läckor syns inte under utveckling | Öppen risk (B6) |
