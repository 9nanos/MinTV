# Release-checklista: Sport › Mina lag på TV (Färjestad)

Körs på riktig tv (Chromecast with Google TV) före varje Stable-release, med
testversionen Min TV Test (QA) av samma commit.

Så går det till:
1. Signera commiten som QA: Actions › Min TV approved signing › Run workflow,
   kanal `qa`. Fältet för tv-checklistan lämnas tomt; QA har ingen spärr.
2. Installera Min TV Test på tv:n (en egen app bredvid Min TV) och kör listan
   nedan i den.
3. Signera samma commit som Stable och skriv dagens datum (ÅÅÅÅ-MM-DD) i
   fältet `lagsidan_tv_check`. Förkontrollen stoppar Stable om datumet saknas
   eller är äldre än 14 dagar, eller om samma commit inte har signerats som QA. Bocka av varje rad; skriv ned avvikelser med tid, kanal och
guidens titel.

Enhetstesterna (`TeamOnChannelsTest`, `SportMatchingTest`, `LeaguePageListsTest`)
täcker matchningen av titlar, dubbletter, repriser, Stockholmstid och ligalistor.
`LagsidanReleaseGateTest` läser en hel matchkväll för Färjestad ur XMLTV
(`app/src/test/resources/lagsidan-epg/`) och kontrollerar raden före, under och
efter matchen, dagen efter och när guiden tagit slut. Signeringen kräver grön
`check-and-build` på release-SHA:n, och den checken fäller om testet hoppas över
eller saknas (`tools/release/require_release_gate.py`). `MinTvSportRowsTest`
krävs på samma sätt i `home-device-regressions`. Det här är det som bara går att se på riktig tv.

## Förberedelse
- [ ] Profilen följer Färjestad BK (Inställningar › Profiler › Mina lag).
- [ ] Guiden är uppdaterad i dag (Inställningar › Guide).
- [ ] Notera hur långt guiden når: under raden står "Ingen match till …" när ingen match finns.

## En matchdag för Färjestad
- [ ] Raden visar matchen med rätt dag och tid i svensk tid ("I dag 19:00").
- [ ] Kanalen är den som sänder (TV4 Hockey / TV4 Sport Live N / Sportkanalen), även när kanalens guide kommer från en guidekoppling.
- [ ] Sänds matchen på flera kanaler blir det ett kort, "Kanal + N till".
- [ ] När Färjestad möter ett annat lag du följer blir det ett kort.
- [ ] Kortet blir Live inom en halv minut efter matchstart.
- [ ] OK på Live-kortet spelar rätt kanal; Tillbaka ger fokus på samma kort.
- [ ] Matchen finns kvar hela sändningen, också vid förlängning.
- [ ] Kortet försvinner inom en halv minut efter sändningens slut.
- [ ] En repris samma kväll är märkt som repris och ligger efter den riktiga matchen.
- [ ] Förmatch, studio, sammandrag och höjdpunkter syns inte som match.

## Utan match
- [ ] Inga matcher i guiden: raden säger det och visar senaste matchen de två senaste dygnen.
- [ ] Inga följda lag: raden syns inte.

## D-pad
- [ ] ▲ från flikarna under raden landar på det kort som senast hade fokus.
- [ ] ◀ ▶ går mellan korten utan att hoppa ur raden.
- [ ] Efter uppspelning och Tillbaka står fokus på kortet som spelades.

## Ligasidor (SHL och övriga)
- [ ] Matcher: pågående och kommande först, uppskjutna och inställda sist.
- [ ] "Denna omgång" visar nästa riktiga omgång, inte en uppskjuten match.
- [ ] Byte mellan ligor öppnar den nya ligans första flik.

## Andra lag (stickprov)
- [ ] AIK: visar inte Skellefteå AIK:s matcher.
- [ ] Växjö och HV 71 hittas med svenska bokstäver och med mellanslag ("HV 71").
- [ ] CHL-match mot utländskt lag syns.
