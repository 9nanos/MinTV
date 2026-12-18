# IPTV-katalogen: vad som skaver och idén "Bevaka"

*Djupdykning 2026-12-18. Fortsättning på [MinTV 2027](mintv-2027.md).*

## Vad svenska tittare säger

Källa: Flashbacks stortråd för IPTV ("Nya stortråden för IPTV-diskussioner/support", forumet Streamingtjänster), läst via sökfunktionen. Reddit gick inte att öppna från den här miljön.

| Vad | Inlägg |
|---|---|
| Oändligt utbud men inget att se | DerMaulwurf, 2026-12-13: "typ oändligt med filmer/tvserier ändå hittar jag inget att kika på" |
| Sök på en serie ger en platt lista av allt, svårt att hitta rätt säsong | kalleblomqvest via DerMaulwurf, 2026-12-13 |
| Saknar mapparna "new series" och "new movies" | Yungez, 2024-12-04 |
| Avsnitt ligger i en enda lång lista, "tar år och dagar att scrolla" | kalleblomqvest via Yungez, 2024-12-04 |
| Saknade omslag på de flesta filmer och serier | Jay9, 2025-03-01 |
| Hela säsonger saknas hos leverantören (t.ex. sista säsongen av en serie) | Jagheterpinto via Ugglan85, 2024-11-28 |
| Rådet för att välja leverantör: sök upp tio filmer du vill se och se om de finns | samma inlägg |
| Serier bockas inte av och återupptas inte där man slutade | Jagheterpinto via Kad666, 2024-09-09 |
| Filmer utan ljud (DTS) och undertexter som inte går att välja trots "[multi-subs]" | RavyBaby 2025-11-30, kakkaduva 2024-10-15 |

Sökningen: <https://www.flashback.org/sok/?query=tivimate+filmer+serier&search_post=1>.

## Insikten

Tittaren kommer inte till katalogen tom på idéer. Hen har redan en lista i huvudet ("tio filmer jag vill se"), men katalogen är byggd för att bläddras. Alla IPTV-appar, MinTV inräknad, visar bara det som redan finns. Det som saknas är osynligt, och det som dyker upp i morgon märker ingen.

IPTV skiljer sig från Netflix på en avgörande punkt: katalogen växer varje dag med nya premiärer och avsnitt. Det gör att appen kan **leta åt dig** i stället för att du letar i den.

## Idén: Bevaka

1. I Film och Serier finns raden **"Finns inte hos dig än – bevaka"**. Den visar det som trendar på TMDB men saknas i ditt bibliotek, och titlar du redan bevakar. Tryck OK så bevakas titeln (kortet visar "Bevakas ✓"). Tryck igen för att sluta.
2. Varje gång katalogen läses kontrollerar MinTV dina bevakningar med samma försiktiga matchning som Trendar (TMDB-id, eller exakt titel plus år).
3. När leverantören lägger till titeln hamnar den överst: **"Bevakat – finns nu i ditt bibliotek"**.

Allt sparas lokalt per profil, högst 100 titlar. Barnprofiler ser aldrig raden, eftersom den visar affischer utanför den egna katalogen. Ingen extra nätverkstrafik: raden bygger på trendlistan som redan hämtas en gång per dygn.

### Nästa steg

- Bevaka från sökningen: söker du något som inte finns, erbjud "Bevaka" i stället för en tom träfflista.
- Bevaka "kommande" från TMDB (premiärer de närmaste månaderna).
- Säg till på Hem och i Google TV:s Watch Next när en bevakad titel dyker upp.
- Serier: bevaka nästa säsong, och visa "säsong 5 saknas hos din leverantör" i stället för tystnad.
