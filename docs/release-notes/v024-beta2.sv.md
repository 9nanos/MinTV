# Min TV 0.24.0-beta.2 (QA)

## Rättat i Sport
- **Mina lag på TV hittar Färjestad igen.** Tv-guiden söktes en vecka bakåt med en gräns för antalet träffar, och med många kanaler och repriser fylldes gränsen av gamla sändningar innan kvällens match kom med. Nu söks det som sänds nu och framåt för sig, och tidigare sändningar för sig, bara för att känna igen repriser.
- **Repriser visas, märkta "Repris".** En match som sänds igen (till exempel Skellefteå – Färjestad på TV4 Hockey 21:30 efter matchen 19:00) visas nu med kanal och tid och texten Repris, efter de riktiga matcherna, i stället för att döljas. Raden säger bara "Ingen kommande match" när guiden verkligen saknar Färjestad.
- **SHL och HockeyAllsvenskan är borttagna ur ligorna.** De visade tomma tabeller och tomma kalendrar, eftersom resultatkällan (ESPN) inte har dem. Följer du SHL i sportinställningarna försvinner valet av sig självt. Färjestad på TV hittas fortfarande via tv-guiden.

## Navigering
- Min TV:s rader **Sport på TV nu** och **Mina lag på TV** ligger nu överst, ovanför OwnTV:s rubrik med Live, Kalender, Ligor och sportvalen. Från kanalraden räcker ett Upp-tryck till toppmenyn, och sportvalen (Fotboll, Ishockey, Golf) styr bara det som ligger under dem.
- Ned från toppmenyn går till det kanalkort du senast stod på, och Bakåt från en kanal går till samma kort.

## Att kontrollera på enheten
- Sport → Ned: fokus på Sport på TV nu. Upp går direkt till toppmenyn.
- Mina lag på TV: Färjestads match syns med kanal och tid. En repris är märkt Repris.
- Ligor: SHL finns inte längre. Golf (PGA Tour) finns kvar i Kalender.
- Ned från Mina lag på TV når Live, Kalender, Ligor och sportvalen, och därefter OwnTV:s matcher.

Verifierat lokalt: enhetstester för hela appen (bland annat matchsökningen med guidens egen titel "SHL : SHL: Skelleftea - Färjestad Karlstad (M)", repriser och 300 gamla sändningar före kvällens match), Core-tester för sport och inställningsimport, i18n-kontrollen och kompilering av enhetstesterna. Full CI körs på PR:en.
