# Min TV 0.25.0-beta.7 (QA)

## Toppmenyn beter sig likadant på alla flikar
- **Förut:** OK på TV, Film, Serier eller Profil hoppade direkt ner i sidan, medan Hem och Sport stannade på fliken. Det gjorde det lätt att tappa bort sig.
- **Nu:** OK öppnar fliken och fokus stannar kvar på den, oavsett vilken flik det är. Ner tar dig in på sidan.

## Bara ett SVT1 på Hem
- Kanalraden på Hem visar ett kort per kanal. SVT1 Värmland och andra regionala varianter räknas som samma kanal som SVT1 på Hem. Detsamma gäller SVT2.
- Varianterna finns kvar på TV-sidan och går att välja som vanligt. Din kanalordning avgör vilken variant Hem visar.

## Viaplay under Sport
- Kanaler som heter Viaplay Sport 1–9, Viaplay Sport Premium, Extra, Hockey, Motor, Vinter, Fotboll och Golf känns nu igen som svenska sportkanaler. Förut hamnade de under Övrigt eller syntes inte alls.
- De syns i TV › Sport och i Sport-flikens kanalrad med det som sänds just nu, efter TV4:s hockey- och sportkanaler. V Sport och Eurosport visas också där. Viaplay Vinter och Eurosport brukar sända längdskidor.

## Att kontrollera på enheten
- Tryck OK på TV, Film och Serier i toppmenyn. Fokus ska stanna på fliken, och Ner ska ta dig in.
- Hem: bara ett SVT1-kort i kanalraden.
- Sport-fliken: Viaplay-kanalerna ska synas i kanalraden, och i TV › Sport. Heter de något annat i din kanallista, skicka gärna namnen.

Verifierat: full CI på GitHub, inklusive alla obligatoriska tv-tester. Ett nytt tv-test trycker OK på varje flik och kontrollerar att fokus stannar. Nya enhetstester finns för ett kort per kanal på Hem, för igenkänning av Viaplay-kanalerna och för Sport-flikens kanalordning. Lokalt: Swedish-, Hockey- och SHL-testerna samt i18n-kontrollen.
