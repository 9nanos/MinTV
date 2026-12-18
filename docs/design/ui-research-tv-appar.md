# UI-research: mönster från ledande TV-appar för Min TV

Datum: 2026-12-17. Underlag för designtråden, inte en implementation.
Källor: Googles riktlinjer för Android TV/Google TV (länkar sist), aktuella
TV-appar (YouTube TV, ESPN, Apple Sports) och en genomgång av Min TV:s kod på
`main` (6487ed9) och `OwnTV_Core`.

Grundregel: ta efter **beteenden**, inte utseende. Varje punkt ska fungera på
ägarens Chromecast, så inga dyra effekter (oskärpa, glöd- eller
shimmer-animationer, autouppspelade förhandsvisningar) där en billigare lösning
ger samma sak.

## Det Min TV redan gör rätt

Det här ska bevaras och inte göras om:

- **Navigering:** sex toppdestinationer (Hem, TV, Sport, Film, Serier, Profil).
  Google rekommenderar 5–6 huvudmål, viktigaste först. Fokus i headern startar
  aldrig hämtning eller avkodare (`NativeTopNavigation.kt`).
- **Tillbaka:** innehåll → header → Hem → avsluta (`nativeBack` i
  `NativeNavigation.kt`). Det följer kravet TV-DB om att Tillbaka till slut ska
  leda till hemskärmen.
- **Kanalbyte:** banner med nu/nästa vid zappning, förra kanal
  (`previousChannelTarget`), CH+/CH− kan vändas.
- **TV-guide:** nu-linje, Nu-knapp och programmeny (`EpgScreen.kt`).
- **Sport:** spoilerfritt läge som döljer resultat tills OK
  (`SportsTeamScreen.kt`).
- **Fortsätt titta:** Watch Next till systemets hemskärm finns i Core
  (`TvHomeRepository.kt`), nästa avsnitt-nedräkning i spelaren, röstsök finns.

## Mönster att ta efter, prioriterade

### P1 – störst nytta för upplevelsen "buggig"

**U1. Ett gemensamt fel- och tomläge.** Ledande appar skiljer på tre lägen och
visar alltid ett nästa steg:
- *Tomt* (inget fel): en mening om varför och en knapp till det som fyller det
  ("Välj lag", "Lägg till källa").
- *Fel*: vad som hände, trolig orsak och **en** primär åtgärd ("Försök igen")
  som får fokus direkt.
- *Offline/inaktuellt*: behåll cachat innehåll och märk det ("Guide från
  14:05"), ersätt det inte med en felskärm.

Min TV idag: `StateViews.kt` har bara en spinner, och omkring 18 skärmar har
egna tom-texter med olika form. Ägarens återkoppling ber dessutom om att Sport
ska säga *var* kanalmatchningen misslyckades i stället för "Ingen kanal
bekräftad". Förslag: en `StatePanel(kind, title, reason, action)` i
`ui/components` som alla skärmar använder, med test för fokus på åtgärden.

**U2. Fortsätt titta enligt Googles regler.** Påbörjat = mer än 2 minuter
(film: 3 % eller 2 min, det som kommer först). Färdigt = eftertexter eller
mindre än cirka 3 minuter kvar, och då tas det bort. Högst **ett** avsnitt per
serie, och nästa avsnitt ersätter det färdigsedda. Lägg till "Ta bort från
Fortsätt titta" på långtryck: raden i `HomeContinuationRow.kt` har i dag bara
uppspelning. Bygger ihop med roadmap C4. Verifiera att appens egen rad och
Watch Next i Core använder samma trösklar.

**U3. Live-sport som tydliga matchlägen.** Ett matchkort har tre tillstånd
med samma plats för informationen, så att ögat inte behöver leta:
- *Kommande:* tid, motstånd och kanal om den är verifierad.
- *Pågår:* LIVE-märke, period och ställning (dold i spoilerfritt läge) och OK
  = spela kanalen direkt.
- *Slut:* resultat eller "Visa resultat".
Osäker kanal visas som "Möjlig kanal", aldrig autouppspelning. Bygger ihop med
C1 och ägarens krav på Färjestad-sidan.

**U4. Fokus som syns på tre meters håll, en stil per komponenttyp.** Googles
fokussystem: skala 1.025/1.05/1.1 beroende på storlek, plus kant eller färg.
Välj skala plus kant (billigt) framför glöd och skugga (dyrt på Chromecast).
De exakta värdena (3 px ram, förstoring 1,02, typskala 18/20/22/26/36) ägs av
designtrådens `docs/design/riktlinjer.md`; den här rapporten stöder dem.
Gör en lista över alla fokuserbara ytor och se till att de går genom
`StageSurface` med samma stil för samma typ. Kontrollera 720p.

### P2 – förfining

**U5. TV-guiden: "Tillbaka till nu" och tid kvar.** YouTube TV:s guide visar
en ständigt synlig "Gå till live"-knapp när man bläddrat bort från nu, och
"23 min kvar" på pågående program. Min TV har Nu-knappen i verktygsraden.
Förslag: visa den bara när man scrollat bort från nu, med tid kvar på
pågående program i kanalkort och guide. Bygger ihop med C3.

**U6. Laddning utan hopp.** Visa platshållare i kortens slutliga storlek i
stället för en spinner i mitten, så att layout och fokus inte flyttar sig när
data kommer. Använd statiska platshållare utan shimmer-animation, av hänsyn till
Chromecast. Det hjälper också A3 (cachat först).

**U7. Ingen autouppspelning vid fokus.** YouTube TV tog 2026 bort
autouppspelade förhandsvisningar i guiden. Min TV:s regel att fokus aldrig
startar en avkodare är rätt och ska stå kvar. Förhandsvisning bara på aktivt
val.

**U8. Profil & inställningar som en meny till vänster och en panel till höger,**
utan staplade menyer (redan ägarens krav i `docs/design/v0111`). Tillbaka:
detalj → grupp → toppnavigering, och fokus återställs.

**U9. Tillbaka-tester för varje huvudväg.** Gör D4 bredare: Hem → kanal →
Tillbaka, Guide → program → Tillbaka, och Sport → match → Tillbaka ska alla
landa på samma kort.

## Källor

- [Design for TV](https://developer.android.com/design/ui/tv)
- [Navigation drawer (TV)](https://developer.android.com/design/ui/tv/guides/components/navigation-drawer)
- [Focus system](https://developer.android.com/design/ui/tv/guides/styles/focus-system)
- [TV app quality](https://developer.android.com/docs/quality-guidelines/tv-app-quality)
- [Watch Next guidelines](https://developer.android.com/training/tv/discovery/guidelines-app-developers)
- [YouTube TV Live Guide-omgörning (9to5Google, 2026)](https://9to5google.com/2026/01/11/youtube-tv-live-guide-redesign-2/)
- [Android Central om förhandsvisningen](https://www.androidcentral.com/streaming-tv/youtube-tv/youtube-tvs-new-live-guide-wants-to-look-cleaner-but-one-change-may-annoy-mobile-users)
- [ESPN-appens omgörning (SVG, 2025)](https://www.sportsvideo.org/2025/08/20/espns-revamped-dtc-app-delivers-multiview-live-game-stats-highlight-replays-and-much-more)
