# Min TV 0.23.0-beta.3 (QA)

## Ändrat i Sport
- Mina lag på TV skiljer nu på hemma- och bortamatch: Färjestad – Skellefteå och Skellefteå – Färjestad är två olika matcher, så returmatchen döljs inte längre som en repris. En repris av samma match döljs som förut.
- Finns ingen kommande match för lagen du följer i tv-guiden säger raden Mer sport det, till exempel "Ingen kommande match för Färjestad BK i tv-guiden de närmaste 7 dagarna", i stället för att inget visas.

## Att kontrollera på enheten
- Följer du Färjestad och guiden har en kommande Färjestad-match (inte en repris): den syns i Mina lag på TV med rätt kanal och tid.
- Saknas en sådan match: Mer sport visar texten om att ingen kommande match finns.

Verifierat: enhetstester (hemma/borta, repris över stavningar, lag från OwnTV-väljaren). Full CI körs på PR:en.
