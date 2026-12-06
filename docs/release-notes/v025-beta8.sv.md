# Min TV 0.25.0-beta.8 (QA)

## Välj själv om apparna ska synas på Hem
- Under Inställningar › Anpassa startsidan finns nu två val: **Dölj Twitch på Hem** och **Dölj SVT Play och Telenor Stream på Hem**. Valen sparas per profil.
- Döljer du båda försvinner hela app-raden. Ner från toppen går då direkt till kanalerna.
- Vill du ha tillbaka dem trycker du på samma knapp igen. Den heter då Visa … på Hem.

## Städat i Anpassa startsidan
- De gamla knapparna för att visa, dölja och flytta sektioner är borttagna. De påverkade inte nuvarande Hem alls. Kvar finns förhandsvisningen av livekanaler och de två nya valen.

## Att kontrollera på enheten
- Dölj Twitch och gå tillbaka till Hem. Bara SVT Play och Telenor Stream ska synas på raden.
- Dölj även SVT Play och Telenor Stream. Raden ska vara borta, och Ner från toppen ska gå direkt till kanalerna.
- Byt profil. Den andra profilen ska ha kvar sina egna val.

Verifierat: full CI på GitHub, inklusive alla obligatoriska tv-tester. Ett nytt obligatoriskt tv-test kontrollerar att app-raden är borta och att Ner och Upp hoppar mellan toppen och kanalerna. Enhetstestet för Hem-navigering täcker nu alla radkombinationer med och utan app-raden. Lokalt: bygget, enhetstestet och i18n-kontrollen.
