# Min TV – långsiktig roadmap

Senast uppdaterad: 2026-12-18. Underhålls av Claude.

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
- Hittas en ny bugg eller idé under arbetet: lägg den som en ny punkt i rätt
  spår i stället för att utöka den pågående PR:en.

## Pågår i andra trådar (rör inte)

- #41 Tester för frostad bakgrund och CH+/CH−, plus buggfixar
- #43 Sport: påminn mig om matchen, bevaka laget
- #44 Film/Serier: förhandsladda affischer
- #42 Release notes 0.25.1 (release kräver ägarens godkännande)
- B7 Nätverkskrasch i OwnTV_Core (egen tråd)

---

## Spår A – Prestanda och starttid

- [ ] **A2b (P0)** Korta väntan på profil-id (~150 ms efter första
  kompositionen enligt `docs/performance/startup-map.md`), t.ex. genom att läsa
  senaste profil cachat eller förhämta den i `onCreate`. A/B-mät.
- [ ] **A2c (P1)** Hitta de ~1 000 ms som ligger utanför appens tidslinje
  (processstart till `onCreate`, ContentProviders, första ritningen): stämpel i
  `attachBaseContext` och `Process.getStartElapsedRealtime()`. Därefter
  `startKoin` (~65 ms).
- [ ] **A3 (P0)** Gör Hem-skärmens första rendering oberoende av nätverk:
  visa cachat innehåll (senaste kanaler, favoriter) direkt och uppdatera sedan.
- [ ] **A4 (P1)** Anropa `reportFullyDrawn()` när Hem har riktigt innehåll och
  mät TTFD utöver TTID.
- [ ] **A5 (P1)** Granska Compose-rekompositioner på Hem och i TV-rutnätet
  (stabila klasser, `remember`, `key`) och åtgärda de dyraste.
