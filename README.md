# Álbum Bajas (Android Nativo - Kotlin / Jetpack Compose)

Aplicación Android nativa para automatizar el registro de elementos de baja, captura doble de fotografías (etiqueta de inventario + activo fijo), lectura automática del número de serie y códigos de barras mediante **ML Kit OCR en el dispositivo**, sincronización en **Firebase Firestore** (con inicio de sesión de Google) y exportación directa a **Word (`.docx`)** y **Excel (`.xlsx`)** con reporte técnico detallado.

> **Nota importante sobre arquitectura:** Este proyecto ya es una aplicación **100% nativa de Android (Kotlin + Jetpack Compose + Gradle)**. No utiliza React, Vite, `package.json`, `tsconfig.json` ni Capacitor, ya que compila directamente a APK nativo sin envoltorios WebView.

---

## Cómo obtener el APK

### Opción 1: Directamente desde AI Studio
En el menú de configuración del proyecto puedes descargar el código en **ZIP**, enviarlo a **GitHub** o generar el **APK / AAB** directamente.

### Opción 2: Automáticamente en GitHub Actions
Al subir este repositorio a GitHub, el flujo incluido en `.github/workflows/build-apk.yml` compila automáticamente el APK (`./gradlew :app:assembleDebug`) y lo deja disponible para descargar en la pestaña **Actions → Artifacts (`album-bajas-debug-apk`)**.

### Opción 3: Compilación local (Android Studio o terminal)
1. Abre la carpeta raíz en **Android Studio** o ejecuta en terminal:
   ```bash
   # Restaurar debug.keystore (necesario para Google Sign-In)
   base64 -d debug.keystore.base64 > debug.keystore
   # Compilar APK Debug
   ./gradlew :app:assembleDebug
   ```
2. El APK quedará generado en:
   `app/build/outputs/apk/debug/app-debug.apk`

---

## Estructura Principal
- `app/src/main/java/com/example/` — Código Kotlin (UI Compose, ViewModels, Repositorio Firestore, OCR ML Kit, Exportadores `.docx` y `.xlsx`).
- `app/google-services.json` — Configuración de Firebase del proyecto.
- `firestore.rules` — Reglas de seguridad de Firestore aisladas por usuario.
- `.github/workflows/build-apk.yml` — Compilación automática del APK en GitHub Actions.
