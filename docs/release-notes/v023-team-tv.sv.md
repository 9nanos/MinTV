# Min TV 0.23.0-beta.1 (QA)

## Nytt och ändrat

**Mina lag på TV**
- Ny rad i Sport, direkt under Sport på TV nu: matcher för lagen du följer de närmaste sju dagarna, hämtade ur din egen tv-guide. Varje kort visar match, dag och tid samt kanalen den sänds på. OK startar kanalen. Pågår matchen står det "Pågår nu".
- Laget hittas oavsett hur guiden stavar det: Färjestad, Färjestads BK, FBK och Farjestad är samma lag (likaså till exempel Leksand och Leksands IF). Titeln måste också nämna ett annat känt lag eller hockey, så att dokumentärer och andra program inte räknas som matcher.
- Samma match på flera kanaler eller spellistor blir ett kort som visar alla kanaler.
- Ingen matchtjänst eller hämtning från nätet behövs: allt kommer från tv-guiden som redan finns i appen. Raden uppdateras var femte minut när Sport är öppen.

**Min hockey**
- Det gamla felet "Det gick inte att hämta matcherna" visas inte längre. Finns lagets matcher i tv-guiden står det att de finns ovanför, annars att inga matcher hittades den närmaste veckan.

## Att kontrollera på enheten
- Följ Färjestad (Inställningar → Mina lag). Öppna Sport: raden Mina lag på TV visar kommande Färjestad-matcher med rätt kanal och tid.
- OK på ett kort startar kanalen, och Bakåt går tillbaka till samma kort.
- Jämför med TV-guiden: samma match, samma kanal, samma tid.
- Följer du inget lag, eller finns ingen match i guiden, visas ingen rad och inget felmeddelande.

Verifierat: enhetstester för sökningen (stavningar, kanaler, dokumentärer och andra lag bortsorterade). Full CI körs på PR:en.
