# Min TV 0.25.0-beta.2 (QA)

## Varför syns inte Färjestad i Mina lag på TV?
I 0.25.0-beta.1 sa raden "Kontroll av tv-guiden" att inget program från nu och en vecka framåt nämner Färjestad. Det kan bero på att tv-guiden inte når fram till nästa match, eller på att sökningen inte ser titeln. Raden visar nu tre saker till, så att det går att avgöra vilket:
- **Träffar i titelsökningen**: allt som sökningen hittade i guiden, före någon kontroll.
- **Senast de 2 senaste dygnen**: den senaste sändningen som nämner laget, med titel och tid (till exempel torsdagens match på Sportkanalen).
- **Sportkanalernas guide räcker till**: hur långt fram tv-guiden går för de första sportkanalerna. Ligger nästa match efter det kan den inte hittas än.

Raden syns bara när ingen match hittas. Inget annat i appen ändras.

## Att kontrollera på enheten
- Appen startar normalt (R8-optimeringen från beta.1 är kvar).
- Sport → raden under Mina lag på TV: fotografera hela raden "Kontroll av tv-guiden …".

Verifierat: full CI på GitHub (bland annat alla obligatoriska tv-tester, starten av den optimerade release-builden och prestandatestet) och lokalt alla enhetstester, med ett nytt test där en avslutad match visas som senaste sändning, samt i18n-kontrollen.
