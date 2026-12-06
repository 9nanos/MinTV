# Min TV 0.25.0-beta.6 (QA)

## Sök: Ner går till resultaten
- **Förut:** när du hade skrivit in en sökning och stängt tangentbordet hamnade fokus ofta i toppmenyn, och nästa tryck tog dig lätt till fel ställe.
- **Nu:** när du trycker Sök på tangentbordet, eller tangentbordet stängs medan du skriver, hamnar fokus på första sökresultatet. Finns inga resultat än men sökningen pågår, hamnar fokus på filterraden. Annars stannar fokus i sökfältet.

## Hem: SVT Play och Twitch ett tryck bort
- Twitch, SVT Play och Telenor Stream har flyttat till en egen kompakt rad direkt under toppbilden. Ett tryck Ner från toppbilden räcker. Förut låg de i en smal kolumn vid sidan av toppbilden och var svåra att nå.
- Twitch-kortet är kompakt och visar ohnePixel med status (LIVE och antal tittare, Offline eller Inloggning saknas). Raden är så låg att tre "Fortsätt titta"-kort fortfarande syns utan att du behöver scrolla.
- Från en kanal i "Mina kanaler" tar Upp dig via app-raden till toppbilden, och Ner tar dig tillbaka till samma kanal.

## Uppstädning
- **Inställningar:** "Sök efter uppdatering" under Snabbval är borttagen. Den ändrade samma inställning som "Uppdatera vid start" under App, som finns kvar.
- **Fellogg:** knappen "Exportera kraschrapport" är borttagen. Den exporterade egentligen en sportdump. Vanliga "Exportera" tar redan med senaste kraschen.
- **Stabilare byggen:** ett tidsberoende test i spelaren, som ibland stoppade signeringen, är rättat.

## Att kontrollera på enheten
- Sök på något, stäng tangentbordet och tryck Ner. Fokus ska vara på resultaten, inte i toppmenyn.
- Hem: tryck Ner från toppbilden. Twitch, SVT Play och Telenor Stream ska ligga på en rad, och OK ska öppna appen.
- Med påbörjade filmer eller serier ska raden "Fortsätt titta" synas på första skärmen.

Verifierat: full CI på GitHub, inklusive alla obligatoriska tv-tester. Nya tv-tester finns för sökfältets fokus (3 st) och för app-raden på Hem, både i den syntetiska hemvyn och i produktionsstarten. Lokalt: kompilering, enhetstester för Hem-navigeringen och i18n-kontrollen.
