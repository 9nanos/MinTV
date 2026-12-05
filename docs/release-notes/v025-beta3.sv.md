# Min TV 0.25.0-beta.3 (QA)

## Sport: Mina lag visar bara dina lag
- **"Sport på dina kanaler nu" följer nu knapparna ovanför.** Med Mina lag valt visades all sport som gick just då (college football, U17-VM, Champions League Magazine), fast inget av det var dina lag. Nu visas där bara program vars titel nämner ett lag du följer, och annars döljs raden. Väljer du en sport, till exempel Golf eller Fotboll, visas bara den sporten. Utan något val visas allt som förut.
- Fotboll betyder fotboll: amerikansk fotboll räknas inte längre dit.

## Mina lag på TV säger hur långt tv-guiden räcker
- Tv-guiden från din leverantör räcker bara cirka ett dygn framåt (just nu till i morgon 16:25), inte en vecka. Raden sa "de närmaste 7 dagarna", vilket var fel. Nu står det till exempel: "Ingen match för Färjestad BK i tv-guiden, som just nu räcker till imorgon 16:25." Matcher längre fram dyker upp av sig själva när guiden uppdateras.
- Den tekniska kontrollraden med siffror är borttagen. Den behövs inte längre: både Mina lag och appens sökning visade samma sak, att guiden ännu inte har någon Färjestad-match.
- Finns en nyligen spelad match kvar i guiden visas den som "Senaste match".

## Att kontrollera på enheten
- Sport → Mina lag: "Sport på dina kanaler nu" visar inga främmande matcher.
- Sport → Alla: raden visar all sport som förut. Sport → Golf: bara golf.
- Mina lag på TV utan match: texten säger hur långt guiden räcker.
- När Färjestads nästa match finns i guiden (oftast dagen före) syns den i Mina lag på TV med kanal och tid.

Verifierat: full CI på GitHub, med nya enhetstester av filtret (Mina lag, sportval, inget val, fotboll mot amerikansk fotboll) och de befintliga testerna av matchsökningen och Sport-raderna. Lokalt: enhetstester och i18n-kontrollen.
