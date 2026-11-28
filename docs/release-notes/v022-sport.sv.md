# Min TV 0.22.0-beta.1 (QA)

## Nytt och ändrat

**Sport börjar med det du kan titta på**
- Ny första rad i Sport: **Sport på TV nu**. Dina sportkanaler med det som sänds nu och härnäst (från sparad tv-guide). Ett tryck på OK startar kanalen. Ingen matchdata behövs.
- Raden slutar med **Alla sportkanaler**: bläddra bland kategorier och välj vilken kanal som helst. Ett vanligt kanalval kontrolleras aldrig mot nästa hockeymatch.
- När du går in i Sport från toppmenyn hamnar fokus på första sportkanalen. Tillbaka från en kanal eller från Utforska går till exakt samma kort som du lämnade.
- Kanalraden blinkar inte längre bort när tv-guiden eller kanallistan uppdateras i bakgrunden.

**En Sport i stället för flera**
- Resultat, kalender, ligor, lag- och matchsidor från OwnTV öppnas nu inne i Sport: **Utforska sport → Resultat & kalender**. Tillbaka går till rutan du kom från.
- Lag från Inställningar → Mina lag och matchknappen i spelaren öppnar också sidan inne i Sport, inte som en separat sida.

**SHL och HockeyAllsvenskan bland alla ligor**
- SHL och HockeyAllsvenskan finns nu i resultat, kalender och ligor, med data från Svenska Ishockeyförbundets publika schema och tabell (samma källa, samma samtycke och samma begränsningar som tidigare). Övriga ligor kommer som förut.
- Tabellerna visar M V O F MS P med riktiga siffror. Övertidsförluster finns inte i källan och visas därför inte.
- En match räknas aldrig som pågående bara för att starttiden har passerat. Resultat visas när källan har dem.
- "Idag" räknas efter svensk tid, även efter midnatt.
- Är den svenska hockeydatan avstängd visas inga matcher, inget felmeddelande om ESPN.

**Kanaler hittas även när lagnamnen stavas olika**
- Tv-guidens lagnamn matchas mot SHL- och HA-lag även när de skrivs olika: Färjestad, Färjestads BK, FBK och Farjestad är samma lag; Leksand och Leksands IF likaså. Båda lagen måste finnas i programtiteln.

**Med från 0.21.0-beta.2**
- Rättningen för att appen kraschade vid start på Android TV (kodoptimeringen i release-bygget är fortfarande avstängd).

## Att kontrollera på enheten
- Sport öppnas med fokus på första sportkanalen, och OK startar den. Bakåt från spelaren går till samma kanalkort.
- Programinformationen på korten stämmer med TV-fliken. Saknas guide står det "Ingen programinformation".
- Alla sportkanaler → kategori → kanal spelar. Ett Bakåt-tryck från kategorilistan går tillbaka till Sport.
- Utforska sport → Resultat & kalender öppnas, flikarna Resultat, Kalender och Ligor fungerar, och Bakåt går till rutan.
- Ligor → SHL: tabellen visar rimliga siffror i M V O F MS P. Ett lag i tabellen öppnar lagets matcher.
- En SHL-match med en kanal i tv-guiden: kanalen hittas fast lagnamnen stavas olika.
- Inställningar → Mina lag → ett lag öppnas inne i Sport, och Bakåt fungerar.

Verifierat i CI: bygge, enhetstester, lint, uppstarts-, Home-, signerings- och uppgraderingstester, i18n och den syntetiska prestandaresan (5 av 5 körningar efter sista navigeringsrättningen).
