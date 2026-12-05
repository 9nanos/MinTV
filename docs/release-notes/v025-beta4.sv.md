# Min TV 0.25.0-beta.4 (QA)

## Mina lag på TV hittar matcher som bara heter som programmet
- **Matcher med programnamn som titel hittas nu.** TV4 kan kalla en match för till exempel "Hockeylördag" och skriva lagen bara i programbeskrivningen. Tidigare letade appen bara i titlar och missade sådana matcher. Nu läses även beskrivningarna på sportkanalerna när ingen titel nämner laget. Ett program räknas som matchen när beskrivningen nämner just Färjestad och ett annat lag, och det inte är en studio- eller höjdpunktssändning. Det visas som "Hockeylördag: Färjestad BK – HV 71" med kanal och tid.
- Står laget i titeln används titeln som förut.

## Hur långt tv-guiden räcker
- I 0.25.0-beta.3 stod det fortfarande "de närmaste 7 dagarna". Appen läste hur långt guiden räcker innan sportkanalerna hunnit laddas. Nu läses det när kanalerna finns, så raden säger till exempel "Ingen match för Färjestad BK i tv-guiden, som just nu räcker till imorgon 16:25."

## Att kontrollera på enheten
- Sport → Mina lag på TV: står det ingen match ska texten säga hur långt guiden räcker, inte "7 dagarna".
- När Färjestad spelar på en kanal i guiden, även under ett programnamn som "Hockeylördag", syns matchen med kanal och tid. OK startar kanalen.
- Sport → Mina lag: inga främmande matcher under "Sport på dina kanaler nu" (från beta.3).

Verifierat: full CI på GitHub, med två nya enhetstester av matchsökningen (match som bara står i beskrivningen, där studioprogram, höjdpunkter, program med flera matcher och avslutade program inte räknas; titel går före beskrivning) och alla obligatoriska tv-tester. Lokalt: enhetstester (13 av 13 för matchsökningen) och i18n-kontrollen.
