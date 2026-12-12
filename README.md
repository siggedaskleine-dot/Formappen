# FormPoängen

Android-app som listar dagens fotbollsmatcher i alla ligor (via [API-Football](https://www.api-football.com/)) och ger varje lag en formpoäng:

- **+0,1** för varje gjort mål i lagets 5 senaste matcher
- **−0,1** för varje insläppt mål i lagets 5 senaste matcher

Matcherna visas med 1X2-odds, kan sorteras på starttid, poängskillnad eller bästa lag, och kan klickas för att jämföra lagens form sida vid sida.

## Installera

Ladda ner `FormPoangen.apk` från senaste [release](../../releases/latest) på mobilen och installera den (tillåt installation från okänd källa). Första gången frågar appen efter din API-Football-nyckel; den sparas bara på telefonen.

## Anropsbudget

Gratisnivån ger 100 anrop per dag och 10 per minut. Därför:

- dagens matchlista hämtas med ett anrop och sparas i 30 minuter,
- formen hämtas bara för matcher som syns på skärmen (eller som du öppnar) och sparas i 24 timmar per lag,
- odds hämtas per match före avspark och sparas i 6 timmar.

Automatisk hämtning och odds kan stängas av under Inställningar.

## Bygga

GitHub Actions bygger en signerad APK vid varje push till `main`. Lokalt: `./gradlew assembleRelease` (kräver Android SDK). En API-nyckel kan byggas in via miljövariabeln `FOOTBALL_API_KEY` eller `football.apiKey` i `local.properties`, men bygg bara in den om APK:n inte delas.
