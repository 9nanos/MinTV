# Min TV – långsiktig roadmap

Senast uppdaterad: 2026-12-21. Underhålls av Claude.

Den här filen är arbetskön för det schemalagda arbetet. Var tredje timme tas
**den första ogjorda punkten** (P0 före P1 före P2, uppifrån och ned) och görs
klar i en egen PR som mergas när all CI är grön. Punkten bockas sedan av här,
med PR-nummer.

## Regler för varje punkt

- En punkt = en liten, sammanhållen PR mot `main`. Är punkten för stor: gör
  första delen, bocka av den och lägg resten som en ny punkt direkt under.
- Följ `AGENTS.md`: kör bara relevanta tester lokalt, hela sviten i CI. Merga
  bara exakt det head-SHA där alla checkar är gröna. Ingen signering,
  distribution eller installation.
- Allt som kan påverka starttiden A/B-mäts före och efter (kallstart, median,
  n=16 på samma emulator och seedade data). Behåll ändringen bara vid vinst
  eller ingen skillnad, och skriv siffrorna i PR:en.
- Hårdkodade strängar fäller `verifyI18nLiterals`; använd strängresurser.
- Punkter som kräver ett annat repo (t.ex. OwnTV_Core) eller en fysisk
  Chromecast hoppas över tills de är möjliga och markeras ⏸ med orsak.
- Kolla först om punkten redan finns i appen (sök i koden och testerna). Finns
  den: bocka av den med belägg i stället för att bygga den igen.
- Hittas en ny bugg eller idé under arbetet: lägg den som en ny punkt i rätt
  spår i stället för att utöka den pågående PR:en.

## Pågår i andra trådar (rör inte)

Ägarens prioritet från 2026-12-21, i den här ordningen. Schemalagda körningar
tar inte dessa och hoppar över punkter i spåren nedan som krockar med dem.

1. **Omdesign av hela UI:t med flytande hyllor.** Allt ska göras om. Ägs av
   designtråden.
