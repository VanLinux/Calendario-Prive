# Calendario-Privé 1.1.0

En Ajustes puedes exportar encuentros y ciclos por separado en CSV sin cifrar. Para migrar usa Crear respaldo y Verificar antes de quitar una instalación de prueba. Restaurar reemplaza el diario. En Personas activa el seguimiento con consentimiento, registra el inicio y ajusta las estimaciones con la duración habitual o el historial. Puedes corregir cualquier fecha desde el perfil.

Para configurar la primera firma desde Linux con GitHub CLI autenticado y JDK instalado, ejecuta `bash publicar.sh` desde la raíz del repositorio. Conserva una copia segura del directorio de firma. Para las siguientes publicaciones usa el flujo Distribuir Privé con la misma firma.

Calendario personal para llevar registro de actividad sexual.

Privé es un diario personal para Android. Al desbloquearlo se abre el calendario del mes actual. Toca una fecha para registrar un encuentro nuevo o consultar los que ya guardaste. Los perfiles, lugares y actividades quedan disponibles en los siguientes registros.

## Funciones

- Calendario con selección de mes y persona, registros múltiples por fecha, historial retroactivo y resumen por día.
- Encuentros con varios participantes y actividades, lugar, hora opcional, cinco estados de preservativo, detalles por alcance, estrellas y observaciones.
- Perfiles con alias, contacto opcional, fotografía, color e historial. Archivo de perfiles y catálogos, desvinculación o eliminación de encuentros exclusivos al borrar un perfil.
- Seguimiento menstrual voluntario, historial de sangrado y estimaciones por perfil. Las fechas registradas se distinguen de las estimadas.
- Estadísticas e historial con filtros combinables, periodos de referencia, gráficas y mapa de calor anual.
- Inicio protegido por la credencial o biometría del sistema, diario local cifrado y bloqueo configurable al salir.
- Copia integral .prive con contraseña independiente. Ajustes permite crear, verificar y restaurar en otro teléfono, además de programar recordatorios.
- Temas Sistema, Claro, Oscuro y AMOLED. Cinco acentos, opciones de privacidad del calendario y navegación lateral en ventanas amplias.

## Instalar y actualizar

[Descargas de Privé en GitHub](https://github.com/VanLinux/Calendario-Prive/releases)

El mínimo declarado es Android 8.0 (API 26). Consulta qué versiones se probaron en [el reporte de pruebas](docs/TEST_REPORT.md). El identificador de la app es `com.vanlinux.prive`. La versión inicial usa `versionCode = 2`.

El APK de prueba se firma con el certificado de depuración del entorno. Para probarlo, abre el APK en Android y confirma la instalación o usa `adb install Prive-1.0.0-debug.apk` con la depuración USB habilitada. Configura primero un PIN, patrón o contraseña de Android. Compara el SHA-256 de la descarga con el reporte mediante `sha256sum Prive-1.0.0-debug.apk` en Linux o `Get-FileHash Prive-1.0.0-debug.apk` en PowerShell.

Para actualizar sobre una instalación existente se necesita el mismo identificador, el mismo certificado de firma y un código de versión adecuado. Guarda un respaldo .prive y verifícalo antes de pasar del APK de prueba a una futura distribución con otro certificado. Puedes restaurarlo con su contraseña después de instalar esa distribución.

## Compilar desde el código

Necesitas Android Studio o la línea de comandos con JDK 17 o 21, Android SDK Platform 36, Build Tools 35.0.0 y acceso a Google Maven y Maven Central para resolver las dependencias. En Android Studio abre esta carpeta como proyecto Gradle. En terminal, configura `ANDROID_HOME` o el `sdk.dir` de un `local.properties` local.

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebugAndroidTest
./gradlew :app:connectedDebugAndroidTest
```

En Windows usa `gradlew.bat`. La última tarea requiere un emulador o teléfono Android conectado. El APK queda en `app/build/outputs/apk/debug/`. El proyecto incluye el Gradle Wrapper con el SHA-256 de la distribución, y el esquema inicial exportado por Room.

| Componente | Versión fijada |
|---|---|
| Android SDK | min 26, compile 36, target 35 |
| Gradle y AGP | 8.11.1 y 8.10.1 |
| Kotlin, plugin Compose y KSP | 2.1.21, 2.1.21 y 2.1.21-2.0.2 |
| Compose BOM | 2025.06.01, con Material 3 |
| Room y AndroidX SQLite | 2.7.2 y 2.5.1 |
| SQLCipher para Android | 4.21.0 |
| AndroidX Biometric, DataStore y Navigation Compose | 1.1.0, 1.1.7 y 2.9.0 |
| WorkManager | 2.10.1 |
| Tink Android, Bouncy Castle y Commons Compress | 1.21.0, 1.81 y 1.28.0 |

La [matriz de AGP](https://developer.android.com/build/releases/agp-8-10-0-release-notes) documenta Gradle 8.11.1 y compileSdk 36. La integración con Room sigue la [guía de SQLCipher para Android](https://github.com/sqlcipher/sqlcipher-android#sqlcipher-for-android-room-integration).

### Firma de distribución

Para una distribución, conserva un almacén de claves autorizado y su copia segura fuera del código. Configura `PRIVE_SIGNING_FILE`, `PRIVE_SIGNING_STORE_PASSWORD`, `PRIVE_SIGNING_ALIAS` y `PRIVE_SIGNING_KEY_PASSWORD` en tu entorno de compilación y ejecuta `./gradlew :app:assembleRelease`. Sin esas variables Gradle puede generar un release sin firma. La distribución de prueba lleva firma debug. La [documentación de Android](https://developer.android.com/google/play/app-updates) describe las reglas de actualización.

## Privacidad y alcance

Privé almacena los datos en el dispositivo y exporta una copia cifrada sólo al elegir el destino. El proveedor de archivos elegido puede administrar el .prive como cualquier otro archivo. Los datos de otras personas, especialmente fotos y seguimiento menstrual, requieren su consentimiento. La estimación del ciclo es orientativa. Los resultados de pruebas y capturas usan perfiles y registros sintéticos.

La importación reemplaza el diario después de verificar la copia y confirmar. Las fotos se normalizan a JPEG de hasta 720 px en el lado mayor y se vuelven a codificar al importarlas. Para fotos se usa el selector de Android, con el selector de documentos del sistema cuando corresponde. La cámara directa, y la fusión de respaldos quedan fuera de 1.0. La opción mensual de recordatorio se ejecuta cada treinta días de forma aproximada.

- [Arquitectura y modelo de datos](docs/ARCHITECTURE.md)
- [Formato de respaldo](docs/BACKUP_FORMAT.md)
- [Seguridad y privacidad](docs/SECURITY.md)
- [Estimación menstrual](docs/MENSTRUAL_ESTIMATION.md)
- [Reporte de pruebas](docs/TEST_REPORT.md)
- [Historial de cambios](CHANGELOG.md)

Privé se distribuye bajo la [licencia AGPL v3 del repositorio](LICENSE). AndroidX, Kotlin, Tink y Gradle se distribuyen con licencia Apache 2.0. SQLCipher y Bouncy Castle conservan sus licencias de terceros. Consulta los avisos en los proyectos de origen.
