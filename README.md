# app-kmp

App mòbil Kotlin Multiplatform per a l'ús diari al camp.

## Estat (v0.3)

- `shared/`: client de l'API (Ktor + kotlinx.serialization) amb login Keycloak,
  refresc de token, selecció de tenant i vehicles. Compila per a Android i iOS.
- `androidApp/`: app Compose amb login → tria d'explotació → llista de vehicles →
  **afegir vehicle**.
- iOS: el mòdul `shared` ja té targets iosArm64/iosSimulatorArm64; la UI (SwiftUI)
  arriba a v1.0 segons el full de ruta.

## Com executar (Android)

1. Arrenca el backend: `docker compose up` a l'arrel del monorepo.
2. Obre `app-kmp/` amb Android Studio (necessita el Gradle wrapper: si no el tens,
   executa `gradle wrapper` o deixa que Android Studio el generi).
3. Executa `androidApp` en un emulador. L'app apunta a `http://10.0.2.2:8000`
   (localhost de l'amfitrió des de l'emulador).
4. Entra amb `pages`/`pages1234` (o `treballador`/`treballador1234` si ja l'has
   afegit a una explotació des de la web).

Notes:
- v0.3 usa **password grant** (només dev) per anar de pressa; el flux definitiu
  serà Authorization Code + PKCE (AppAuth) quan toqui endurir la app.
- `usesCleartextTraffic=true` només per a dev (API en http).
