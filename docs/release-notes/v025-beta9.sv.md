# Min TV 0.25.0-beta.9 (QA)

## Kanaler startar direkt när tv:n slås på igen
- **Förut:** stängde du av tv:n med appen öppen stoppade appen spelaren och väntade på att "komma tillbaka". När tv:n slogs på igen fick appen aldrig veta det, så kanalerna gick inte att starta förrän du gick ut ur appen och in igen.
- **Nu:** när bild och ljud kommer tillbaka släpps spärren direkt, på samma sätt som när du går ut och in. Samma lucka fanns när appen öppnades via ikonen, och den är också täppt.

## Fokus på Hem-fliken vid start
- När appen startar, eller öppnas via ikonen igen, står fokus på **Hem** i toppmenyn i stället för på första kortet inne på sidan. Ner tar dig in.
- Återskapas appen av systemet står du kvar på kanalen du var på, som förut.

## Vänster i inställningarna går till menyn
- På rader med flera val (systemtema, accentfärg, layouter för TV och Film) tar ◀ dig nu tillbaka till vänstermenyn i stället för att byta värde. Värdet byter du med **OK** eller ▶.
- Sifferreglage som zoom och popup-storlek fungerar som förut: ◀ och ▶ minskar och ökar.

## Att kontrollera på enheten
- Stäng av tv:n med appen öppen, vänta en stund och slå på den. Starta en kanal från Hem: den ska starta direkt.
- Starta appen: fokus ska stå på Hem i toppmenyn.
- Inställningar › Systemtema: ◀ går till menyn, OK byter tema.

Verifierat: full CI på GitHub, inklusive alla obligatoriska tv-tester. Nya obligatoriska tv-tester kontrollerar att fokus står på Hem-fliken efter kallstart (och kvar på kanalen när appen återskapas) och att ◀ på en valrad går till menyn medan sifferrader fortfarande stegar. Nya enhetstester täcker att tv:n som slås på igen släpper spärren, men bara när appen redan är framme. Lokalt: bygget, enhetstesterna och i18n-kontrollen.
