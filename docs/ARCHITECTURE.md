# Arquitectura de Privé

## Capas

| Paquete | Responsabilidad |
|---|---|
| `ui` | Compose y Material 3, Navigation Compose, sesión observable y operaciones de pantalla. |
| `domain` | Calendario gregoriano, filtros, indicadores, recurrencia y estimaciones por ciclo. |
| `data` | Entidades, DAO Room, validaciones de dominio y transacciones. |
| `security` | Keystore, política local, cifrado de fotos, normalización de JPEG y recordatorios. |
| `backup` | Validación del formato, exportación e importación con Storage Access Framework. |

`MainModel` controla la apertura y el bloqueo. Una sesión desbloqueada contiene el repositorio, los flujos de cambios y el borrador de encuentro en memoria. Conserva ese borrador al rotar la pantalla y al abrir selectores. Al bloquear cierra Room, cancela tareas y descarta el borrador. Si Android termina el proceso antes de guardar, el borrador se descarta. Los catálogos que se confirmaron ya están persistidos.

Room invalida la instantánea de metadatos al cambiar las tablas. Las vistas reutilizan esa instantánea y sus índices en memoria. El calendario consulta sus días por índice y las estadísticas se calculan fuera del hilo principal. Las fotos se consultan por identificador sólo para las vistas que las necesitan. Para historiales grandes, los listados de personas e historial usan componentes perezosos.

## Relaciones y fechas

- Personas, lugares, actividades, encuentros, periodos, detalles y fotos tienen identificadores UUID.
- Las relaciones de participantes y actividades tienen claves compuestas. El encuentro total se calcula por ID. El filtro de varios perfiles acepta cualquiera de los perfiles seleccionados y los totales por encuentro mantienen a sus participantes.
- Una foto tiene una relación única con su perfil. Los JPEG cifrados se almacenan como BLOB individuales en SQLCipher, con nonce propio. La base y las fotos se restauran en una sola transacción. Las consultas de inventario excluyen el BLOB.
- Archivado mantiene el ID y las relaciones. El borrado de un perfil retira sus fotos, vínculos y ciclos. Un encuentro que pierde su último vínculo queda anonimizado si se elige conservarlo. La opción de borrar encuentros exclusivos mantiene los grupales.
- El registro usa `LocalDate` serializada como ISO 8601. Hora local y zona del registro se guardan juntas cuando se conoce la hora. Las estadísticas de fechas usan días calendario y los intervalos horarios usan instantes de los encuentros con hora.
- La configuración portable se guarda en Room junto con los registros. DataStore guarda cifrados los controles locales de acceso, capturas, gracia y fecha del último respaldo. Con ello se restaura tema, calendario y recordatorio sin importar una autorización de acceso del teléfono anterior.

## Compatibilidad

El esquema Room 1 se incluye en `app/schemas`. No hay versiones anteriores que migrar. Para una futura versión, agrega una migración explícita, verifica con datos de v1 y conserva una ruta para leer su .prive. No se habilitó la recreación destructiva del esquema. Cualquier nueva distribución conserva la identidad y la firma autorizada, y eleva el código de versión.
