# OpenChat

Interfaz en Kotlin con Jetpack Compose.

Build release sin firmar con R8 en modo completo y reglas agresivas (ver `app/proguard-rules.pro`). El APK se compila en GitHub Actions con un runner Ubuntu (`.github/workflows/build.yml`).

Descarga `app-release-unsigned.apk` desde la pestana Actions, en el artefacto `OpenChat-release-unsigned`. Al no estar firmado, Android no lo instala directamente hasta que lo firmes.
