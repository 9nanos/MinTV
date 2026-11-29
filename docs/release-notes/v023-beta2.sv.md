# Min TV 0.23.0-beta.2 (QA)

## Ändrat i Mina lag på TV
- Repriser visas inte längre. Har en match redan sänts tidigare i tv-guiden räknas senare sändningar av samma match som repriser, även när titeln stavas annorlunda (Färjestad – Skellefteå / Färjestads BK – Skellefteå AIK). Program märkta repris, (R), höjdpunkter, sammandrag eller studio räknas inte heller.
- Lag du följer i OwnTV:s lagväljare (Sport → inställningar) tas också med. Svenska hockeylag hittas som tidigare i alla stavningar; andra lag visas när de sänds på en sportkanal.

## Ändrat i Sport
- Det tomma kortet "Min hockey" längst ned är borta. När den gamla hockeyläsaren inte har någon match visas i stället en enkel rad, Mer sport, med Välj kanal, Välj lag och Utforska sport. Var laget spelar visas i Mina lag på TV.

## Att kontrollera på enheten
- Mina lag på TV visar bara Färjestads kommande eller pågående matcher, inga repriser.
- Ett lag valt i OwnTV:s lagväljare syns i raden när det sänds på en sportkanal.
- Längst ned i Sport finns raden Mer sport, och alla tre knapparna går att nå och använda med fjärrkontrollen.

Verifierat: enhetstester för reprisfiltret, stavningar och lag från OwnTV-väljaren. Full CI körs på PR:en.
