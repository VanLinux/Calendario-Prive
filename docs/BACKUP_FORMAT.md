# Formato de respaldo .prive, versión 1

## Encabezado

Los enteros del encabezado se escriben en orden big-endian. El encabezado completo de 36 bytes se autentica como AAD.

| Posición | Longitud | Valor v1 |
|---|---:|---|
| 0 | 8 | ASCII `PRIVEBK` seguido de NUL |
| 8 | 1 | Versión de contenedor 1 |
| 9 | 1 | Algoritmo KDF 1, Argon2id v1.3 |
| 10 | 1 | Algoritmo de cifrado 1, AES‑256‑GCM‑HKDF de Tink |
| 11 | 1 | Paralelismo 1 |
| 12 | 4 | Memoria KDF, 65 536 KiB |
| 16 | 4 | Iteraciones, 3 |
| 20 | 16 | Sal aleatoria para Argon2id |

La contraseña se trata como secuencia UTF-8 mediante el conversor de Argon2 de Bouncy Castle, sin normalizar caracteres. El KDF deriva 32 bytes para la entrada de HKDF-SHA-256. Tink genera su propio encabezado de sal y prefijo de nonce y usa segmentos cifrados de 262 144 bytes con etiquetas de 128 bits. El desplazamiento del primer segmento es de 36 bytes. El nonce de cada segmento combina el prefijo aleatorio, el número de segmento y el indicador final. El lector acepta sólo los parámetros exactos de v1 antes de pedir memoria al KDF. El contenido y el número de registros están cifrados. La longitud total del archivo sigue siendo observable.

Referencia de interoperabilidad [AES-GCM-HKDF Streaming AEAD de Tink](https://developers.google.com/tink/streaming-aead/aes_gcm_hkdf_streaming).

## ZIP interno

```text
manifest.json
data/persons.json
data/places.json
data/activities.json
data/encounters.json
data/encounter_persons.json
data/encounter_activities.json
data/protection_details.json
data/menstrual_settings.json
data/menstrual_periods.json
data/photo_assets.json
data/preferences.json
photos/<UUID>.jpg
```

Los JSON usan UTF-8. Cada tabla es un arreglo salvo `preferences.json`, que contiene un objeto. Los campos y enums corresponden a las clases serializables del paquete `data`. El manifiesto contiene `schema`, `app`, `createdUtc` ISO 8601, `counts` por entidad y `files` por ruta, con longitud descomprimida en bytes y SHA‑256 hexadecimal minúsculo. Cada foto corresponde a un perfil y conserva el SHA‑256 del JPEG normalizado, independiente de su cifrado local.

| Límite v1 | Valor |
|---|---:|
| Contenedor cifrado | 800 MiB |
| Total ZIP descomprimido | 768 MiB |
| Datos JSON en conjunto | 48 MiB |
| JSON por tabla | 16 MiB |
| Manifiesto | 1 MiB |
| Registros por tabla | 50 000 |
| Fotos | 3 000 |
| Foto | 512 KiB y 720 px de lado máximo |

El lector comprueba autenticación completa antes de analizar. Limita tamaño y cuenta del directorio central, y valida nombres, duplicados, enlaces, métodos ZIP, inventario, hashes, tamaños reales, referencias, campos, JPEG y rangos. Las rutas viven en el ZIP y jamás se usan para extraer archivos al sistema. Los límites se aplican a la lectura incluso si el ZIP declara un tamaño menor. Los respaldos v1 generados por Privé no usan ZIP64, comentarios ni archivos externos. La app presenta un error de compatibilidad cuando la versión del contenedor o del esquema requiere otra versión.

## Operación

La exportación mantiene una instantánea Room mientras escribe un archivo cifrado privado. Lo autentica y valida antes de copiar al destino, usa un documento nuevo y comprueba su SHA-256 si el proveedor permite releerlo. Si la escritura falla o se cancela, intenta eliminar el nuevo documento y limpia la copia temporal. Algunos proveedores pueden conservar una entrada parcial si no permiten borrarla.

La importación copia el contenedor cifrado a una ubicación privada temporal. Después de autenticar el archivo completo, usa el canal cifrado de acceso aleatorio para validar e importar una foto a la vez. Verificar termina antes de modificar Room. Restaurar pide confirmación, vuelve a cifrar las fotos con la clave local y aplica una única transacción. Los temporales se eliminan al finalizar o al reiniciar tras un cierre inesperado. La biometría, la credencial, el historial de respaldos y las políticas locales de bloqueo y capturas se configuran en el dispositivo destino.
