# Álbum Bajas (Android Nativo - Kotlin / Jetpack Compose)

Aplicación Android nativa para automatizar el registro de elementos de baja, captura doble de fotografías (etiqueta de inventario + activo fijo), lectura automática del número de serie y códigos de barras mediante **ML Kit OCR en el dispositivo**, sincronización en **Firebase Firestore** (con inicio de sesión de Google) y exportación directa a **Word (`.docx`)** y **Excel (`.xlsx`)** con reporte técnico detallado.

> **Nota importante sobre arquitectura:** Este proyecto ya es una aplicación **100% nativa de Android (Kotlin + Jetpack Compose + Gradle)**. No utiliza React, Vite, `package.json`, `tsconfig.json` ni Capacitor, ya que compila directamente a APK nativo sin envoltorios WebView.

---

## Cómo obtener el APK

### Opción 1: Directamente desde AI Studio
En el menú de configuración del proyecto puedes generar el **APK / AAB** directamente o descargar el código en **ZIP**.

### Opción 2: Automáticamente en GitHub Actions
Al subir este repositorio a GitHub, el flujo `.github/workflows/build-apk.yml` compila el APK (`./gradlew :app:assembleDebug`) y lo publica en **Actions → Artifacts (`album-bajas-debug-apk`)**.

**Importante sobre `app/google-services.json`:**
Si al subir el proyecto a GitHub no se incluyó el archivo `app/google-services.json` (necesario para Firebase y Google Sign-In, donde se genera `default_web_client_id`), tienes dos opciones:
1. Copiar `app/google-services.json` desde el proyecto descargado en ZIP y subirlo a `app/google-services.json` en tu repositorio, **o bien**
2. En GitHub ir a **Settings → Secrets and variables → Actions → New repository secret**, crear el secreto `GOOGLE_SERVICES_JSON` y pegar el contenido completo de `app/google-services.json`. El workflow lo restaurará automáticamente antes de compilar.

### Opción 3: Compilación local (Android Studio o terminal)
1. Asegúrate de tener `app/google-services.json` en su carpeta.
2. Ejecuta:
   ```bash
   base64 -d debug.keystore.base64 > debug.keystore
   ./gradlew :app:assembleDebug
   ```
3. El APK quedará en `app/build/outputs/apk/debug/app-debug.apk`.

### Solución de error `Tag number over 30 is not supported` en GitHub Actions
Este error ocurre cuando el archivo `debug.keystore` subido a GitHub está dañado o contiene texto (por ejemplo, el contenido de `debug.keystore.base64` sin decodificar). Para solucionarlo:
1. Elimina el archivo `debug.keystore` de tu repositorio en GitHub (`.gitignore` lo ignora y no debe subirse como texto).
2. Asegúrate de conservar `debug.keystore.base64` y de usar el flujo `.github/workflows/build-apk.yml`, que decodifica `debug.keystore.base64` automáticamente antes de compilar.

