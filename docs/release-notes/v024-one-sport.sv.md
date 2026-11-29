# Min TV 0.24.0-beta.1 (QA)

## En Sport-sida
- Sport-fliken är nu OwnTV:s Sport-sektion direkt: resultat, kalender, ligor, lag- och matchsidor och "Sport på dina kanaler nu". Lagen och sporterna du väljer i OwnTV:s sportinställningar (till exempel golf) styr vad sidan visar.
- Överst ligger två rader från Min TV:
  - **Sport på TV nu**: dina sportkanaler med det som sänds nu. OK startar kanalen, och Bakåt från spelaren går till samma kort.
  - **Mina lag på TV**: kommande och pågående matcher för lagen du följer, hämtade från den sparade tv-guiden, med tid och kanal. OK startar kanalen. Både lag från Min TV (till exempel Färjestad) och lag från OwnTV:s lagväljare räknas. Saknas en match i guiden de närmaste 7 dagarna står det på raden i stället för att raden är tom.
- Lagnamn känns igen även när guiden stavar dem olika (Färjestad, Färjestads BK, FBK, Farjestad). Hemma- och bortamatch är två olika matcher, och repriser av samma match visas inte.
- Borttaget: Min TV:s gamla Sport-översikt med hero-kort, Utforska sport-hubben, raden Mer sport och blocket Min hockey längst ned.

## Att kontrollera på enheten
- Sport → Ned: fokus hamnar på första kortet i Sport på TV nu, och OK startar kanalen. Bakåt från spelaren går tillbaka till samma kort.
- Följer du Färjestad och guiden har en kommande Färjestad-match: den syns i Mina lag på TV med rätt kanal och tid. Saknas matchen står det på raden.
- Längre ned: OwnTV:s resultat, kalender och ligor, och de sporter du har valt (till exempel golf).
- Upp från sidan går tillbaka till Sport i toppmenyn.

Verifierat: kompilering av app och enhetstester (inklusive matchsökning i tv-guiden: stavningar, hemma/borta och repriser) samt i18n-kontrollen lokalt. Full CI körs på PR:en.
