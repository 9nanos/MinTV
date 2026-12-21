# Idérunda 3: fyra idéer som ingen annan IPTV-app har

Underlag: GitHub-ärenden sorterade efter reaktioner (sökt 2026-12-20) i IPTV- och TV-appar, plus det MinTV redan har byggt (reservström, Bevaka, Seriehälsa, Fråga MinTV). Det gemensamma för alla fyra idéerna: appen lär sig av det egna hushållet, lokalt, i stället för att fråga en tjänst.

## 1. Lärd introhoppning
**Problem:** att hoppa över introt är en av de mest önskade funktionerna i TV-appar. [SmartTube #11](https://github.com/yuliskov/SmartTube/issues/11) (SponsorBlock, över 100 reaktioner) visar att folk vill slippa samma sekvens varje gång. IPTV-avsnitt har inga kapitelmärken, och de delade databaserna täcker inte leverantörernas kopior.
**Hur:** MinTV ser när du själv spolar förbi samma del i början av två avsnitt av en serie (ett hopp på 20–150 s under de första 6 minuterna som landar på samma ställe). Från tredje avsnittet hoppar appen över introt själv och visar "Hoppade över introt". Spolar du tillbaka direkt glömmer den det för serien.
**Chromecast:** bara en jämförelse av positioner, ingen ljudanalys.

## 2. Kanalens pålitlighetsminne
**Problem:** användare bygger egna proxyservrar för att slå ihop och prioritera dubbletter av kanaler, till exempel [Dispatcharr #632](https://github.com/Dispatcharr/Dispatcharr/issues/632). Ingen app minns vilken kopia som brukar hålla.
**Hur:** reservströmmen (F3) sparar varje fel och varje buffring per kanalversion. Listan "Källor" och reservordningen sorteras efter hur bra varje version har hållit de senaste 14 dagarna. En liten prick visar "brukar hålla" och "brukar strula".
**Chromecast:** några räknare per kanal i SharedPreferences.

## 3. Serien i tablån
**Problem:** Live-TV och biblioteket lever i olika världar. Den som följer en serie vet inte att nästa avsnitt sänds i kväll på en kanal man redan har, och efterfrågan på catch-up visar att folk missar sändningar ([Dispatcharr #133](https://github.com/Dispatcharr/Dispatcharr/issues/133)).
**Hur:** för serier man tittar på eller bevakar letar MinTV i EPG:n efter sändningar med samma titel. Raden "I tablån i kväll" visar "Avsnitt 5 · 21:00 på SVT1". OK ger en påminnelse, eller catch-up om avsnittet redan har börjat.
**Chromecast:** en indexerad titelsökning i EPG-tabellen när fliken öppnas.

## 4. Guidens klocka rättar sig själv
**Problem:** en tablå som ligger en eller två timmar fel är ett vanligt klagomål ([Dispatcharr #383](https://github.com/Dispatcharr/Dispatcharr/issues/383), EPG timezone offset). Användaren får gissa förskjutningen själv.
**Hur:** för kanaler där leverantören har en egen kort EPG jämför MinTV den med XMLTV. Om programmens början genomgående skiljer exakt en hel eller halv timme föreslår appen "Tablån verkar gå 1 timme fel. Rätta?".
**Chromecast:** jämförelsen görs en gång per synk på ett fåtal kanaler.

## Starkast först
1 (lärd introhoppning) byggs först som prototyp, eftersom den syns i varje serie och är helt lokal. Därefter 3, 2 och 4.
