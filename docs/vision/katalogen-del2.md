# IPTV-katalogen, del 2: titeln ska äga ditt tittande

*Djupdykning 2026-12-19. Fortsättning på [katalogen](katalogen.md) och [MinTV 2027](mintv-2027.md).*

## Källor den här gången

Reddit, Hacker News, Jellyfin-forumet och App Store gick inte att nå från den här miljön. Underlaget är därför GitHub-issues 2025–2026 i öppna IPTV-spelare. Det är ofta kunniga användare som skriver där, men inte alla tittare. Issues som projektens egna utvecklare har skrivit räknas som svagare belägg och är markerade (utv.).

| Fynd | Belägg |
|---|---|
| Samma film syns 3–10 gånger (kvalitet, språk, land) | [IPVIO #333](https://github.com/Emrodev/IPVIO-Stream/issues/333), [Rivulet #814](https://github.com/l984-451/Rivulet/issues/814), [ARVIO #1202](https://github.com/ProdigyV21/ARVIO/issues/1202) |
| Ny URL eller nya id hos leverantören gör att favoriter och historik försvinner | [Formuler-forumet](https://www.formuler-support.tv/forum/thread/9199-portal-change-loses-all-info/) (via sökutdrag), [Dispatcharr #2107](https://github.com/Dispatcharr/Dispatcharr/issues/2107): "about 12,400 movies recreated", [reel #140](https://github.com/mrafik92/reel/issues/140) (utv.) |
| Det går inte att se vad som är nytt; folk har en andra app bara för det | [AerioTV #176](https://github.com/jonzey231/AerioTV-Android/issues/176): "a second IPTV app installed only to browse new VOD arrivals" |
| Platta jättelistor med tunn metadata | [nodecast-tv #109](https://github.com/technomancer702/nodecast-tv/issues/109) |
| Trasiga serier: specialavsnitt saknas, filnamn som titlar, tomma kategorier | [iptvnator #1770](https://github.com/4gray/iptvnator/issues/1770), [reel #444](https://github.com/mrafik92/reel/issues/444) (utv.), [Jellyfin.Xtream #249](https://github.com/Kevinjil/Jellyfin.Xtream/issues/249) |
| Hela hushållet får samma katalog | [Dispatcharr #1939](https://github.com/Dispatcharr/Dispatcharr/issues/1939): "Every user gets the same catalogue" |
| Ett konto, en ström: hushållet krockar | [iptvnator #2245](https://github.com/4gray/iptvnator/issues/2245), [Jellyfin.Xtream #131](https://github.com/Kevinjil/Jellyfin.Xtream/issues/131) |
| Tidsstyrda egna samlingar, t.ex. jul bara i december | [Dispatcharr #1939](https://github.com/Dispatcharr/Dispatcharr/issues/1939) |

## Insikten

IPTV-appar kopplar allt du gör till **leverantörens rad**: favoriter, historik, var du var i en serie. Men leverantörens rader är det mest instabila i hela kedjan. De byter URL, numrerar om och lägger samma film i tio kategorier. Därför "dör" favoriter, dubbletter uppstår och historiken nollställs. Det är samma grundfel bakom tre av de vanligaste klagomålen.

MinTV har redan det som behövs för att vända på det: en försiktig TMDB-matchning (`metadata_match`, konfidens ≥ 0,92) som Trendar och Bevaka redan använder.

## Fyra idéer

### 1. Titeln äger ditt tittande *(starkast)*
Favorit, historik, framsteg och bevakning kopplas till verket (TMDB-id, för serier plus säsong och avsnitt) när matchningen är säker, och till leverantörens rad bara som reserv. Byter leverantören URL, id eller kategori finns allt kvar. Finns titeln i flera källor eller versioner är det en och samma favorit. Försvinner en titel helt visas den dämpad som "Inte hos leverantören just nu" i Favoriter och flyttas automatiskt till Bevaka. Ingen annan app vi hittat gör det.
*Chromecast:* en extra kolumn och ett index, inga nya nätverksanrop.

### 2. Veckan i din katalog
En rad, och på Hem ett kort, som visar vad som hänt sedan du senast tittade: nya filmer i genrer du ser, nya avsnitt av dina serier och bevakade titlar som dykt upp. Allt jämförs mot förra katalogläsningen, så det kräver ingen extern källa. Det gör "andra appen bara för nyheter" onödig.
*Chromecast:* jämförelsen görs vid import i bakgrunden.

### 3. Seriehälsa
Innan du börjar en serie ser du ett märke om något saknas: "Säsong 3 saknar avsnitt 4–5" eller "Säsong 6 finns inte hos leverantören". Det räknas fram genom att jämföra med TMDB:s avsnittslista. Saknade säsonger kan bevakas med samma knapp som i Bevaka.
*Chromecast:* TMDB:s säsongsdata hämtas bara för serier du öppnar, med befintlig cache.

### 4. Profilens lins
Varje profil får ett eget språk- och versionsval, till exempel svenskt tal eller svensk text först, sedan engelska. Katalogen visar då en bästa kopia per titel för just den profilen. Kategorier som profilen döljer döljs också i sökningen.
*Chromecast:* samma avgränsade insamling som i dag, bara en annan sorteringsnyckel.

Ströminfo för hushållet ("någon annan tittar just nu") är också ett verkligt behov, men den fråga om att stänga av för den som somnat som forumen föreslår har ägaren strukit. Den tas inte med.

## Till roadmapen

Idéerna ligger som C11–C14 i [ROADMAP.md](../ROADMAP.md).