- [ ] **A6 (P1)** Förhandsladda bilder i Hem och TV-guiden (fortsättning på
  #44 och #46).
- [ ] **A7 (P2)** Mät och minska APK-storlek och antal klasser som laddas vid
  start (oanvända resurser, R8-regler).
- [ ] **A8 (P2)** Starttidsbudget i CI: varna i PR:en om kallstarten ökar mer
  än 5 %.

## Spår B – Stabilitet

- [ ] **B1 (P0)** Sammanställ alla kända kraschvägar (från #45 och
  kraschjakten) i `docs/stability.md` med status per punkt.
- [ ] **B2 (P0)** Gå igenom `!!`, osäkra `as`-casts och `lateinit` i `player/`
  och `home/`, och ersätt dem där en krasch är möjlig.
- [ ] **B3 (P1)** Coroutines: inga jobb i `GlobalScope`, och nätverksfel
  fångas i alla `viewModelScope`-anrop.
- [ ] **B4 (P1)** Robust EPG-tolkning: trasig eller avbruten XMLTV ska ge en tom
  guide, inte en krasch. Tester med trasiga indata.
- [ ] **B5 (P1)** Processdöd: appen ska komma tillbaka till rätt flik och fokus
  efter att systemet dödat den. Testa sparat tillstånd.
- [ ] **B6 (P2)** StrictMode i debug-bygget för att hitta disk- och
  nätverksanrop på huvudtråden, och åtgärda fynden.
- [ ] **B7 (P0, pågår i annan tråd)** Krasch i OwnTV_Core: ett trasigt anrop
  från hemnätverket kraschar appen före PIN-kontrollen. Fixas i
  `9nanos/owntv_core`; följ upp med en Core-bump i MinTV när fixen är mergad.

## Spår C – Funktioner

- [ ] **C1 (P1)** Sport: "Pågår nu" med ställning för bevakade lag på Hem
  (efter #43).
- [ ] **C2 (P1)** Live TV: hoppa tillbaka till förra kanalen med en knapp, om
  det inte redan finns, med test.
- [ ] **C3 (P1)** TV-guiden: hoppa till "nu" och till kvällen (20:00) med en knapp.
- [ ] **C4 (P1)** Fortsätt titta: dölj färdigsedda avsnitt och visa nästa
  avsnitt i serier.
- [ ] **C5 (P2)** Sök: visa senaste sökningar och populära kanaler när
  sökfältet är tomt.
- [ ] **C6 (P2)** Påminnelser även för vanliga TV-program från guiden (bygger
  på #43).
- [ ] **C7 (P2)** Inställningar: samla diagnostik (version, Core-version,
  EPG-ålder, källstatus) på ett ställe.

## Spår D – Tester och kvalitet

- [ ] **D4 (P1)** Instrumenterade D-pad-tester: Hem → kanal → Tillbaka ger
  samma fokus. Ett första test (`HomeChannelBackFocusTest`) togs ur #66: i CI
  nådde ned-trycken aldrig kanalraden i testets skal (SaveableStateProvider runt
  `SmartHomeContent`), trots att `SmartHomeDeviceTest` gör samma väg. Felsök med
  emulator eller testa via riktiga `OwnTVShell`.
- [ ] **D5 (P2)** Skärmdumpstester (t.ex. Roborazzi) för Hem, TV och Sport i
  1080p och 720p. Förberett lokalt; Robolectric-nedladdningen stoppades av
  Maven Centrals per-IP-gräns (HTTP 429). Lägg testerna i en egen källmängd så
  att vanliga enhetstester inte beror på Robolectric.
- [ ] **D7 (P1)** Enhetstester för sök, profiler, PIN/kategorilås och
  inställnings-codecs (trasig JSON ger standardvärden).
- [ ] **D8 (P2)** Höj täckningen vidare (6,4 % vid D1) med fokus på EPG-tolkning
  och källval/reservkällor i spelaren.
- [ ] **D9 (P1)** Bugg: TV-guidens dagetikett räknar 24-timmarsdygn, så vid
  sommartidsbytet visas morgondagen som "Idag" (`guideDayOffset`, test med
  `@Ignore` i `GuideDaysTest`).
- [ ] **D10 (P2)** Bugg: `catchupDays = 0` ger 1 dags arkiv i guiden men 7 dagar
  på dagsidan och i Live TV (test med `@Ignore` i `GuideWindowTest`).
- [ ] **D11 (P1)** Bugg: när Hem inte kan läsa lokal data ser det ut som ett tomt
  bibliotek, utan felindikation och utan nytt försök (`smartHomeReadFailed`).

## Spår E – UI

Från UI-researchen i `docs/design/ui-research-tv-appar.md` (PR #51).

- [ ] **E1 (P1)** Gemensamt tomt läge, felläge och offlineläge (en `StatePanel`)
  som används på alla skärmar.
- [ ] **E2 (P1)** Fortsätt titta enligt Googles Watch Next-regler, med Ta bort
  på långtryck (hänger ihop med C4).
- [ ] **E3 (P1)** Matchkort i Sport med lägena kommande, pågår och slut
  (hänger ihop med C1).
- [ ] **E4 (P1)** En fokusstil per komponenttyp enligt `docs/design/riktlinjer.md`.
- [ ] **E5 (P2)** TV-guiden: visa Till nu bara när man scrollat bort, plus
  minuter kvar (hänger ihop med C3).
- [ ] **E6 (P2)** Platshållare utan shimmer.
- [ ] **E7 (P2)** Profil och inställningar som meny plus panel.
- [ ] **E8 (P2)** Tillbaka-tester för TV-guiden och Sport (hänger ihop med D4).

## Klart

_(Bockade punkter flyttas hit med PR-nummer och datum.)_

- [x] **A1 (P0)** Startup A/B som `workflow_dispatch` på `main`
  (`tools/performance/build-ab.sh`, `profile-ab.sh`, `summarize-ab.py`). PR #69,
  2026-12-18.
- [x] **A2 del 1 (P0)** Kartlägg uppstarten: OwnTVPerf-stämplar i
  `Application.onCreate` och `MainActivity`, och Startup A/B skriver medianen per
  stämpel. Karta i `docs/performance/startup-map.md`. PR #70, 2026-12-18.
- [x] **D1** Kover-täckning i CI-sammanfattningen, ej blockerande (#66, 2026-12-18)
- [x] **D2** Hem: tomt läge, cachat läge, fel – `HomeStatesTest` (#66, 2026-12-18)
- [x] **D3** Sport-matchning: alias, kanal-EPG, sommartid, midnatt – `SportMatchingTest` (#66, 2026-12-18)
- [x] **D6** Release-APK:erna byggs i ett parallellt jobb, `check-and-build` som grind (#66, 2026-12-18)
