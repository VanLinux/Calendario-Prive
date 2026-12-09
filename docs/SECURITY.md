# Seguridad y privacidad

## Acceso y almacenamiento

| Situación | Mecanismo |
|---|---|
| Inicio, regreso tras bloqueo y operaciones de respaldo | Sistema de credencial. Android 11 o posterior admite biometría fuerte con alternativa de credencial mediante AndroidX Biometric. Hasta Android 10 se usa la confirmación de PIN, patrón o contraseña del sistema. |
| Claves del dispositivo | 64 bytes aleatorios en un sobre AES-GCM con clave Android Keystore que exige autenticación reciente. Se separan los 32 bytes para SQLCipher y los 32 bytes para las fotos. |
| Registros | Room sobre SQLCipher. Base, WAL y preferencias portables quedan en almacenamiento privado excluido del respaldo de Android. |
| Fotos | JPEG sin EXIF/GPS del original. Se cifran individualmente mediante AES-256-GCM con nonce de 96 bits generado por el proveedor y el identificador de foto como AAD. |
| Política local | DataStore cifrado con una clave Keystore distinta. Lee las opciones de acceso sin abrir el diario. |
| Pantalla y recientes | `FLAG_SECURE` predeterminado y al cubrir la ventana. Android 13 o posterior también excluye la miniatura de recientes. El usuario puede activar las capturas en primer plano desde Ajustes. |
| Salida y bloqueo | Bloqueo inmediato por defecto, gracia configurable y bloqueo al apagar la pantalla. Photo Picker, SAF y la credencial del sistema tienen una ventana acotada de tres minutos mientras el diario permanece cubierto. |
| Permisos | Sin acceso general a archivos, ubicación, contactos ni Internet. Los avisos de respaldo solicitan notificaciones sólo al activar la función. |
| Exportación | El proveedor elegido por el usuario recibe solamente el contenedor cifrado. No se transfiere la clave del teléfono original. |

La credencial de Android es necesaria para abrir una instalación, incluso para restaurar. Si el teléfono pierde la clave porque se quitó la credencial o el dispositivo la invalidó, Privé muestra un error y conserva los archivos. Un respaldo anterior permite recuperar la información en una instalación con credencial segura y la contraseña de esa copia.

## Límites operativos

El diseño protege ante el acceso a un respaldo sin su contraseña, el intercambio normal de archivos fuera del diario y el acceso casual a un dispositivo con Privé bloqueada. Un sistema operativo comprometido, un teclado que registra entradas, acceso privilegiado durante una sesión desbloqueada o una cámara externa pueden ver información durante su uso. La ejecución administrada puede conservar copias temporales en RAM y el borrado de datos no acredita eliminación física de la memoria flash. Un APK de depuración admite inspección desde herramientas de desarrollo con acceso autorizado al dispositivo. Para distribución regular utiliza un APK release con una clave de firma custodiada.

El respaldo es el mecanismo de portabilidad. Su contraseña es independiente de la credencial del teléfono y conviene verificar la copia antes de restablecer o cambiar de equipo. Al eliminar datos del diario, las copias que el usuario guardó fuera siguen bajo su control.

Referencias de implementación [Android Keystore](https://developer.android.com/privacy-and-security/keystore), [AndroidX Biometric](https://developer.android.com/identity/sign-in/biometric-auth), [Photo Picker](https://developer.android.com/training/data-storage/shared/photopicker), [Storage Access Framework](https://developer.android.com/training/data-storage/shared/documents-files), [cifrado en streaming de Tink](https://developers.google.com/tink/streaming-aead).
