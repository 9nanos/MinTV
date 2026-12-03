# Min TV 0.25.0-beta.1 (QA)

## Navigering i Sport
- **Upp tillbaka till rätt kort.** Går du från ett kort i Sport på TV nu ned till Mina lag på TV, eller längre ned på sidan, tar Upp dig nu tillbaka till samma kanalkort som du lämnade. Tidigare kunde fokus hamna på första kortet när raden hade rullats bort.
- Samma sak i **Mina lag på TV**: Upp från sidan under raden går till matchkortet du senast stod på.
- Ned från ett kanalkort långt till höger går till matchkortet rakt under, inte alltid till det första.

## Snabbare och mindre app
- **R8-optimeringen är påslagen igen.** Den stängdes av i 0.21 efter en krasch vid start på tv:n. Appen blir mindre och koden effektivare. Det här är den viktigaste sak att kontrollera i den här versionen.
- Den gamla Sport-översikten och Utforska sport-hubben, som inte längre gick att nå, är borttagna ur koden. Ingen synlig skillnad.

## Bakom kulisserna
- CI startar nu den riktiga release-builden i emulatorn (krympt och optimerad som den levereras), kontrollerar alla klasser i förväg och startar appen två gånger med fjärrkontrollen. 0.21:s krasch syntes bara i release-builden; nu provas den före varje release.

## Att kontrollera på enheten
- Appen startar normalt och Hem visas. Starta om appen en gång till. Kraschar den vid start: hör av dig direkt, då stängs optimeringen av igen.
- Sport → Ned → Höger några steg i Sport på TV nu → Ned till Mina lag på TV → Ned → Upp, Upp: fokus är tillbaka på samma kanalkort.
- Starta en kanal från Sport, Bakåt: samma kort har fokus.
- Bläddra i Tv-guiden, Filmer och Serier och spela något: inget ska skilja sig från 0.24.

Verifierat: full CI på GitHub, bland annat 158 obligatoriska tv-tester (med nya tester av Sport-raderna: ingång, Upp/Ned, omladdning, profilbyte, retur från långt ned, matchkort med Repris och kanaletiketter, tomt läge) och den nya starten av den optimerade release-builden utan verifieringsfel eller krasch. Lokalt: enhetstester, i18n-kontrollen och release-bygget.
