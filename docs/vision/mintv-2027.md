# MinTV 2027: vision

*Skriven 2026-12-18 av visionärstråden. Bygger på webbresearch (forum, recensioner, branschnyheter) och en genomgång av hur Film/Serier fungerar i dag.*

## Kärnan i en mening

Dagens IPTV-appar visar **leverantörens lista**. MinTV 2027 ska visa **det du vill se nu**, och dölja allt brus som leverantören skickar med.

## Vad folk faktiskt klagar på

Det här är de mönster som återkommer i källorna. Reddit och Flashback gick inte att läsa direkt härifrån, så Reddit-citat kommer i andra hand via en sammanställning på GitHub ([streamore #62](https://github.com/Glinbor10/streamore/issues/62)). Bedömningen av hur vanligt något är är vår egen.

| Smärta | Belägg |
|---|---|
| VOD-delen känns ofärdig: slumpad bild, inga avsnittstexter | "I hate the TiviMate VOD menu", "It has never showed episode descriptions" (r/TiviMate via [#62](https://github.com/Glinbor10/streamore/issues/62)) |
| Enorma listor och dubbletter av samma film | "900 page list which is a pain to search" (r/IPTV via #62), [NextPVR](https://forums.nextpvr.com/showthread.php?tid=63750), [Emby](https://emby.media/community/topic/103644-i-really-need-a-way-to-deal-with-duplicates-within-my-live-tv-guide) |
| Prefix och skräp i namn ("SE\|", "Movies:") | [NextPVR](https://forums.nextpvr.com/showthread.php?tid=66209), [regex-önskemål](https://forums.nextpvr.com/showthread.php?tid=64287) |
| Buffring och ingen automatisk reservström | Folk bygger egna verktyg: [Dispatcharr failover](https://mintlify.com/Dispatcharr/Dispatcharr/features/channels), [ynoTV Failover Groups](https://tbeezy.github.io/ynotvdoc/guides/failover-group/), [Emby-önskemål](https://emby.media/community/topic/70850-pooling-channel-services-to-act-as-failbacks) |
| Sport: matcher gömda i eventkanaler som "PPV 1" utan EPG | [Emby/xTeVe](https://emby.media/community/topic/64414-using-xteve-with-emby/page/22), [Teamarr](https://pharaoh-labs.github.io/teamarr) finns bara för att lösa detta |
| "Nästa avsnitt" och synk saknas | [Infuse on deck](https://community.firecore.com/t/suggestion-on-deck-to-watch/13070), "#1 TiviMate wish: semi auto sync" (via #62) |
| Långsam zappning | [Plex 6–8 s](https://forums.plex.tv/t/6-to-8-seconds-to-change-channel-on-direct-stream-hdhomerun-channels-app-max-2-seconds/820419) |
| För mycket att välja på, man ser om gammalt | [EE TV Smart Search](https://www.advanced-television.com/?p=282033), FAST-kanalernas tillväxt [+14 % 2025](https://bestmediainfo.com/insights/fast-channels-record-14-growth-in-2025-led-by-news-and-horror-genres-gracenote-9766343) |

Och vad de stora gör fel som vi inte ska kopiera: autoplay av förhandsvisningar ([Netflix 2020](https://www.macrumors.com/2020/02/06/netflix-disable-annoying-autoplay-previews)), för stora brickor med få titlar per rad ([Netflix 2025](https://techradar.com/streaming/the-new-ui-is-borderline-unusable-netflix-subscribers-are-still-complaining-about-the-app-re-design-and-im-100-percent-with-them)), och rader man inte kan dölja ([Plex 2025](https://forums.plex.tv/t/plex-stop-burying-the-features-that-made-you-great-give-us-a-rollback-option-so-we-can-choose-the/933546)).

Att statiska listor som "IMDb Top 250" och "Netflix Movies" känns döda är ägarens egen iakttagelse; vi hittade ingen forumkälla för just det. Koden bekräftar varför: `ProviderFolderOrder` lägger dem först i Film/Serier, före allt som faktiskt ändras.

## Sju idéer

Alla idéer följer [Chromecast-budgeten](../performance/chromecast-budget.md) (en videoström i taget, 0 fps i vila, ingen blur/skugga) och designriktlinjerna (fokusram, förstoring högst 1,02, text minst 18 mpx). Ingen autouppspelning vid fokus.

### 1. Levande hyllor *(prototyp i denna PR)*
**Problem:** biblioteket öppnar med leverantörens frusna listor. Det som är nytt eller trendar hamnar långt ner.
**Hur:** raderna sorteras efter hur levande de är. Ordningen blir: dina egna rader, mappar du själv flyttat, sedan Topp/Trendar just nu (TMDB, matchat mot ditt eget utbud), Nytt i biblioteket, För dig, mappar som fått nytt innehåll senaste 60 dagarna, Högt betyg och genrer, och sist mappar som inte ändrats på 60 dagar. "IMDb Top 250" försvinner inte, den sjunker bara tills den lever igen.
**Nästa steg:** kontextmärken på brickan ("Ny", "Trendar i Sverige", "Nytt avsnitt"), som Netflix märken 2025 men utan större brickor; en rad "Nytt sedan ditt senaste besök".
**Chromecast:** ren sortering av rader som redan samlas in, ingen ny I/O.

### 2. En film, en bricka
**Problem:** dubbletter, prefix och kvalitetsvarianter gör biblioteket rörigt.
**Hur:** samma verk (TMDB-id + år) visas som en bricka överallt, inte bara i mappar som i dag. MinTV väljer bästa versionen själv utifrån profilens val (svenskt tal eller svensk text, 4K bara om skärmen klarar det), och övriga versioner nås med långtryck. Namn tvättas från "SE|", "4K|", "Movies:" vid visning. Osäkra matchningar slås aldrig ihop (samma försiktiga regel som `DiscoverySelection`).
**Chromecast:** sammanslagningen sker i den befintliga avgränsade insamlingen (max 12 per rad).

### 3. Osynlig reservström
**Problem:** buffring är det största skälet att byta app, och användare bygger egna proxyservrar för failover.
**Hur:** varje kanal får automatiskt en lista med likvärdiga strömmar (samma EPG-id eller samma tvättade namn i annan grupp eller källa). Står bilden still i 3 sekunder byter MinTV tyst och visar en liten etikett "Bytte till reservström". Kanalen lär sig vilken ström som brukar hålla.
**Chromecast:** aldrig två strömmar samtidigt; bytet stänger den gamla först.

### 4. Matchen hittar dig
**Problem:** matcher ligger i eventkanaler med kryptiska namn och utan EPG.
**Hur:** MinTV läser namn som "PPV 3: Färjestad – Frölunda 19:00" och kopplar dem till riktiga matcher i matchkalendern, så att matchkortet visar "Se på PPV 3" utan att du letar. Kommer du in sent får du välja "Från början" eller "Live", spoilerfritt (inspirerat av YouTube TV:s [Key Plays](https://www.reviews.org/tv-service/youtube-tv-has-3-awesome-features/)). Bygger vidare på Mina lag på TV.
**Chromecast:** textmatchning körs i bakgrunden vid import, inte vid fokus.

### 5. Kvällens kanal
**Problem:** valtrötthet. FAST-kanaler växer för att folk vill "bara slå på något".
**Hur:** MinTV skapar egna linjära kanaler ur ditt VOD-bibliotek, till exempel "Skräck", "Svenskt", "80-talet", "Ikväll för dig", med en riktig tablå (nu/nästa) i Live TV. Man zappar in mitt i en film precis som på vanlig TV, och kan alltid trycka "Se från början".
**Chromecast:** spelar en vanlig VOD-ström från en beräknad position; tablån räknas fram, inget extra nätverk.

### 6. Serier som följer dig
**Problem:** ingen avsnittstext, ingen "nästa avsnitt", nya avsnitt syns inte.
**Hur:** en rad "Nya avsnitt" för serier du sett, när leverantören lagt till avsnitt sedan sist. Avsnittsbeskrivning och stillbild hämtas från TMDB när leverantören saknar dem. "Nästa avsnitt" visas direkt i Fortsätt titta och Watch Next på Google TV-hemskärmen.
**Chromecast:** avsnittslistor hämtas bara för serier i historiken, med befintlig cache.

### 7. Fråga MinTV
**Problem:** att hitta något i ett stort bibliotek kräver kategorier och bokstavssök.
**Hur:** röstsök förstår önskemål: "något kort och roligt", "svensk thriller", "film från 90-talet med Brad Pitt". Tolkningen görs lokalt med regler över metadata (längd, genre, språk, år, skådespelare) i stället för en moln-AI, så att inget tittande lämnar enheten och svaret kommer direkt.
**Chromecast:** en SQL-fråga mot det lokala indexet, ingen modell på enheten.

## Ordning

1. Levande hyllor (påbörjad), 2. En film, en bricka, 3. Osynlig reservström, 4. Matchen hittar dig, 6. Serier som följer dig, 5. Kvällens kanal, 7. Fråga MinTV.

De tre första tar bort det som irriterar mest. De sista tre ger det som ingen annan IPTV-app har.

## Datakällor och villkor

TMDB (trending, watch providers för SE) är gratis för icke-kommersiellt bruk med källangivelse; watch providers kommer från JustWatch och kräver att JustWatch anges ([TMDB-villkor](https://themoviedb.org/api-terms-of-use), [forum](https://www.themoviedb.org/talk/64153b020d5d85009ba158fd)). Trakt kan bli en frivillig koppling senare; deras regler för täta anrop skärps ([fair use-utkast](https://forums.trakt.tv/t/draft-trakt-fair-use-policy-feedback-welcome/100842)).
