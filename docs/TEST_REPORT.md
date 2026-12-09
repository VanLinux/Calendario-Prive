# Pruebas de Privé 1.0.0

Ejecución del 9 de diciembre de 2026. Compilación con JDK 21, Gradle 8.11.1 y Android SDK 36. Se usaron conjuntos sintéticos.

| Verificación | Resultado |
|---|---|
| `:app:assembleDebug` | APK de depuración generado. |
| `:app:testDebugUnitTest` | 10 pruebas aprobadas, 0 errores y 0 fallos. |
| `:app:lintDebug` | 0 errores. Advertencias sobre targetSdk 35, versiones disponibles de Fragment, DataStore y ExifInterface, y un calificador de recursos redundante. |
| `:app:assembleDebugAndroidTest` | APK de instrumentación generado. |
| `apksigner verify` | Firma de depuración validada. |
| `zipalign -c -P 16 -v 4` | Alineación del APK verificada. |
| Manifiesto del APK | Inspección estática de versión 1.0.0, código 1, API mínima 26, target 35, cuatro ABI, permiso de biometría y ausencia de permiso de Internet. |

## Cobertura JVM

- Febrero bisiesto, inicio de semana y cruce de mes y año.
- Filtros combinados, recurrencia con intervalos de cero días, tendencias con intervalos vacíos y estados indefinidos en periodos vacíos.
- Caso solicitado con cinco encuentros. Total general 5, perfiles distintos 3, actividades X e Y con 60% cada una, media 4.0 con tres valoraciones y uso completo de 1 de 3 estados aplicables.
- Menstruación inclusiva, separación de otro sangrado, desviación muestral, ventana orientativa y suspensión ante historial insuficiente, irregularidad, patrón hormonal o falta de actualización.
- Validación de relaciones, fechas, valoración y coherencia de protección.
- Ida y vuelta .prive con foto, comparación de contenidos, sales nuevas, contraseña incorrecta, carga truncada, cambios al encabezado o payload y parámetros incompatibles.
- Rechazo de rutas peligrosas y nombres duplicados aun en ZIP autenticado.
- Respaldo representativo de 7 200 encuentros, 180 perfiles y 180 cargas binarias sintéticas distribuidas en casi cinco años. La prueba ejecutó exportación y validación por contenido. No mide latencia en teléfonos.

## APK

```text
Nombre   Prive-1.0.0-debug.apk
Versión  1.0.0 (1)
Firma    Android Debug
SHA-256  982583e664d5fcf435a0584a60181c4afd4db6f2da0c5250687cdccff0e20d09
```

Se prepararon pruebas instrumentadas de Room/SQLCipher, JPEG real, reapertura, eliminación grupal, restauración con claves nuevas, reversión tras fallo simulado y navegación Compose. Las pruebas de migración entre esquemas distintos quedan para después de introducir una segunda versión del esquema.

## Pruebas en Android 15

Se instaló el APK de prueba mediante ADB en un emulador x86_64. La primera instrumentación superó el plazo de arranque que impone Android al proceso de prueba. Una segunda ejecución detectó que SQLCipher devuelve una fila al habilitar el borrado seguro. Se corrigió el acceso al resultado de esa consulta y se repitió la prueba de almacenamiento.

- **Almacenamiento aprobado.** Se confirmó reapertura de una base cifrada, recuperación de JPEG real, respaldo, restauración en una base nueva con claves distintas, reversión de una restauración interrumpida y preservación de encuentros grupales.
- **Accesibilidad del formulario.** Al abrir el editor se retiran de la jerarquía de accesibilidad los controles del calendario que quedan cubiertos.
- **Interfaz Compose aprobada.** Se abrió el mes, se tocó un día vacío, se comprobó la fecha seleccionada y la validación del encuentro incompleto, y se navegaron Personas y Estadísticas.
- Se adjuntan 4 capturas obtenidas en el emulador con registros sintéticos en la carpeta `capturas`.

La autenticación en un teléfono físico, la rotación sistemática, TalkBack en un dispositivo físico y el flujo completo de proveedores externos SAF quedan pendientes de validación. La prueba de interfaz usa una sesión sintética y la prueba de almacenamiento usa archivos temporales con claves de prueba. Se observó un bloqueo del lanzador del emulador al intentar comprobar la credencial nativa.
