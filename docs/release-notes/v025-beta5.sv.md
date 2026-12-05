# Min TV 0.25.0-beta.5 (QA)

## Färjestad syns direkt i Mina lag på TV
- I 0.25.0-beta.4 hittade Mina lag på TV Färjestad–HV71, som TV4 Hockey bara kallade "SHL: Swedish Hockey League" och där lagen bara stod i programbeskrivningen. Matchen visades med kanal, "Pågår nu" och reprisen 23:30. Det är kontrollerat på tv:n.
- **Nu syns matchen redan första gången du öppnar Sport.** I beta.4 letade appen i beskrivningarna innan sportkanalerna hade laddats, och försökte sedan igen först efter fem minuter. Därför kom matchen fram först efter Hem → Sport. Nu letar appen igen så fort kanalerna finns.
- **Renare titel.** Kanalens "Live"-märke hamnade mitt i titeln, före lagen. Nu står det "SHL: Swedish Hockey League: Färjestad BK – HV 71".

## Att kontrollera på enheten
- Starta appen och gå direkt till Sport. Spelar Färjestad i guiden syns matchen i Mina lag på TV utan att du behöver gå via Hem.
- Titeln har inget "Live" mellan programnamnet och lagen.
- OK på matchkortet startar kanalen.

Verifierat: full CI på GitHub (alla obligatoriska tv-tester) med ett nytt enhetstest av titeln. Beskrivningssökningen i sig är kontrollerad på tv:n i beta.4. Lokalt: enhetstester (14 av 14 för matchsökningen) och i18n-kontrollen.