2. **Innehållet i hyllorna:** avdelare, titeltvätt, svenska grupper, dubbletter
   och tomma PPV-platser. Ägs av visionärtråden (PR #174).
3. **Fasta sportkanaler under TV:** kanalerna som visat ishockey (SHL, JVM med
   förmatcher), PGA-golf, dart-VM och längdskidor de senaste två veckorna bakåt
   och framåt, enligt tv.nu och tvmatchen.se, matchade mot IPTV-listan och
   alltid synliga i Sport under TV. Egen tråd.

---

## Spår A – Prestanda och starttid

- [x] **A2h (P1)** Hems första läsning väntade på igenkänning av alla kanalnamn (~600 ms med
  12 000 kanaler på CI-emulatorn). Lat kvalitetsetikett (#179, fully-drawn −147 ms),
  igenkänning på flera kärnor (#212, −224 ms) och igenkända namn sparade mellan starter i
  `noBackupFilesDir` med fingeravtryck av raderna, appversion och åtkomst (A2h-b, −360 ms).
  A2h-c: Hems första bild ritas från det senast verifierade biblioteket på disk, och den
  radkontrollerade läsningen byter bild bara om en kanalgrupp skiljer sig (fully-drawn −148 ms).
  Prövat utan vinst: förvärmning under första bilden, Hems indata vid processstart.
- [ ] **A2g (P2)** Första bildrutans ~600 ms på RenderThread är nästan bara
  shaderkompilering (`shader_compile`/`cache_miss` för ~9 program: FillRect,
  AtlasText, Texture, CircularRRect, FillRRect, AAConvexPath, DrawAtlasPath,
  PathStencilCover). Emulatorn sparar inte Skias shadercache mellan starter,
  så där betalas den varje gång. På en riktig enhet betalas den bara vid första
  starten efter installation eller uppdatering, men det är just då QA-versionen
  testas. Möjlig vinst: färre olika program i första bildrutan, till exempel
  att stigarna (vektorikoner och egna former: AAConvexPath, DrawAtlasPath,
  PathStencilCover, ~130 ms) ritas som rundade rektanglar eller bitmappar.
  Bekräfta med en Perfetto-spårning på Chromecast först.
  Del 1 (2026-12-22, A/B väntar): Hems första bildruta ritar fem ikoner som stigar
  (sidhuvudets REFRESH, EPG och SEARCH, Twitch-rutans HEADPHONES, favoritstjärnan
  på kanalkorten). De ritas nu en gång på CPU:n till en bitmapp i exakt pixelstorlek
  (`OwnTVIconRaster`, samma ritkod som `OwnTVIcon`) och sedan som bild, så de
  använder Texture-programmet i stället för stigprogrammen. Övriga ritningar i
  första bildrutan är rektanglar, rundade rektanglar (även `drawPath` av en
  rundad rektangel blir RRect i Skia), text och bilder; `CircleShape` är redan
  `RoundedCornerShape(50 %)` i Compose. `summarize-trace.py` listar nu varje
  `shader_compile` per ritoperation. Förväntat i Startup A/B-jobbets
  trace-sammanfattning: `DrawAtlasPathOp` och `PathStencilCover…` borta ur
  shader_compile-listan (2 program färre, ~40–130 ms RenderThread). Om
  `AAConvexPathOp` står kvar kommer den från något annat än ikonerna (del 2).

## Spår B – Stabilitet

- [ ] **B23 (P1)** ⏸ Frysdetektering i huvudspelaren (kräver riktig enhet och ström för att
  verifiera ett nytt ingrepp mitt i en film). Granskat 2026-12-20 (Core-pin `ad5b990`): live har
  `FrozenPictureLadder` (återanslut, ny avkodare, annan motor), `NoFrameWatchdog` och
  `LiveExoWatchdog`. Film/serier på mpv har `FilmWatchdog` för starten (aldrig öppnad, ingen
  metadata, ingen bild, fryst första bild), testad i `FilmWatchdogTest` (9 fall). Efter att bilden
  rört sig bevakas bara arkiv (`watchArchiveStall`: klocka stilla 10 s eller tappade bildrutor).
  Luckan är B23b.
- [x] **B23b (P1)** Film/serier saknar bevakning efter starten: en film vars klocka står still
  medan den "spelar" (inte buffrar, inte pausad) låg kvar på fryst bild. Nu laddar båda motorerna om
  på samma position efter 20 s stilla klocka (`FilmStallWatch` i mpv-spelaren, `checkFilmStall` i
  ExoPlayer), inom samma omladdningsbudget som nätverksfel (Core #142 + #217, pinnen i B31). Kontroll
  på riktig enhet står i #217.
- [x] **B24c (P2)** Kanaler-rutnätet (`LiveScreen`, #150) och avsnittslistan i Serier: felläge
  med "Försök igen" när de inte går att läsa. Avsnitten: ett läsfel i databasen kraschar inte längre
  via `stateIn` och lämnar inte laddningssnurran kvar för gott; `SeriesViewModel.retryEpisodes`.
- [x] **B29c (P1)** Delat tillstånd i appen: de 16 ställen där en `MutableStateFlow` ändrades utifrån
  sitt eget värde i två steg (Hem, Guiden, Film/Serier, Inställningar) använder `update {}`. Vakt:
  `StateFlowReadModifyWriteGuardTest` (appen; Core har samma vakt i B29b). Reservströmmen (F3) kunde byta
  två gånger på en gång när ett fel och ett långt hack kom samtidigt; nu ett byte i taget (`OneAtATime`,
  test `OneAtATimeTest`). När alla reserver fallerat får kanalen tittaren valde ett sista försök (det
  räknas som ett byte); en reserv som spelar stannar och blir ihågkommen. Hela förloppet testas i
  `ReserveRecoveryTest`.
- [x] **B30 (P1)** Kanalen ger aldrig upp: när livemotorn gett upp (8 försök eller 2 minuter) visar
  spelaren en lugn skylt med tiden för nästa försök i stället för felskärmen, och försöker själv igen
  (15 s, sedan var 30 s; en gång i minuten när fjärrkontrollen legat orörd i 10 minuter) tills kanalen
  spelar eller tittaren byter kanal. Varje försök öppnar samma ström igen, så leverantörens gräns för
  samtidiga anslutningar påverkas inte. Inspelningskonflikter, avkodarfel och trasiga filer behåller
  sin felskärm. Reservström (F3) byter först, nu även vid tappad anslutning när boxen är online
  (`ReserveStream.switchesWhenOnline`). `PatientRetry`, `PatientSign`, test
  `PatientRetryTest`. Säger leverantören att kanalen saknas i 30 minuter säger skylten att kanalen
  verkar vara borta, men provar ändå en gång i minuten (`PatientRetry.seemsGone`).
  B30b: förhandsvisningen på TV och i Guiden visade bara kanallogon på svart när motorn gett upp, och
  försökte aldrig igen. Nu kör den samma schema på samma ström och säger det i två rader
  (`PreviewPatience`). Bara när förhandsvisningen äger motorn, så helskärmen och rutan aldrig provar samtidigt.
- [x] **B31 (P1)** Varför hackar det? Vid andra avbrottet inom 5 minuter säger spelaren under
  snurran om orsaken är leverantören ("skickar för långsamt just nu, 2 av 8 Mbit/s", när
  anslutningen är kabel eller starkt wifi), wifi:t (svag signal och strömmen kommer för långsamt) eller
  boxen (strömmen kommer fram men bildrutor tappas), annars att orsaken inte går att mäta. Core:
  `DeliveryWindow` och `PlaybackEngine.deliveryReading()` (takten de senaste 16 s mot 40 s innan och
  deklarerad bitrate). App: `StallCauses`, test `StallCauseTest`. Bara ExoPlayer-motorn mäter; mpv ger
  "okänd".
- [x] **B28 (P1)** Skärmar som läser databasen direkt i en composable (Hems källor, synlighet och
  profil, Film/Serier-hyllans källor och anpassningar, seriesidans påminnelser) stängde appen om
  läsningen kastade. `Flow.loggingReadFailures(tag)` loggar och låter skärmen behålla sitt värde.
- [x] **B28b (P1)** Inställningarnas DataStore (`SettingsRepository`s flöden i Core) kastade i varje
  inställningsflöde när filen inte gick att läsa. Nu ger `IOException` standardvärdena
  (`defaultsOnReadError`, Core #202). Kommer in med Core-pinnen i B31. Samma pin tar med B29 (#204,
  `update {}` i delade register) och B29b (#208).
- [x] **B33 (P1)** Reservströmmen bevakade bara mpv, men live-TV spelar på ExoPlayer som standard:
  ett fel eller upprepade hack på ExoPlayer bytte därför aldrig version. Nu bevakas motorn som syns
  (`ReserveStreamSwitcher(player = ExoPlayer eller mpv)`). Kommer strömmen under 75 % av sin bitrate
  provas en lättare version först, närmaste steg ned (4K → FHD → HD → SD), eftersom ingen buffert
  hjälper då (`ReserveStream.lighterFirst`, `StallCauses.starved`).
- [ ] **B32 (P1)** Smart buffert för live-TV: en kanal som hackar upprepade gånger för att
  leverantören skickar ojämnt får 5 s, sedan 10 s förbuffring från nästa inställning, och appen minns
  det per kanal (krymper ett steg efter 6 timmar utan hack). Ingen reserv när strömmen kommer under sin
  bitrate. En kanal som ExoPlayer på boxen inte hinner med (tappar bildrutor) startar på mpv i 7 dagar.
  Friska kanaler har ingen förbuffring och zappar som förut. Användarens eget val gäller alltid.
  Core #218 (`SteadyBuffer`, `LiveRouting`), pinnen 6bab1cf; kvar: kontroll på tv.
- [x] **B34 (P2)** `runCatching` fångar allt, även avbrottet som skickas när man lämnar en skärm. Runt
  ett avbrytbart anrop (databas, flödets `first()`, `delay`) fortsatte arbetet då ändå: inaktuella
  resultat skrevs och fokus flyttades på en skärm som inte fanns. 22 ställen använder nu
  `runCatchingCancellable`; vakt-test `RunCatchingCancellationGuardTest`.
- [x] **B35 (P1)** En inställning som inte gick att spara (DataStore kastar `IOException` när filen
  inte kan skrivas, full disk) eller en databasskrivning från en knapp stängde appen, eftersom
  `rememberCoroutineScope().launch` skickar felet till kompositionen. Alla 49 skärm-scope är nu
  `rememberScreenScope(tag)`: varje start övervakas och loggas, appen stannar uppe och nästa tryck
  fungerar. Vakt-test `ScreenScopeTest`. Samma PR: E1d del 1 (Fyll från spellista visar läsfel med
  "Försök igen" i stället för "ingen spellista har en guide").
- [x] **B36 (P1)** En läsning av databasen eller inställningarna direkt i en skärmeffekt
  (`LaunchedEffect`/`produceState`) stängde appen när den kastade: djuplänkar från hemskärmen,
  menyredigeraren, Hem-inställningarna, TV-rutnätets kanalval och Lägg till källa. Nu hanterar varje
  effekt sitt fel (`readOrNull`, `runCatchingCancellable`, `loggingReadFailures`) och visar ett
  rimligt standardläge. Vakt-test `EffectReadGuardTest`. Del 2 (#259): samma sak för värden som
  hämtas via en ViewModel (`x = vm.läs(…)`): Film/Serier "i historiken" och TMDB-namnet, Guidens
  serieregel och rader, starta-om-knappen i spelaren, Hem-appens kanalkoll, TV-rutnätets redigering och
  Sportens lagsök (nätverk). Vakten ser nu även dessa. Del 3: flöden som byggs för en skärm och samlas direkt
  (`remember { vm.läs(k) }.collectAsState…`, B28) fick `loggingReadFailures`: Hem-kanalvalen, källornas
  antal och synk, EPG-källornas synk, Film/Serier-anpassningar, sportpåminnelser, matchställning, lagsidan
  och målnotiserna i spelaren. Ny vakt `rememberedFlowsHandleTheirOwnReadFailures`.
- [ ] **B38 (P1)** En lång tittarkväll. Kodgranskning: lyssnare, mottagare och timers i appen och
  spelarmotorn avregistreras; förhandsvisningen sparar kanalen när appen göms och öppnar den igen vid
  uppvaknande, även en kanal motorn gett upp; nätet tillbaka väcker en kanal som gett upp. Minnestestet
  (Memory soak) gör nu i varje varv även viloläge → uppvaknande och 20 s flygplansläge medan en kanal
  spelar, och fäller körningen om kanalen inte spelar igen inom 30/60 s. Första körningen: kanalen
  spelade igen 33/33 gånger efter båda. Men native heap växer 42 → 78 MB på 30 min, och main utan de nya
  stegen växer lika (66 → 88 MB; 2026-12-21: 38 → 41). Alltså inte viloläget utan något nytt sedan dess.
  Bildcachen var bara 2–4 MB, så det är inte den: native heap minus cache ligger
  på ~42 MB i sex varv, hoppar till ~90 MB i varv 7 och kryper sedan till ~100 MB. Ett engångshopp passar
  med att mpv startar (dess demuxer-cache ligger i native heap) när SteadyBuffer lärt sig att ExoPlayer
  inte hinner med på emulatorn. Soak-raderna skriver nu om libmpv är laddad, så nästa körning visar det.

## Spår C – Funktioner

- [x] **C1 (P1)** Sport: "Pågår nu" med ställning för bevakade lag på Hem
  (efter #43). Matchkortet på Hem visar kommande/pågår/slut; live-ställning och
  period saknas i datan (bara sparat slutresultat), se C16.
- [ ] **C16 (P2)** Live-ställning och period i matchkortet. Utrett 2026-12-20:
  ingen befintlig källa ger det för SHL/HA. swehockey-schemat har bara
  slutresultat (och all ställning tolkas som slut), kvoten är 12 anrop/2 h, och
  ESPN (live, period) täcker bara NHL/OS. Kräver en ny live-källa för SHL/HA
  (t.ex. swehockeys Live/GameSummary-sida, villkor och anropstakt att godkänna),
  ett pågår-läge med ställning i `SportFixture`, och hämtning bara när Hem syns
  och en bevakad match pågår (högst 1/min).
- [x] **C8 (P1)** Kom ihåg valt ljudspår och undertext per kanal (t.ex.
  originalljud eller svensk text), så att valet inte måste göras om varje gång.
  Spelaren minns redan språket per ström; ett val på en Min TV-kanal kopieras nu
  till kanalens andra strömmar (HD/FHD, andra källor) (`LogicalTrackMemory`).
- [x] **C9 (P2)** Snabbmeny vid långt OK-tryck på en kanal eller ett program:
  favorit, dölj, påminn, spela in, på ett ställe. Del 1: Håll OK i TV-flikens
  kanalrutnät öppnar menyn (Titta, Välj källa, favorit, påminn om nästa program,
  spela in, dölj) som Stage-popup (`ChannelQuickMenu`, test
  `ChannelQuickMenuDeviceTest`). Program i guiden har redan sin meny (Håll OK i
  guiden: titta, från början, favorit, spela in/serie, `GuideCore`). Håll OK på Fortsätt titta
  och i Sök är oförändrat.

- [x] **C10 (P1)** Lagsidan: en match som bara beskrivningen namnger
  ("Hockeylördag", lagen i beskrivningen) söks bara när ingen titel namnger
  laget. Har Färjestad en match eller repris med lagnamnet i titeln saknas
  därför lördagens match i raden så länge den titeln finns kvar. "Senaste match" minns inte
  heller sådana matcher. Belägg: `LagsidanReleaseGateTest`. Tänk på kostnaden
  (beskrivningssökningen läser upp till 12 kanaler × 600 rader).
  Klart 2026-12-19: beskrivna matcher söks alltid, en gång per läsning för alla lag.

- [x] **C11 (P1)** Titeln äger tittandet: koppla favorit, historik och framsteg
  till TMDB-id (plus säsong/avsnitt) vid säker matchning, med leverantörens rad
  som reserv, så att inget försvinner när leverantören byter URL eller id.
  Underlag: `docs/vision/katalogen-del2.md`. Del 1: Cores `TitleIdentity` och
  `UserDataResolver.locateByWork` (core #109, app #111). Del 2 (#126) och del 3
  (#225): en följd titel som leverantören tagit bort står kvar som "Inte hos
  leverantören just nu" (`FavoriteShadow`, bara efter en lyckad synk).
- [ ] **C12 (P1)** Veckan i din katalog: rad och Hem-kort med nya filmer,
  nya avsnitt i dina serier och bevakade titlar sedan senaste besöket.
  Raden NEW_SINCE finns (#114). Del 2: nya avsnitt i serier du följer leder raden, även när de kom
  före senaste besöket (högst 7 dagar gamla, `PosterBadge.NewEpisodes`). Kvar: Hem-kortet.
- [x] **C13 (P2)** Seriehälsa: märke för saknade avsnitt och säsonger jämfört
  med TMDB, och bevaka saknad säsong. Del 1: raden "Saknas hos leverantören"
  på seriesidan (`SeriesHealth`). C13b: knappen "Bevaka säsong N"
  (`SeasonWatchStore`); Serier tittar efter säsongen högst var 6:e timme via
  avsnittscachen och visar "Nu finns säsong N" i "Nu i ditt bibliotek".
- [ ] **C14 (P2)** Profilens lins: språk- och versionsval per profil som väljer
  bästa kopian per titel; dolda kategorier döljs även i sökningen. Sökningen
  döljer redan dolda kategorier (Cores `SearchReader`). Del 1 klar: `CopyLens`
  läser språk- och kvalitetstaggar ("SE|", "4K|", [MULTI]) och låter kopian på
  profilens språk (spelarens ljud- och textspråk, sedan appens) leda i Film- och
  Serier-raderna. C14b del 1: i sökträffarna står en titels kopior ihop med
  profilens bästa kopia först. C14 rutnätet: Alla filmer visar varje film en
  gång (`GridCopies`, titelsignatur + år, första synliga kopian) och antalet
  räknar filmer, inte kopior. Kvar: att läsa Cores
  `providerLanguage`/`qualityRank` (Core saknar "SE" bland språkkoderna).
  Dessutom 2026-12-20: dolda, låsta och (barnprofil) vuxenkategorier döljs
  även i Söks kurerade listor och populära kanaler. Serier: Alla serier visar också varje serie en gång
  (samma `GridCopies`, titelsignatur + år) och antalet räknar serier. Kvar: versionsval per profil.
- [ ] **C17 (P2)** Kvällens kanal (`docs/vision/mintv-2027.md` §5). Prototyp del 1
  (bara QA, `BuildConfig.EVENING_CHANNELS`): fliken "Kvällens kanaler" i TV-skärmen
  visar "Ikväll för dig", "Skräck" och "Svenskt" ur den lokala filmkatalogen med
  nu/sedan och minuter kvar; OK startar filmen på beräknad position, "Se från början"
  från 0. Tablån är `EveningSchedule` (seedad blandning från fast epok), test:
  `EveningScheduleTest`, `EveningChannelsTest`. Del 2: rad på Hem (QA), sist på Hem,
  läses först när huvudtråden blivit ledig (`EveningHomeRow`, test `EveningHomeRowTest`). Raden är borttagen från Hem
  2026-12-22: Hem ska rymmas på en skärm utan att man bläddrar (ägaren); kvällskanalerna finns i TV-fliken.
  `ProductionStartupTest` fäller om Hem går att bläddra nedåt i 1080p (premiumfixturen).
  Del 3 (QA): spelaren vet att filmen kommer från en kvällskanal (`EveningPlayback`-session,
  sätts av kanalrutan i fliken och på Hem, rensas av varje annan filmstart); spelarens
  överlägg visar kanal, "Nu: … · X min kvar" och "Sedan: …" och har "Se från början";
  när filmen tar slut startar nästa film i tablån från 0; kanaluppspelning skriver
  varken historik eller Fortsätt titta-position (`MovieViewModel.saveProgressNow`/`play`).
  "Se från början" (i spelaren och i fliken) räknas som vanlig tittning. Test:
  `EveningPlaybackTest`. Del 4 (QA): CH+/CH− (och mediaknapparna nästa/föregående) i
  spelaren zappar mellan kvällskanalerna medan en kanalsession pågår, med varv runt;
  nästa kanals film startar på beräknad position som ny session (`EveningRules.zap`,
  `EveningChannels.neighbour`). Utan session eller utan annan kanal: oförändrat. Upp till
  två årtiondekanaler ("80-talet", "2000-talet") efter de övriga, ur filmens år (`year`,
  annars `parsedYear`), minst 8 filmer var, de med flest filmer. Tillbaka från spelaren
  landar fokus i fliken på kanalen som spelades sist (även efter zapp). Test:
  `EveningChannelsTest`, `EveningPlaybackTest`. Del 5 (QA): kanalerna i guiden, som sista
  rader under "Alla kanaler" utan sökning, med guidens egna rader, celler, markör och
  fokus (`GuideRowStrip`, delad med vanliga rader). Programmen är tablåns filmer i guidens
  fönster (`EveningSchedule.between`, beräknas när raden komponeras); kanalerna läses via
  `EveningChannelStore` på IO först när guidens egen laddning är klar. OK på filmen som går
  nu startar kanalen som i fliken (session, beräknad position, spelaren som film); OK på
  andra program gör ingenting, ingen meny eller dagsida. Test: `EveningScheduleWindowTest`,
  `GuideEveningRowsTest`. Del 6 (QA): Tillbaka från spelaren när filmen startades från en
  kvällsrad i guiden landar fokus på samma kvällsrad (via `EveningPlayback.lastPlayedKey`)
  och cellen som går nu; fokus på kvällsrad följer nyckeln, inte index, så en omladdning med
  annat antal kanaler flyttar inte fokus fel (`guideEveningRowIndex`, `guideFocusIndex`, test
  `GuideEveningRowsTest`). Del 7 (QA): Ikväll för dig personlig: smakprofil av profilens
  filmkategorier viktade efter favoriter (3), sedda till slut (2) och annan historik (1) ur
  `favorites`, `watch_history` och `playback_progress` (tre frågor, LIMIT 200); osedda och
  ej påbörjade filmer ur de starkaste kategorierna i andelar efter vikt, resten senast
  tillagda. Färre än 3 sedda/favoriter: senast tillagda som förut. Urvalet fryses per profil
  och kvällsdygn (brytpunkt kl 05) som stabila nycklar i SharedPreferences, så tablån står
  still hela kvällen; filmer som försvunnit eller dolts tas bort vid läsning (flyttar då
  tablån). Bara när kvällskanalerna läses, på IO, utan nätverk (`EveningTonight`, test
  `EveningTonightTest`). Del 8 (QA): ▲/▼ zappar mellan kvällskanalerna i filmspelaren när
  en kanalsession pågår och kontrollerna är dolda, precis som CH+/CH− (▲ nästa, ▼ föregående,
  varv runt, samma kanalbyte-feedback; omvända kanalknappar och spelarknapparnas val för ▲/▼
  gäller som för live). Med kontrollerna synliga, utan session eller utan annan
  kanal: oförändrat (`EveningRules.zapForKey`, test `EveningPlaybackTest`). Del 9 (QA):
  Ikväll för dig visar "För att du gillar <kategori>" bredvid kanalnamnet när filmen som går
  valdes ur smakprofilen (kategorierna fryses med kvällens urval; påfyllda nyheter får ingen
  rad). En film som setts klart på en kvällskanal (från första halvan) hålls borta från den
  kanalen i 7 dagar, räknat till kvällsdygnets början så att tablån står still; en kanal som
  då får för få filmer släpper tillbaka sedda (`EveningSeen`, test `EveningSeenTest`). Kvar: utseendet
  på Hem/TV/guide (designtråden), och att slå på i standard.

## Spår D – Tester och kvalitet

- [x] **D4 (P1)** Instrumenterade D-pad-tester: Hem → kanal → Tillbaka ger
  samma fokus. `HomeChannelBackFocusTest` (#62): testets skal gav toppraden en tom
  `onEnterContent`, så ▼ fastnade på fliken; skalet går nu in via Hems ingångskrok.
  Grön i home-device-regressions. #62 lägger också till
  `ProductionStartupTest#remoteOnlyJourneyKeepsFocusOnEveryMainTab` (alla sex flikar,
  bara D-pad och Tillbaka, i riktiga appen).
- [ ] **D5 (P2)** Skärmdumpstester för Hem, TV och Sport i 1080p och 720p.
  Del 1: infrastruktur med Compose Preview Screenshot Testing (layoutlib, egen
  källmängd `src/screenshotTest`, inget Robolectric); rådgivande workflow
  `screenshots.yml`. Del 2: komponentbilder enligt designtrådens lista (StatePanel,
  TvStatePanel, platshållarrader, StageButton/Tile/Poster, TvCard, ChannelCard,
  DashboardAction, SwedishChannelRow, Lagsidans TeamMatchRow, MatchScorecard) i mörkt
  tema, ljust och bärnsten för ett urval och fontskala 130 % för rader; påhittad data.
  Del 3 (2026-12-27): etiketterna från E12c och menyerna (`StageLabelScreenshots.kt`). Del 4: en hel inställningssida i 1080p och 720p (`SettingsScreenshots.kt`); granskningen hittade att en inaktiv rads värde stod kvar i accentfärg (nu nedtonat som titeln). Se docs/testing/screenshots.md. Kvar: hela vyer efter PR 196 och Levande hyllor
  steg 2, spelarens OSD, fokuserade lägen (kräver interaktionstest eller
  `focusedLook`), 720p, D7d.
- [ ] **D7d (P2)** Skärmdumpstest av Lagsidans rad i 1080p och 720p (efter D5).
- [ ] **D8 (P1)** Fokusrevision: automatiserad D-pad-genomgång av alla flikar
  och dialoger som larmar när fokus försvinner eller fastnar.
  Del 1 (#62): `remoteOnlyJourneyKeepsFocusOnEveryMainTab` går igenom alla sex
  flikar med bara D-pad och Tillbaka och larmar om fokus försvinner, hamnar på fel
  flik eller om Tillbaka kräver mer än ett tryck. Kvar: dialoger och undersidor.
  Del 4 (#223): resorna `series-onair-1080p` och `ask-mintv-1080p` (seriesidans
  tablåknapp → fokus på kanalen i TV-fliken; Sök → film → Tillbaka till Sök).
  Lagsidan-resan (`lagsidan-remote-1080p`) lyftes ut ur #223 eftersom det först var oklart
  om felet låg i testet eller appen. Orsaken visade sig vara testdatan (kanalens id krockade
  med fixturens kanaler); rättningen läggs i en egen PR efter pausen.
- [x] **D11 (P2)** Höj täckningen vidare (6,4 % vid D1) med fokus på EPG-tolkning
  och källval/reservkällor i spelaren.
  Del 1 klar 2026-12-21: `XmltvParserReadsTest` (14 tester) kör Cores riktiga XMLTV-läsare på
  välformade flöden: kanalnamn och logga (bara http/https), kanalfiltret (skiftläge och mellanslag),
  titel/beskrivning och detaljraden (kategorier, år, längd, åldersgräns, avsnitt). Källval/reservström
  hade redan tester (`ReserveStreamTest`, `ChannelReliabilityTest`). Del 2 klar 2026-12-23 (se Klart).
  Del 3 klar 2026-12-27: tablåsynkens fönster och rensningsregel i Cores `GuideWindow` med
  `GuideWindowTest` (10 fall, Core #252, oförändrat beteende); appens Core-pinne → 6f397eb.
- [x] **D12 (P1)** Bugg: TV-guidens dagetikett räknar 24-timmarsdygn, så vid
  sommartidsbytet visas morgondagen som "Idag" (`guideDayOffset`, test med
  `@Ignore` i `GuideDaysTest`).
- [x] **D13 (P2)** Bugg: `catchupDays = 0` ger 1 dags arkiv i guiden men 7 dagar
  på dagsidan och i Live TV (test med `@Ignore` i `GuideWindowTest`).
- [x] **D14 (P1)** Bugg: när Hem inte kan läsa lokal data ser det ut som ett tomt
  bibliotek, utan felindikation och utan nytt försök (`smartHomeReadFailed`).

## Spår E – UI

Från UI-researchen i `docs/design/ui-research-tv-appar.md` (PR #51).

- [x] **E1 (P1)** Gemensamt tomt läge, felläge och offlineläge (en `StatePanel`)
  som används på alla skärmar. Del 1: `ui/components/StatePanel.kt` (titel 26, brödtext 22,
  meta 20, upp till två knappar, märke för fel/offline) i TV-guiden, Nedladdningar/Inspelningar,
  Mer (favoriter, historik) och Sport-kalendern.
- [ ] **E1c (P2)** Resten av tomlägena till `StatePanel`: undertextpopuperna (`Message`, upp
  till tre knappar: designfråga) och kategoritomläget i Film & serier (bara efter ägarens ord).
  Kanalsökningen (del 1), EPG-matchningen (del 2) och arkivet (del 3) är klara.
- [ ] **E1d (P2)** Fler dialoger som läser med `runCatching { … }.getOrDefault(emptyList())` visar
  ett läsfel som en tom lista (och slukar avbrott). Del 1–3 klara. Kvar: undertextvalet i
  snabbmenyerna för Film och Serier (bara efter ägarens ord). Övriga träffar är bakgrundsläsningar
  utan dialog.
- [x] **E1d del 1 (P2)** Inställningar › EPG-källor › "Fyll i från spellista": ett läsfel visar ett
  felläge med "Försök igen" i stället för "Ingen av dina spellistor tillhandahåller en EPG-webbadress",
  och att stänga väljaren avbryter läsningen. PR #240 (samma ändring som schemalagda #239).
- [x] **E1d del 2 (P2)** Installationsguiden, steget Lägg till innehåll: ett läsfel dolde kortet
  "Befintliga". Nu står kortet kvar och steget visar felläget med "Försök igen". Gemensam
  `readOrNull` (fel → null, avbrott kastas vidare), test `ReadOrNullTest`. Core-pinnen till 2f622a2
  (smarta bufferten på mpv, #241).
- [x] **E1d del 3 (P2)** Spelarens "Senast sedda": en tom lista eller ett läsfel öppnade ingenting, men
  kontrollerna blev ändå döda för den osynliga listan och Tillbaka lämnade spelaren. Nu visas en ruta
  med "Inga sedda kanaler än" eller läsfel med "Försök igen" (`historyOverlay`, `HistoryOverlayTest`). Samma PR: Hem-hjältens
  förloppsrad kraschade på ett program utan längd (start = slut gav 0/0 = NaN, som `progressSemantics` kastar på).
- [x] **E2 (P1)** Fortsätt titta enligt Googles Watch Next-regler, med Ta bort
  på långtryck (hänger ihop med C4). Ta bort på håll-OK klart i våg 2 av spår C;
  trösklarna 2 min påbörjat / 3 min kvar (eller ≥95 %, Cores gräns) = färdigt.
- [x] **E3 (P1)** Matchkort i Sport med lägena kommande, pågår och slut
  (hänger ihop med C1).
- [x] **E4 (P1)** En fokusstil per komponenttyp enligt `docs/design/riktlinjer.md`. Del 1:
  Stage-komponenterna och guidens celler utan glöd/skugga vid fokus, ringen följer inställningen
  Fokusmarkering (standard 3 px), lyft 1,02 (knappar) och 1,05 (affischer, avsnitt).
  Hem: `DashboardAction` fylls med användarens accent och textfältet i `MinTvCompanions` får
  fokusram i fokusfärgen och vald bredd (förut fast `MinTvTeal`).
- [x] **E4b (P2)** Resten av `MinTvTeal` som fokus/knappfärg: `SmartAction` på Hem fylls med
  användarens accent (fokus = ringen). Railens kantglöd (`StageRail.RailEdgeGlow`) hör till den äldre
  sidorailen som Min TV inte visar, så den lämnas.
- [x] **E5 (P2)** TV-guiden: visa Till nu bara när man scrollat bort, plus
  minuter kvar (hänger ihop med C3). Nu markeras när guiden lämnat nu, och
  "X min kvar" visas på pågående program (våg 2 av spår C, 2026-12-18).
- [x] **E6 (P2)** Platshållare utan shimmer. Ingen shimmer finns i appen; stilla platshållare
  (`OwnTVPlaceholderRows`) i TV-guiden, Kanaler, Sport-kalendern och nu programsidan för en dag.
  Kvar med spinner: avsnittslistan i Serier (Film & serier, rörs inte utan ägaren).
- [x] **E7 (P2)** Profil och inställningar som meny plus panel. Fanns redan (Min TV 0.21): toppfliken
  Profil öppnar Inställningar med en kategorimeny till vänster (`SettingsCategoryMenu`, fem sektioner i
  `SettingsSection`) och sidan till höger (`StageSettingsPage`); Byt profil och Nedladdningar är rader i
  Profil, Tillbaka går rad → kategori → toppmeny (`SettingsScreen`, `BackHandler` + `nativeBack`).
  Testas i `NativeV011PresentationTest` (settings-section-*). Den äldre `MoreScreen` nås bara från
  den gamla sidorailen.
- [x] **E9 (P2)** Programsidan för en dag (`ProgrammeDayPage`) på typskalan: 13–17 px upp till 18/20,
  listtitel 22, öppnat program 26, sidrubrik 36, beskrivning 22; markerad rad har ram i `stageAccent.focus`.
- [x] **E10 (P2)** Inställningarnas kategorimeny (`SettingsCategoryMenu`) har `Role.Tab`, så
  TalkBack läser vald kategori som vald flik i stället för markerad kryssruta. "Aktiv" 16 → 18 px.
- [x] **E8 (P2)** Tillbaka-tester för TV-guiden och Sport (hänger ihop med D4). Del 1: programsidans
  tangenter är en ren funktion (`DayPageKeys.kt`) med enhetstester: Tillbaka går knappar → program →
  stänger sidan, utan att flytta programmet.
- [x] **E11 (P2)** Ett utseende för korta meddelanden över bilden: `ui/components/OsdToast.kt` (20 px,
  en rad, 80 % svart platta, radie `StageRadii.Plate`). Reservströmmens "Bytte till reservström" använder den;
  introhoppets "Hoppade över introt" (#152) ska göra samma.
- [x] **E12 (P2)** Typskalan i fler Min TV-vyer: Kvällens kanal ("Nu:"-titeln 24 → 26, övrigt `TvType`),
  Sökraden (titel 22, rad 20, FILM/SERIE-märket 13 → 18), Mer (profilrad 20, "Byt profil" 18), Kanaler
  (EPG-förskjutningens hjälptext 15 → 20) och guidens matchsammanfattning (16 → 20).
- [x] **E12b (P2)** Typskalan i Inställningar, Mer-sidorna och Nedladdningar (del 1, #215, 2026-12-22): all text
  under 18 px i `SettingsStage.kt`, inställningsskärmarna under `features/settings/` (utom den skalade
  förhandsvisningen `SettingsLivePreview`), `MorePages.kt` och `DownloadsScreen.kt` lyfts till minst 18
  (etiketter, rubriker, statusrader) och hjälptexter till 20 (radavstånd 27 → 30). Listetikettens höjd 26 → 30
  (används även i Inspelningar). Rör inte Hem, Film/Serier, Sport eller guiden (designtrådens kommande PR).
- [x] **E12c (P2)** Resten av texten under 18 px: Sport (ligor, kalender, tabell, match), guidens tider
  (`GuideStage`, `GuideCore`), delade Stage-komponenter (`StageComponents`, `StagePopup`, `StageControls`),
  spelarens HUD, uppdateringsdialogen, synkchipet, Live-scenen och installationsguiden. Samordna Sport och
  guiden med designtråden; kolla fasta höjder skärm för skärm. Del 1 (2026-12-27): uppdateringsdialogen,
  uppdateringsrutan, synkchipet och installationsguiden (stegetiketten, valkortens text 16 → 18 med radavstånd
  26, fjärrinställningen, "+N" och förhandsvisningens etikett) har nu minst 18 px; inga fasta höjder var för
  små. Del 2: Live-scenen (kanalnummer, enkelströmsrutan, tid kvar, tipsraden, kategoriräknare) och
  inspelningsdialogen till 18 px; spelarens HUD hade redan inget under 18. Sport och guiden gjordes i #228.
  Del 3: delade Stage-komponenter (`StageComponents`, `StageControls`, `StagePopup` compact) till minst 18 px,
  märken och räknare som Label 18/700 (taggens luft 3 → 1 px, spellistmärket 22 → 28 px, spec-chippet 5 → 3 px),
  gruppetiketter 18/800. Avstämt med designtråden; Hem-testet i 1080p fäller om Hem börjar skrolla.
- [x] **E8b (P2)** Instrumenterade Tillbaka-tester: Guide → program → Tillbaka landar på samma cell,
  Sport → match → Tillbaka på samma kort (efter D4, som visar hur skalet testas i CI).
  Del 1 (Guide): `ProductionStartupTest#guideProgrammeBackLandsOnTheSameCell` i riktiga appen med
  premiumfixturen: Guide-knappen → ▼ till en kanalrad som inte är först → ▶ till en annan programcell än
  den guiden öppnade på → Info öppnar programsidan → Tillbaka landar på samma kanalrad och samma program,
  och ▼/▲ visar att fokus är levande. Körs i production-startup-regressions (`guide-back-1080p`, krävs).
  Del 2 (Sport): `ProductionStartupTest#sportMatchBackLandsOnTheSameCard` med ett lokalt sportflöde
  (SportsSource byts i Koin, en följd liga, tre matcher i kväll): Sport → ▼ till ett matchkort → ett annat
  kort → OK öppnar matchsidan → Tillbaka landar på samma kort, och ▲ visar att fokus lever
  (`sport-back-1080p`, krävs). Matchkorten har taggen `sport-match-<nyckel>`, matchsidan `sport-match-page`.
  Nya testTags: `guide-row-<kanal-id>`, `guide-programme`, `guide-programme-page`. Sportnavets
  återställning efter en match försöker nu igen när `requestFocus()` svarar false (som Kalendern).

## Spår F – Vision 2027

Idéerna i `docs/vision/mintv-2027.md`, uppdelade i första leverans. Varje punkt
ska fungera bra på Chromecast with Google TV (ingen ny I/O vid fokus).

- [x] **F1 (P1)** Levande hyllor, steg 2: kontextmärken på brickan ("Ny",
  "Nytt avsnitt") och raden "Nytt sedan ditt senaste besök". Bygger på #64. Raden kom i #114 (C12).
  Märkena (`features/discovery/PosterBadge.kt`): högst ett per affisch i övre högra hörnet, 18 px, ingen
  animation. "Ny" = tillagd sedan förra besöket, högst 7 dagar, inte sedd. "Nytt avsnitt"/"3 nya" = serie
  i historiken vars stämpel flyttats efter senaste tittningen; antalet från cachade avsnitt som sänts efter det.
- [ ] **F2 (P1)** En film, en bricka: visa samma verk (TMDB-id + år) som en
  bricka överallt, välj bästa versionen efter profilens språkval, övriga
  versioner på långtryck. Osäkra matchningar slås aldrig ihop. (Tvättade
  titlar på affischerna är klart, F2 del 1.) Del 2: Sök visar ett kort per verk
  (`SearchCopies`, titelsignatur + år som rutnätets `GridCopies`; profilens bästa kopia, "3 versioner" på
  raden, håll OK listar kopiorna). Film-landningen hade det redan (`DiscoveryCard.variants`). Del 3: filmsidan har
  knappen "3 versioner" bredvid Spela upp (`FilmSeriesReader.copies`, en indexerad läsning, profilens bästa först).
- [x] **F2b (P2)** Tvättade titlar även på detaljsidan, i Fortsätt titta, i
  sökträffarna och i spelarens titelrad (`VodTitles.display`). Del 1:
  detaljsidorna (rubrik, menyer, listvy), Fortsätt titta, spelarens titel
  för film och serie samt extern spelare. Lagrade titlar (historik) orörda.
  Del 2: film- och serieträffarna i Sök.
- [ ] **F3 (P1)** Osynlig reservström: lista likvärdiga strömmar per kanal
  (samma EPG-id eller tvättat namn) och byt tyst efter 3 s stillastående bild,
  med etiketten "Bytte till reservström". Aldrig två strömmar samtidigt.
  Bygger på B23 (frysdetektering). Del 1 (prototyp, bara QA-bygget): när
  strömmen fallerar (Channel/StreamLink/NotStreaming, stående i 2 s) byter
  `ReserveStreamSwitcher` till en annan version ur `ChannelVersions`, högst två
  byten per vald kanal, och minns vilken version som höll. F3b: byte även
  vid buffring (`StallWatch`: en stopp på 15 s, eller 3 stopp på minst 2 s inom
  90 s; öppningen räknas inte, aldrig utan uppkoppling). Kvar som F3c: byte vid
  frusen bild med rullande klocka, och på i Stable efter QA-test. F3c del 1:
  Core `LivePreviewEngine.frozenPictures` (#166, mergad); vid tunens andra frysning
  byter `ReserveStreamSwitcher` version (innan motorn ger upp ExoPlayer).
- [ ] **F4 (P2)** Matchen hittar dig: koppla eventkanaler som "PPV 3:
  Färjestad – Frölunda 19:00" till matchkalendern vid import, så att matchkortet
  visar "Se på PPV 3". Bygger på Mina lag på TV.
- [ ] **F5 (P2)** Kvällens kanal: egna linjära kanaler ur VOD-biblioteket
  ("Skräck", "Svenskt", "Ikväll för dig") med uträknad tablå och "Se från början".
- [x] **F6 (P1)** Serier som följer dig: raden "Nya avsnitt" för serier i
  historiken, och avsnittstext och stillbild från TMDB när leverantören saknar
  dem (hänger ihop med E2). Fanns redan: raden i `NewEpisodeSelection` /
  `NewEpisodesRow`; seriesidans avsnittslista och rutnät läser hela säsongen
  ur TMDB-cachen (`SeriesViewModel.seasonEpisodeMeta`: cache direkt, en
  säsongsbegäran först efter dröjning och bara för ofullständig säsong, inget
  när metadata är avslaget) och `SeriesScreen` fyller tom avsnittstext med
  TMDB:s (leverantören vinner utom i läget TMDB först) och stillbild via
  `episodeStillUrl`; avsnittets detaljkort (`buildEpisodeDetails`) och Hems
  hjälte för serier gör samma reserv.
- [x] **F7 (P2)** Fråga MinTV: röstsök som förstår "något kort och roligt" och
  "svensk thriller" med lokala regler över metadata, utan moln-AI. Del 1:
  `AskMinTv` tolkar genre, årtionde/år, språk, betyg ("bra"), "kort" och
  "med <namn>"; `AskReader` gör en avgränsad SQL-fråga per sektion och Sök
  visar svaren (två eller fler önskemål först). F7b: svaren på ett önskemål
  med två eller fler delar får rubriken "Fråga MinTV · n" överst i Sök. Kvar
  som F7d: tolkningen visad som filterknappar som går att slå av. F7d klar (#236):
  knapparna "Från 1990", "1990–1999", "Betyg 7+" och "Korta" efter typfiltren. Genrerna
  bygger på sparad TMDB-data, som `GenreFill` (#257) fyller på i bakgrunden.
- [x] **F7c (P2)** Fråga MinTV läser "1900-talet" och "2000-talet" som
  århundradet (1900–1999, 2000–2099); "2000-talets första decennium",
  "00-talet" och engelska "2000s" är decenniet. Testat i `AskMinTvTest`.

- [ ] **F8b (P1)** Lärd introhoppning ur QA: prova på riktig TV med en serie på
  både mpv och ExoPlayer (två egna hopp, tredje avsnittet hoppar själv, ett
  steg bakåt glömmer serien) och slå sedan på den i Stable.
- [ ] **F9 (P2)** Kanalens pålitlighetsminne: fel och buffring per kanalversion
  sorterar Källor och reservordningen. Del 1 (QA): `ChannelReliability` +
  `ChannelReliabilityStore` minns 14 dagar per version (håller/buffrar/fel),
  reservströmmen väljer stabilaste först, Källor sorteras och visar "Brukar
  hålla"/"Brukar strula". Kvar: släppa ur QA efter ett par veckors användning,
  ev. visa i kanallistan.
- [ ] **F10 (P2)** Serien i tablån: "I tablån i kväll" för serier du följer,
  med påminnelse eller catch-up. Del 1+2 (QA, #153): seriesidan visar
  "21:00 på SVT1"/"Nu på SVT1" (strikt titelmatchning, `SeriesOnAir`) och
  "Påminn mig". Kvar: Hem-raden "I tablån i kväll".
- [ ] **F11 (P2)** Guidens klocka rättar sig själv: föreslå rättning när XMLTV
  och leverantörens korta EPG skiljer en hel/halv timme. Del 1 (QA, #157):
  Live-TV:s tidsförskjutningsdialog förväljer förslaget (`GuideClock`). Guidens
  dialog förväljer samma förslag (`EpgViewModel.guideClockSuggestion`). Kvar: släppa
  ur QA efter test.

- [ ] **F12 (P2)** Nästa avsnitt utan väntan. Del 1 (Core #210,
  `NextUpPrep`, i appen via pin eb9a7e7): Stalker-avsnittets adress
  (`create_link`) hämtas 40 s före slutet, aldrig strömmen, så ingen andra
  anslutning till leverantören och inget extra minne. Xtream/M3U har en fast
  adress, där görs bara en DNS-uppslagning i förväg. Kvar för Xtream/M3U:
  tiden mellan avsnitt är 600 ms avkodarvila (`DECODER_RELEASE_MS`, krävs på
  Chromecasts enda hårdvaruavkodare), ytterligare 600 ms om filmer startar på
  ExoPlayer, och sedan öppningen (TCP, ofta en 302-omdirigering, mpv:s probe
  och förbuffring). Öppningen kan inte göras i förväg utan en andra anslutning
  medan avsnittet spelar. Möjligt men omätt: när mpv redan har resten av
  filmen i cachen är leverantörens anslutning stängd, och då kunde
  omdirigeringen följas under avkodarvilan (~0,1–0,3 s). Kräver mätning på
  riktig TV innan något byggs; lämnas tills dess.

- [x] **F13 (P2)** Dölj en rad i Film och Serier (research `hyllor-och-rader`: tittaren styr vad som syns,
  Plex/Jellyfin-användare efterfrågar det). Del 1 (2026-12-27): håll OK på en affisch → "Dölj raden"; raden
  försvinner helt (tonas aldrig ned) och knappen "Visa dolda rader (N)" sist på sidan tar tillbaka alla. Mina
  filmer/serier, Favoriter och Historik går inte att dölja. Per profil, film och serier var för sig
  (`HiddenRows`, `HiddenRowsStore`, `HiddenRowsTest`). Inte på Hem. Kvar (F13b, P3): fästa en rad överst.
- [ ] **F14 (P3)** Jämn ljudnivå på från start (research `iptv-anvandarroster`, idé 2). Core har
  `VOLUME_LEVELLING`/`NIGHT_MODE` men båda är av som standard, och volymen per titel finns redan
  (`playback_prefs`). Kräver ägarens ord: att slå på utjämningen ändrar hur allt låter.

## Klart

_(Bockade punkter flyttas hit med PR-nummer och datum.)_

- [x] **D11 del 2 (P2)** Reservströmmens beslut ligger nu i `ReserveStream` (`step`, `ongoing`,
  `heldReserve`) i stället för inne i `ReserveStreamSwitcher`, och `ReserveRecoveryTest` driver samma
  funktioner som composablen (förut en egen kopia av logiken som kunde glida isär). Nya fall: en kanal
  användaren valt startar en ny session även när den gamla är förbrukad, versionen som höll går först,
  ingen version kvar ger inget byte, och en reserv som felar innan den hållit minns inte. Beteendet är
  oförändrat. PR #249, 2026-12-23.
- [x] **E1c del 3 (P2)** Arkivet (Kanaler › Arkiv för en kanal utan tablå): ingen guide och
  inget arkivfönster visar `StatePanel` med knappen "Matcha EPG" (öppnar matchningen direkt) i
  stället för en grå textrad utan väg vidare, och ett läsfel visar ett felläge med "Försök igen"
  i stället för "ingen guide" (förut slukade `runCatching` felet, och även avbrott). Fokus landar
  på panelens knapp. Test `CatchupContentTest`. PR #232, 2026-12-22.
- [x] **F8 (P1)** Lärd introhoppning (QA): lär sig av dina egna hopp i början av avsnitten och
  hoppar över introt själv från tredje avsnittet ([idérunda 3](vision/iderunda-3.md)); flera
  spoltryck under 2,5 s isär räknas som ett hopp (`SeekBurst`). Buggfix: spelaren söker asynkront
  (mpv rapporterar gamla positionen en stund), så första provet efter appens eget hopp såg ut som att
  tittaren backat och serien glömdes direkt. Nu räknas ånger först när hoppet landat, och ett enda
  steg bakåt (10 s) räcker (`SkipRegret`, `IntroRulesTest`). PR #237, 2026-12-23.
- [x] **D11 del 1 (P2)** Cores XMLTV-läsare testas på välformade flöden i appens JVM-tester
  (`XmltvParserReadsTest`): logga, kanalfilter, titel, beskrivning och detaljraden. PR #178, 2026-12-21.
- [x] **E1c del 2 (P2)** Matcha EPG-dialogen (Kanaler och Guiden): en sökning som inte hittar
  någon guidekanal visar `StatePanel` med "Rensa sökningen", saknad guide visar panelen utan knapp,
  och ett läsfel visar ett felläge med "Försök igen" i stället för att se ut som en tom sökning
  (förut slukade `runCatching` felet, och även avbrott). Test `EpgMatchEmptyStateTest`. PR #207, 2026-12-22.
- [x] **B15b (P1)** Källimporten fastnar inte längre i "Återställer…" vid en trasig backup:
  `BackupRestoreFlow` i Core (port av OwnTV_Core PR 5 till `core/v5.2`, #181) gör varje väg ut ur
  Running till ett tillstånd. Pinnen flyttad i main (via #188, som pekar på en senare Core-commit).

- [x] **B27 (P1)** En databasläsning som kastar (stängd eller skadad databas, en återställning som
  byter den) kraschade hela appen från vilken skärm som helst: `stateIn`/`shareIn`/`launchIn` gick på
  den nakna `viewModelScope`. Alla ViewModels delar nu loggningsskopet (`loggingFailures`), skärmen
  behåller sitt senaste värde, och `ViewModelLaunchGuardTest` fäller nya nakna anrop. Även hjälparna
  som fick `viewModelScope` (`LiveEntryGate`, `LiveTimeshift`, `LiveCategoryMemory`, `CategoryRelock`,
  `CategoryLockFlow`, `cachedIn`) får loggningsskopet; vakten tillåter bara `viewModelScope.loggingFailures`.
- [x] **E1c del 1 (P2)** Kanaler: en sökning som inte hittar något visar `StatePanel` med
  "Inga kanaler hittades för …", en mening om att sökningen bara gäller kategorin och knappen
  "Rensa sökningen" (fokus går först till sökfältet). Låst kategori och läsfel behåller sina
  egna lägen. Test `LiveSearchEmptyTest`. PR #195, 2026-12-22.
- [x] **B19b (P1)** Process-death-jobbet är blockerande: steget har inte längre
  `continue-on-error`, och ett fel fäller jobbet `process-death-regression`. Underlag:
  alla 64 färdiga körningar sedan B19 del 1 (main och PR:er, 2026-12-20 13:00 till
  2026-12-22) gick igenom; den enda varningen kom från en gren som inte kompilerade.
  Checken läggs bland de obligatoriska i branch protection efter merge. PR #189, 2026-12-22.
- [x] **B24 del 1 (P1)** Sök: ett fel när biblioteket läses (sökning eller
  hoppknapparnas listor) visar felpanelen med "Försök igen" i stället för att
  krascha appen eller se ut som "Inget hittades". Filterknapparna döljs då, så
  ▼ från sökfältet når knappen; hoppknapparnas listor lägger fokus på den.
  Kategorinamnen på raderna tål också läsfel. `SearchOutcome`, test
  `SearchOutcomeTest`. PR #124, 2026-12-19.
- [x] **B27 (P2)** TMDB-genrerna lästes med fyra kopior av samma kod (två på Hem, Film, Serier)
  som på Android visade en JSON-`null` som genren "null". Nu en funktion, `MetadataStrings.list`,
  som hoppar över poster som inte är text; test `MetadataStringsTest`. PR #163, 2026-12-20.
- [x] **D10 (P1)** Enhetstester för sök, profiler, PIN/kategorilås och inställnings-codecs.
  Appdelen klar i del 1–4 (Hems rader, Bevaka, kanalval, SHL-kanalval, Sök). Profiler och
  PIN/kategorilås har redan tester i Core (`core/v5.2`): `PinTest`, `ProfileProtectionTest`,
  `SettingsPinLockTest`, `CustomizePinStoreTest`, `PinAttemptLimiterTest`, `CategoryLockRulesTest`,
  `CategoryUnlockSessionTest`, `RelockProfileTest`, `ProfilePositionsTest` (56 fall). Bockad vid
  granskning i PR #163, 2026-12-20.
- [x] **B26 (P2)** Lokala JSON-lagringar som läste allt-eller-inget: en trasig rad tömmer inte
  längre hela listan. Sportvalen (`SportPreferencesCodec`) och hockeyjournalen
  (`HockeyDiagnostics.events`) i PR #136; kanalvalen per profil (`decodeSwedishChoices`: ordning,
  dolda kanaler och föredragen källa) i PR #161, 2026-12-20. Granskade utan ändring: Bevaka-listan, Hem-raderna,
  favoritskuggan, säsongsbevakningen (läser redan rad för rad) och genrelistorna; `HubCacheCodec` är en cache och
  får tömmas. B26b i samma PR: TVmatchens sändningscache (`readBroadcastCache`) läser tilldelningar, index och
  försök rad för rad, så en trasig rad inte längre nollställer robots- och villkorsstämplarna.
- [x] **D10 del 4 (P1)** Sök: fler tester för `AskMinTv` (böjda svenska ord,
  serier, decennier, personnamn) och nya `RevealPositionTest` för Gå till-positionen
  (sidor, saknad rad, läsfel, `maxRows`). Buggfix: genrestammen "war" matchade
  början av ord, så "Star Wars" och "Warcraft" tolkades som en önskan om krigsfilm
  och fick krigsfilmer i träffarna; nu måste "war" vara hela ordet. PR #154, 2026-12-20.
- [x] **B23b del 1 (P1)** Frysbevakningens regel (positionen stilla i 10 s medan uppspelningen
  inte är pausad; paus eller rörelse nollställer) är en ren klass, `StallClock`, med tester
  (`StallClockTest`), i stället för inbakad i `OwnTVPlayer.watchArchiveStall`. Samma beteende för
  arkiv. Core #142 (`core/v5.2`, merge `7a2f9b2`), pinnen bumpad i #143, 2026-12-20.
- [x] **C15 (P2)** Bevaka från sökningen när titeln inte finns i katalogen. PR #123, 2026-12-20.
- [x] **B24b, TV/Kanaler (P1)** TV-fliken visar felpanelen med "Försök igen" när kanalerna inte
  går att läsa (`channelsPanel`). PR #131, 2026-12-20. Kvar i B24b: Film och Serier (efter ägarens ord).
- [x] **B19 del 1 (P1)** Process-death-jobbet var inte stabilt utan föll varje
  gång redan i steg 1 ("Tab 'Home' selected=false"): toppmenyns flikar hade
  `selected` utan `Role.Tab`, och då rapporterar Compose valet som `checked`
  till tillgänglighetsträdet. Flikarna har nu `Role.Tab`, så både skriptet och
  TalkBack ser vald flik. Blockerande kvar som B19b. PR #118, 2026-12-19.
- [x] **A9b (P2)** StrictMode-resterna på huvudtråden: `TvImeWatcher` öppnar sin
  kalibreringsfil först när den behövs (inte när en popup skapas) och skriver bara när höjden
  ändrats. `FfmpegAudioSetting.load` ligger kvar i `OwnTVApp.onCreate` med avsikt: valet måste
  vara fast innan någon spelare finns (en liten fil, ~1 ms). `LocaleStore` är avsiktlig (språket
  låses i `attachBaseContext`). A/B i PR:en. PR #134, 2026-12-20.
- [x] **D10 del 2 (P1)** Codec för kanalvalen per profil (`SwedishChannelStore`:
  ordning, dolda, UHD, föredragen källa) utbruten till
  `decodeSwedishChoices`/`encodeSwedishChoices` och testad: trasig, för stor
  eller annan profils JSON ger standardval. #117, 2026-12-19. Del 1 (Hem-rader,
  Bevaka-listan) är #116.
- [x] **D10 del 3 (P1)** SHL-kanalvalen per profil och match (`ShlChannelOverrides`) har
  ett rent sparformat, `ShlChannelChoiceCodec`, med tester för tur och retur, trasig och för stor
  data, ersättning av samma match, utgångna val, taket 16 och rensning. Buggfix på köpet: en
  enda trasig rad tömde förut alla sparade kanalval; nu hoppas bara den raden över, och två rader
  för samma match ger det senaste valet i stället för inget. PR #130, 2026-12-20.
- [x] **F2 del 1 (P1)** Affischerna i Film, Serier, Upptäck, VOD-hyllorna och
  Mer › Favoriter visar titeln utan leverantörens prefix ("SE|", "4K|", "EN:")
  och kvalitetstaggar ("[4K]", "(FHD)", "4K" sist). Året och lagrade namn
  ändras inte. `VodTitles.display`, test `VodTitlesTest`. PR #119, 2026-12-19.
- [x] **E1b del 1 (P2)** Upptäck (Film och Serier utan rader) och Svenska kanaler (inga
  matchande kanaler) visar tomläget i `StatePanel` med rubrik och förklaring i stället för en
  grå textrad. Resten som E1c. PR #125, 2026-12-19.
- [x] **B24b del 1 (P1)** Sport: Resultat-fliken och Kalendern visar felpanelen
  (`StatePanel`, ERROR) med "Försök igen" när resultaten inte gick att hämta och
  inget finns sparat. Knappen får fokus när man kommer in på Resultat (▶ eller OK
  från dagen i Kalendern når den). Resultat bygger om tavlan, Kalendern frågar
  efter månaden igen. Tomläget "Inga matcher" blir också en `StatePanel`.
  `scoresEmpty`, test `SportsEmptyStatesTest`. Kvar i B24b: TV/Kanaler, Film,
  Serier. Idé: Core visar `Failed` även medan ett nytt försök pågår; låt status
  bli `Loading` under omförsöket. PR #138, 2026-12-20.
- [x] **B24b del 2 (P1)** Film och Serier: när listans första sida inte går att
  läsa (Rooms paging-källa ger `LoadState.Error`) visar `CategoryEmptyState`
  felpanelen med "Försök igen" (samma fokus som första titeln, ◀ till
  kategorierna) i stället för kategorins tomtext. Låsta kategorier visar Ange PIN
  som förut. `catalogReadFailed`, test `CatalogReadFailedTest`. TV-fliken fick
  sin felpanel i #131. Kvar i B24b: Kanaler-rutnätet (`LiveScreen`). PR #141,
  2026-12-20.
- [x] **B24b del 3 (P1)** Kanaler-listan (`LiveScreen`, hela biblioteket) visar
  samma felpanel med "Försök igen" när första sidan inte går att läsa, via
  `catalogReadFailed` och `channels.retry()`. Därmed har alla skärmar i B24b
  ett felläge. 2026-12-20.
- [x] **D9 (P2)** Fanns redan: TV-guidens påminnelser bröts ut till `GuideReminders`
  (`find`/`toggle`) och testas i `GuideRemindersTest` (lägg till, ta bort, ingen profil,
  misslyckad bokning). Bockad 2026-12-19 i PR #125.

- [x] **A6b (P1)** Hem förhandsladdar kanallogorna för de fem nästa korten i
  rälsen Nu och i Favoriter (samma storlek, Fit och mjukvarubitmapp som kortets
  `ChannelLogoTile`). Startar först när huvudtråden är ledig första gången
  (`PrefetchListImages(afterIdle = true)`). Startup A/B-siffror i PR:en. PR #115, 2026-12-19.
- [x] **A6 del 1 (P1)** TV-guiden förhandsladdar kanallogor sex rader fram
  (samma storlek, Fit och bitmapp som radens `LivePlate`). Hem kvar som A6b.
  PR #104, 2026-12-19.
- [x] **A1 (P0)** Startup A/B som `workflow_dispatch` på `main`
  (`tools/performance/build-ab.sh`, `profile-ab.sh`, `summarize-ab.py`). PR #69,
  2026-12-18.
- [x] **A2 del 1 (P0)** Kartlägg uppstarten: OwnTVPerf-stämplar i
  `Application.onCreate` och `MainActivity`, och Startup A/B skriver medianen per
  stämpel. Karta i `docs/performance/startup-map.md`. PR #70, 2026-12-18.
- [x] **A2c (P1)** Tiden före `onCreate` mätt: processbegäran → `onCreate` är
  bara ~156 ms (`attachBaseContext` och ContentProviders ~2 ms vardera). De ~900 ms
  som saknas ligger alltså **efter** `shell-composed`: första ritningen av Hem när
  splashen släpps (se A2e). `startKoin` ~50 ms kvar att granska. PR #85, 2026-12-18.
- [x] **A2f (P1)** Hem ritas utan de osynliga helskärmsytorna under sig
  (skalets sidfärg och Stage-ljus under Hems opaka sida) och fönsterbakgrunden
  släpps efter första ritningen. Startup A/B (körning 50568671677, n=24):
  kallstart 1236 → 1185 ms (−52 ms, −4 %), `main-idle` 1498 → 1366 ms, andra
  bildrutans COMMAND_ISSUE ~550 → ~130 ms, `FillRectOp` 660 → 300 ms. PR #127,
  2026-12-20.
- [x] **A2e (P1)** Splashen släpps i samma bildruta som Hem komponeras
  (`SideEffect` i stället för `LaunchedEffect` för `contentReady`/
  `startupSettled`), så den första bildrutan som redan har Hem ritas i stället
  för att vetas bort. Startup A/B: `splash-released` 404 → 220 ms, kallstart
  1647 → 1368 ms (−278 ms, −17 %); hela PR:en mot main −202 ms. PR #113, 2026-12-19.
- [x] **A2d (P1)** Utrett med huvudtrådsspårning (`MainLooperTrace`,
  FrameMetrics) och en Perfetto-spårad kallstart i Startup A/B: `main-idle`
  ~2,5 s beror inte på Hem-data eller EPG utan på att huvudtråden väntar på
  RenderThread under de två första bildrutorna (`postAndWait`, COMMAND_ISSUE
  ~650 + ~550 ms på emulatorns mjukvaru-GPU). Fortsättning i A2f. PR #113.
- [x] **A2b2 (P0)** Profil-id och profillistan förhämtas på IO i
  `Application.onCreate` och blir startvärde i `ShellViewModel` och
  `ProfilesViewModel`. Startup A/B: `destination-ready` 497 → 390 ms (−107 ms),
  kallstart 1916 → 1878 ms (−38 ms). PR #83, 2026-12-18.
- [x] **C2–C7 (P1/P2)** Fanns redan i appen, kontrollerat 2026-12-18 utan
  kodändring (PR #86):
  - C2 förra kanalen: `LiveViewModel.previousChannel()` på fjärrens
    sista-kanal-knapp och i spelarens HUD; profilskyddet ligger i
    `requestLivePlayback`. Tester: Core `ChannelRecallTest`,
    `RemoteShortcutBindingsTest`.
  - C3 TV-guiden: verktygen Nu och Kväll (`guideEveningTarget`, 20:00, nästa
    dag efter 20:00). Test: `GuideEveningTargetTest`.
  - C4 Fortsätt titta: `ContinueSelection` döljer färdigsett och ger nästa
    avsnitt. Test: `ContinueSelectionTest`.
  - C5 Sök: senaste sökningar och populära kanaler när fältet är tomt
    (`RecentSearchHistory`, `popularChannels`). Test: `RecentSearchHistoryTest`.
  - C6 Påminnelser för vanliga program: `EpgViewModel.toggleReminder` och
    klockan i guiden. Saknar tester, se D9.
  - C7 Diagnostik: `AppDiagnostics` i Inställningar. Test: `AppDiagnosticsTest`.
- [x] **B20** En kanal per kanalfamilj på Hem fanns redan
  (`distinctBy { homeChannelFamily(...) }` i `MinTvContentHome`). 2026-12-19.
- [x] **B22** Nätverksmedvetenhet fanns redan (kollat 2026-12-19): `OfflineBanner`
  i skalet; livespelaren återupptar kanalen när nätet kommer tillbaka
  (`OwnTVPlayer.resumeLiveOnNetworkBack`); EPG- och katalogsynk kräver nät i
  WorkManager och gör om transienta fel; Hem läser om med backoff
  (`homeReadRetryDelay`).
- [x] **B21b** Kraschlogg, del 2: efter en krasch säger en toast en gång vid nästa
  start "Appen stängdes oväntat förra gången. Se Mer › Fellogg." (4 s efter
  första ritningen, läsning på IO, tar aldrig fokus). Rensa i Felloggen tar nu
  bort kraschen också (`CrashRecorder.clear`, Core #98). 2026-12-19.
- [x] **B16** `logUncaught` borttagen; `loggingFailures` är den enda hjälparen för
  ViewModels och bygger på `loggingExceptionHandler`. 2026-12-19.
- [x] **B17** Alla ViewModels startar jobb via `viewModelScope.loggingFailures(tag)`
  (Sök, Skal, EPG-källor, synk, undertexter, Setup, Live, Serier, Hem, Inspelningar,
  Backup m.fl.), så ett okänt fel loggas i stället för att krascha appen.
  `ViewModelLaunchGuardTest` fäller bygget om en ny `viewModelScope.launch` dyker upp.
  2026-12-19.
- [x] **B18** Uppdateraren: en installationsbekräftelse som ingen svarat på slutar
  gälla efter en timme, eller direkt om systemet har släppt sessionen. Då ges
  sessionen upp och dialogen erbjuder en ny installation i stället för en död
  knapp. Test i `UpdateRecoveryTest`. 2026-12-19.
- [x] **B21 del 1 (P0)** Senaste kraschen syns nu överst i Mer › Fellogg (typ,
  meddelande, tid och första rad i appens egen kod), inte bara i exporten.
  Core sparade redan stackspåret (`CrashRecorder`). PR #88, 2026-12-18.
- [x] **D1** Kover-täckning i CI-sammanfattningen, ej blockerande (#66, 2026-12-18)
- [x] **D2** Hem: tomt läge, cachat läge, fel – `HomeStatesTest` (#66, 2026-12-18)
- [x] **D3** Sport-matchning: alias, kanal-EPG, sommartid, midnatt – `SportMatchingTest` (#66, 2026-12-18)
- [x] **D6** Release-APK:erna byggs i ett parallellt jobb, `check-and-build` som grind (#66, 2026-12-18)
- [x] **B1** Sammanställ alla kända kraschvägar (från #45 och kraschjakten) i `docs/stability.md` med status per punkt. — #48, 2026-12-18.
- [x] **B2** Gå igenom `!!`, osäkra `as`-casts och `lateinit` i `player/` och `home/`, och ersätt dem där en krasch är möjlig. — ingen ändring behövdes, 2026-12-18.
- [x] **B3** Coroutines: inga jobb i `GlobalScope`, och nätverksfel fångas i alla `viewModelScope`-anrop. — #54, 2026-12-18.
- [x] **B4** Robust EPG-tolkning: trasig eller avbruten XMLTV ska ge en tom guide, inte en krasch. Tester med trasiga indata. — #53, 2026-12-18.
- [x] **B5** Processdöd: appen ska komma tillbaka till rätt flik och fokus efter att systemet dödat den. Testa sparat tillstånd. — #52, 2026-12-18.
- [x] **B6** StrictMode i debug-bygget för att hitta disk- och nätverksanrop på huvudtråden, och åtgärda fynden. — #58, 2026-12-18.
- [x] **B7** Krasch i OwnTV_Core: ett trasigt anrop från hemnätverket kraschar appen före PIN-kontrollen. Fixad i Core. — OwnTV_Core #3, #49, 2026-12-18.
- [x] **A2b del 1 (P0)** Mät varför profil-id dröjer: stämplar för läsning från
  IO och första lediga huvudtråd. Svar: inte I/O utan en upptagen huvudtråd.
  PR #81, 2026-12-18.
- [x] **D7 del 1 (P0)** Releasegrind för Lagsidan: `LagsidanReleaseGateTest`
  läser en matchkväll för Färjestad ur XMLTV (två kanaler, förmatch, J20,
  sammandrag, dokumentär, repris, "Hockeylördag") och prövar raden före, under
  och efter matchen. Checklistan för tv finns sedan #84. PR #89, 2026-12-18.
- [x] **A9 del 1 (P1)** Koins `createdAtStart`-singletons (inspelningar,
  påminnelser, backfill, nedladdningsvakten) byggs nu på IO efter `startKoin`
  i stället för inuti den. De drog in den delade OkHttpClienten, vars
  trust-root-index läste systemets CA-lager från disk på huvudtråden (största
  StrictMode-fyndet, `ExtraTrustAnchors`). Startup A/B-siffror i PR:en. PR #108, 2026-12-19.
- [x] **D7b del 1 (P0)** Signeringen kräver redan grön `check-and-build` och
  `home-device-regressions` på exakt release-SHA (`release_guard.py`), och den
  senare kräver att `MinTvSportRowsTest` kördes. Nu kräver `check-and-build`
  också att alla `LagsidanReleaseGateTest` kördes och var gröna, inte hoppades
  över eller togs bort (`tools/release/require_release_gate.py`). Resten: D7c,
  D7d. PR #92, 2026-12-18.
- [x] **A2b (P0)** Klar genom A2b del 1 (#81, mätning) och A2b2 (#83,
  förhämtning: `destination-ready` −107 ms). Resten följs i A2e och A2d.
- [x] **A2 del 2 (P0)** Lokal auto-sync (sync-graf, WorkManager, nätverkscallback)
  startar efter första ritade frame. PR #82, 2026-12-18.
- [x] **A3 (P0)** Ingen ändring behövdes: Hem ritar första skärmen enbart från
  lokal data (Room, DataStore, lagrad EPG, cachad sport). PR #82, 2026-12-18.
- [x] **A4 (P1)** `ReportDrawnWhen` i `MainActivity` och Hem; TTFD i logcat och
  stämpeln `fully-drawn`. PR #82, 2026-12-18.
- [x] **A5 (P1)** Hem rekomponeras inte längre var 5:e sekund, och TV-guiden inte
  vid varje knapptryck. PR #82, 2026-12-18.
- [x] **A5b (P2)** ◀▶ i Hems rader rekomponerar inte längre hela Hem: radernas
  fokusminne (`RowFocusMemory`) blir state först när fokus lämnar raden, och synliga
  kanaler läses med `snapshotFlow`. PR #184, 2026-12-21.
- [x] **A7 (P2)** −32 kB (verktygsfiler bort ur release). Native-bibliotek lämnas
  okomprimerade med flit (lagring och laddtid på TV:n). PR #82, 2026-12-18.
- [x] **A8 (P2)** Startup A/B körs på app-PR:er och varnar vid mer än +5 %.
  PR #82, 2026-12-18.
- [x] **D7c (P1)** Stable-signeringen kräver att Lagsidans checklista är körd
  på tv med testversionen (QA) av samma commit: fältet `lagsidan_tv_check`
  (datum, högst 14 dagar gammalt) och en lyckad QA-signering av samma SHA.
  QA-signering har ingen spärr. Godkänt av ägaren. PR #94, 2026-12-19.
