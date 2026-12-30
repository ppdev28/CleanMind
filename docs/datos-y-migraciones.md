# Datos y migraciones

## Fuentes de verdad

| Dato | Almacén |
| --- | --- |
| Notas, recordatorios, carpetas, Estudio, Mind Unload y cola `sync_outbox` | Room (`notes_db`, v7) |
| Proyectos, hojas e índice de archivos | `filesDir/workspace.json` |
| Tema, bloqueo biométrico y ajustes de IA | Preferences DataStore |
| Token Bearer de sincronización web | `noBackupFilesDir/sync_bearer_token` (cifrado AES-256-GCM vía Android Keystore `cleanmind_sync_v1`) |
| URLs, `deviceId` y correspondencias de sincronización (sin token) | `noBackupFilesDir/cleanmind-sync.json` |
| Imágenes y adjuntos de notas | `filesDir/note_images` y `filesDir/note_files` |
| Archivos abiertos, miniaturas, exportaciones y APK descargados | `cacheDir`; Android puede borrarlos |

Los estados de pantalla son representaciones o borradores de esos datos, no almacenes alternativos permanentes.

## Modelo de nota

[Note.kt](../app/src/main/java/com/example/cleannotes/model/Note.kt) es un modelo Kotlin sin dependencias de Android:

| Campo | Tipo | Significado |
| --- | --- | --- |
| `id` | `Int?` | `null` antes de insertar; identificador de la fila después de guardar. |
| `title` | `String` | Título necesario para guardar. Un valor compuesto solo por espacios no es válido. |
| `content` | `String` | Texto de la nota. Puede estar vacío. |
| `timestamp` | `Long` | Instante de la última escritura realizada por el editor, en milisegundos. |
| `isReminder` | `Boolean` | Tipo explícito de la nota; por defecto `false`. |
| `folderId` | `Int?` | Carpeta interna; `null` significa Sin carpeta. |

No hay columnas independientes de creación, vencimiento, etiqueta o estado completado. El formato y las referencias a imágenes se guardan dentro del contenido versionado. El formulario de recordatorios conserva el detalle opcional y la configuración de notificación dentro del documento.

## Persistencia Room

- Base de datos: `notes_db`.
- Tablas: `note`, `folder`, `study_notebook`, `study_topic`, `study_note_link`, `study_sync_revision`, `unload_meta`, `unload_session`, `unload_thought`, `unload_analysis`, `unload_proposal` y `sync_outbox`.
- Versión actual: **7**.
- Esquema exportado: [7.json](../app/schemas/com.example.cleannotes.data.source.NoteDatabase/7.json).
- Orden de las notas: `timestamp DESC, id DESC`.
- Columna de tipo: `isReminder INTEGER NOT NULL DEFAULT 0`.

`NoteEntity` contiene las anotaciones de Room y los mapeos. `NoteDao` realiza las operaciones SQL. `NoteRepositoryImpl` valida el título y expone modelos `Note` a presentación.

### Contrato del repositorio

| Operación | Resultado |
| --- | --- |
| `observeNotes()` | `Flow<List<Note>>` ordenado por el DAO. |
| `getNote(id)` | Nota o `null` cuando no existe. |
| `saveNote(note)` | ID de la fila insertada o actualizada. |
| `deleteNote(note)` | Elimina la entidad correspondiente. |
| `deleteNotes(ids)` | Elimina una selección en una transacción y cancela sus avisos programados. |

Las escrituras de nota usan `@Insert(onConflict = REPLACE)`. Para actualizar se conserva el ID. Los guardados del editor están serializados con un `Mutex`. El repositorio no oculta las excepciones de almacenamiento: los ViewModels las traducen a estado de error.

## Migración de la versión 2 a la 3

La versión anterior infería el tipo de recordatorio si `content` era exactamente `Remember`. La versión 3 separa ese significado del texto.

La implementación de [NoteDatabase.kt](../app/src/main/java/com/example/cleannotes/data/source/NoteDatabase.kt) ejecuta:

```sql
ALTER TABLE note ADD COLUMN isReminder INTEGER NOT NULL DEFAULT 0;
UPDATE note SET isReminder = 1, content = '' WHERE content = 'Remember';
```

| Antes | Después |
| --- | --- |
| Fila con contenido `Remember` | Mismo ID, título y timestamp; `isReminder = true`, cuerpo vacío. |
| Otra fila | Mismo ID, título, contenido y timestamp; `isReminder = false`. |

La conversión mantiene el significado que daba la app anterior al marcador. No puede distinguir un recordatorio antiguo de una nota antigua cuyo contenido se hubiera guardado literalmente como `Remember`, porque antes no existía otro indicador.

Tras la migración, escribir `Remember` en una nota normal no cambia su tipo.

### Compatibilidad

| Base de datos de partida | Tratamiento |
| --- | --- |
| Sin base de datos | Room crea el esquema 7. |
| Esquema 2 | Se aplican `MIGRATION_2_3` y las siguientes hasta 7. |
| Esquema 3 | Se aplica `MIGRATION_3_4` y las siguientes; las notas conservan sus campos y empiezan sin carpeta. |
| Esquema 4 | Se aplican `MIGRATION_4_5`, `MIGRATION_5_6` y `MIGRATION_6_7`; las notas no cambian. |
| Esquema 5 | Se aplican `MIGRATION_5_6` y `MIGRATION_6_7`. |
| Esquema 6 | Se aplica `MIGRATION_6_7` (añade tablas de Mind Unload y `sync_outbox`). |
| Esquema 7 | Se abre sin transformación de versión. |
| Otra versión sin ruta registrada | No hay una migración implementada que garantice su apertura. |

Las migraciones están registradas en `StorageModule`. No hay fallback de migración destructiva. En caso de una versión no soportada, hay que implementar y comprobar la transición antes de distribuir una actualización; no se debe borrar la base de datos como solución automática.

El repositorio conserva los esquemas exportados 3 a 7. La prueba de migración recrea la tabla anterior a partir de su estructura conocida; no se incluye un JSON histórico de la versión 2.

## Migración de la versión 3 a la 4

Añade carpetas con nombres únicos y una clave externa nullable en las notas. La migración reconstruye `note` conservando exactamente los campos anteriores y crea el índice de pertenencia. `ON DELETE SET NULL` conserva las notas al eliminar su carpeta. El guardado lee la pertenencia actual dentro de una transacción para evitar que un borrador obsoleto deshaga movimientos. Consulta [Carpetas](carpetas.md).

## Migraciones de la versión 4 a la 6

La versión 5 añade Estudio: cuadernos, temas y vínculos con notas, sin tocar `note`. Al eliminar un cuaderno o un tema se eliminan sus vínculos, nunca las notas. Un vínculo guarda el ID y la fecha de creación de la nota, porque SQLite puede reutilizar un ID; no tiene clave externa, de modo que una nota borrada sigue apareciendo como no disponible.

La versión 6 añade lo necesario para sincronizar Estudio: identificadores del servidor en temas y vínculos, y `study_sync_revision`, que recuerda la última revisión de cada cuaderno incluso después de borrarlo.

## Migración de la versión 6 a la 7 (Mind Unload, `sync_outbox` y token cifrado)

La versión 7 (`MIGRATION_6_7`) añade seis tablas nuevas sin modificar `note`, `folder` ni `study_*`:

- `unload_meta`, `unload_session`, `unload_thought` (índice único en `operationId`), `unload_analysis` y `unload_proposal` (`FOREIGN KEY(analysisId)` con `ON DELETE CASCADE`).
- `sync_outbox` (`PENDING`, `IN_FLIGHT`, `ACKNOWLEDGED`, `RETRYABLE_ERROR`, `CONFLICT`) con índices por `(status, nextRetryAt)` y `(subsystem, entityId)` para reintentos con backoff exponencial coordinados con `WorkManager` (`SyncWorker`).

### Migración no destructiva desde `unload.json`

Al abrir `UnloadStore`, `UnloadJsonMigrator` detecta instalaciones previas con `noBackupFilesDir/unload.json`:

1. Valida y parsea el JSON (si está dañado lo aparta como `unload-<timestamp>.damaged` sin tocar Room).
2. Copia `unload.json` a `unload.json.pre-room.bak` y comprueba la integridad SHA-256 byte a byte antes de escribir en Room.
3. En una sola transacción `withTransaction`, inserta metadatos, sesiones, pensamientos (preservando `originalText`), análisis, propuestas (`targetRef`) y filas `PENDING` en `sync_outbox` para los elementos dirty, verificando todos los recuentos exactos antes de confirmar.
4. Tras confirmar la transacción, renombra `unload.json` a `unload.json.migrated` conservando `unload.json.pre-room.bak` para rollback; `UnloadStore.exportSnapshotForRollback(...)` permite exportar el estado de Room de vuelta a JSON atómico.

### Migración del token de sincronización a Android Keystore

`KeystoreSyncTokenStore` cifra el Bearer `token` con AES-256-GCM (alias `cleanmind_sync_v1`) en `noBackupFilesDir/sync_bearer_token`. `SyncEngine` nunca vuelve a escribir `"token"` en claro en `cleanmind-sync.json`. Si una instalación anterior tenía `"token"` en claro en `cleanmind-sync.json`, se copia al almacén cifrado, se verifica la lectura exacta y solo entonces se retira la clave `"token"` del JSON conservando `urls`, `deviceId`, `bindings`, `uploaded` y `lastSync`.

`workspace.json` permanece sin cambios en esta fase (previsto para una fase posterior).

## Proyectos, hojas y archivos

`WorkspaceStore` mantiene en memoria y en `workspace.json` los tableros, las hojas y el índice de archivos. La escritura es atómica, y un archivo dañado se aparta en lugar de sobrescribirse. El contenido de los archivos no se guarda ahí: se descarga a la caché al abrirlos o, hasta 8 MB, para crear su miniatura. La vista y el orden de Archivos se guardan en las preferencias `files_view`.

## Preferencias

[ThemeMode.kt](../app/src/main/java/com/example/cleannotes/model/ThemeMode.kt) define `SYSTEM`, `LIGHT` y `DARK`.

| Elemento | Valor |
| --- | --- |
| Nombre de DataStore | `user_preferences` |
| Clave del tema | `theme`, con el nombre del enum como cadena. |
| Claves del bloqueo | `biometric_lock_enabled` y `biometric_lock_delay_minutes` (5 o 10). |
| Tema cuando falta la clave o no se reconoce | `SYSTEM` |
| Origen migrado | SharedPreferences `appearance`. |

`DataStoreUserPreferencesRepository` ofrece un flujo de preferencias y operaciones suspendidas de escritura. La instancia de DataStore se define una sola vez mediante la extensión de contexto y se proporciona con Hilt.

`SharedPreferencesMigration` traslada la preferencia del archivo anterior. Un fallo de lectura o escritura se comunica al estado de ajustes. Un error de escritura no debe interpretarse como confirmación de una nueva selección persistida.

## Borradores y restauración

`SavedStateHandle` conserva datos pequeños del editor. El borrador solo se restaura si había cambios pendientes, para no pisar contenido más reciente, y el cuerpo se omite si supera 100.000 caracteres:

- `draftTitle` y `draftContent`.
- `draftReminder`.
- `hasChanges`.
- `savedNoteId`, cuando ya se conoce la fila.

El ViewModel del cuaderno conserva `query` y `tab`. Navigation 3 conserva las claves de sus destinos y Compose conserva determinado estado visual de pestañas.

La restauración de estado depende del ciclo de vida de Android. No equivale a un historial de versiones ni a un archivo de recuperación permanente. La confirmación de persistencia de una nota corresponde a un guardado correcto en Room.

## Almacenamiento y copias del sistema

El manifiesto declara `INTERNET` para las vistas previas de enlaces, la sincronización opcional con Clean Mind Web, el asistente y la búsqueda de versiones nuevas en GitHub, y `REQUEST_INSTALL_PACKAGES` para abrir el instalador de Android. Las notas siguen en Room y pueden guardarse y consultarse sin conexión. Tras vincular un servidor, Android guarda el token y las correspondencias entre notas locales y remotas en `noBackupFilesDir`. Compartir texto delega la entrega en la aplicación que elijas.

La configuración actual tiene `android:allowBackup="true"` y referencia archivos de reglas de backup y extracción. Esos archivos no implementan una política personalizada completa de inclusión/exclusión. Esta configuración permite la participación del sistema en copias o transferencias según su funcionamiento y ajustes; no es correcto prometer que los datos nunca puedan salir del dispositivo.

La app no añade cifrado de las notas a nivel de aplicación ni un mecanismo propio para exportar, importar o restaurar todo el cuaderno. No se ha validado el comportamiento de backup y restauración en dispositivos reales.

## Modificar el esquema

1. Define el cambio de modelo y entidad.
2. Incrementa la versión de Room.
3. Implementa y registra la migración desde las versiones que deban mantenerse.
4. Compila para exportar el nuevo JSON en `app/schemas/`.
5. Conserva los esquemas ya versionados.
6. Comprueba migración, lectura y escrituras posteriores con datos representativos.
7. Actualiza este documento y las pruebas.

## Contenido enriquecido

`NoteDocument` conserva texto, rangos de formato, nombres de imágenes, ajustes globales de espaciado, `subtitle` opcional y `reminder` opcional. `backgroundColor` se conserva para leer documentos anteriores pero no se aplica: toda nota sigue el tema. Se serializa como JSON precedido por un marcador de formato versión 1 dentro de `Note.content`; no cambia el esquema de Room. El texto antiguo sin marcador se lee literalmente. Las tarjetas, búsqueda y compartir utilizan la proyección de texto legible.

Los adjuntos viven en `filesDir/note_images`. El documento conserva nombres relativos, no rutas absolutas ni permisos temporales externos. Un FileProvider no exportado concede acceso temporal a la cámara y a los TXT/PDF de `cacheDir/exports` al compartir. Las imágenes se normalizan a JPEG; la transparencia y los metadatos originales no se conservan. Se limita la resolución durante la importación para reducir uso de memoria.

No hay aún recolección automática de archivos huérfanos al eliminar una nota o quitar una imagen. No deben borrarse inmediatamente mientras puedan estar referenciados por un borrador o el historial de deshacer.


La carpeta adicional se guarda como URI SAF en `note_export`, con permiso persistente. Las configuraciones activas se indexan en `scheduled_reminders` para recuperar alarmas sin abrir Room durante un broadcast. Ninguna de estas adiciones cambia el esquema de Room. El manifiesto declara POST_NOTIFICATIONS, SCHEDULE_EXACT_ALARM y RECEIVE_BOOT_COMPLETED; no solicita acceso global al almacenamiento.

`subtitle` se guarda en el documento con valor predeterminado vacío: no cambia Room ni extrae texto del cuerpo de las notas antiguas. La búsqueda y las exportaciones TXT/PDF lo incluyen. Deshacer/rehacer del cuerpo conserva los metadatos editados por separado.

La rama Figma añade campos opcionales `pinned`, `archived`, `reminderCompleted` y `checklist` al documento. Los documentos anteriores se leen con valores predeterminados sin cambiar Room. Las listas de casillas se buscan y exportan como texto; los ID de cada elemento se conservan al editar.

`createdAt` es opcional en documentos antiguos. Al guardar, el repositorio conserva primero el valor persistido, después usa el timestamp anterior como referencia para notas legadas, y finalmente el timestamp de inserción para notas nuevas. Las tarjetas muestran `createdAt ?: timestamp`; la columna `timestamp` continúa representando la última escritura.

## Compatibilidad del cambio de marca

El nombre visible y el proyecto Gradle pasan a Clean Mind. Se mantienen el paquete/applicationId `com.example.cleannotes`, el nombre de la base y los directorios privados para actualizar la instalación anterior. Los documentos nuevos usan el prefijo `CleanMind:document:1`; el lector sigue aceptando el prefijo histórico `CleanNotes:document:1` y el texto plano. Cambiar el nombre no requiere borrar datos ni migrar el esquema Room.


## Documentos Markdown · 26 de noviembre de 2026

El contenido incorpora `markdown: Boolean = false` y `textAlignment: Int = 0` como campos opcionales del documento JSON. El esquema de Room no cambia. Los lectores siguen aceptando documentos anteriores y texto sin marcador. La apertura proyecta el texto antiguo para editarlo, sin ejecutar una escritura. El primer cambio conserva casillas, imágenes, subtítulo, creación, fijado, archivo y recordatorio, y guarda la fuente Markdown. El interlineado y la alineación global son metadatos de presentación; TXT utiliza texto legible y no constituye una copia restaurable de estos ajustes.


La corrección posterior retira el editor Markdown. Los campos `markdown` y `textAlignment` se conservan para leer notas ya almacenadas; el editor por bloques las convierte según el apartado siguiente. Las casillas y los adjuntos mantienen sus identificadores.

## Temas y adjuntos · 28 de noviembre de 2026

Los temas seleccionables se retiraron. `RetiredThemePreferencesMigration` elimina `palette` y `custom_palettes` de las instalaciones anteriores, incluso si el JSON antiguo es inválido. Conserva `theme` y cualquier otra preferencia; no requiere cambiar el esquema Room ni reescribir notas. Los colores se definen en código y no se guardan como preferencias.

`NoteDocument.files` es una lista opcional de `NoteFile(name, displayName, mimeType, size)`, vacía en documentos anteriores. El esquema de Room no cambia. Los archivos se copian a `filesDir/note_files` con nombres UUID `.bin`; el nombre visible se conserva por separado. FileProvider concede acceso temporal al abrirlos. No se solicitan permisos globales de almacenamiento. El historial del cuerpo conserva archivos, imágenes y los demás metadatos editados por separado.

`cacheDir/link_previews` contiene metadatos de hasta cinco URLs por nota: caducan después de un día si se resolvieron y cinco minutos si fallaron. Cada solicitud limita respuesta, tiempo y redirecciones. Esta caché no es una fuente de verdad y el sistema puede eliminarla.

El borrado múltiple divide los IDs en bloques de 900 dentro de una sola transacción Room. Un fallo en cualquier bloque revierte todos; después de confirmar la transacción se cancelan las alarmas y notificaciones seleccionadas. Los archivos privados sin referencia aún no tienen recolección automática.


La revisión posterior de barras y editor retira el archivo de la interfaz. `archived` sigue leyéndose para conservar los documentos anteriores, pero deja de filtrar las colecciones. No requiere migración ni modificación de filas existentes.

Las propiedades derivadas `Note.document` y `Note.searchableText` son cachés por instancia inmutable para lectura y búsqueda. No son columnas de Room ni campos del documento, y no cambian el esquema. Copiar una nota editada inicia nuevas cachés.

## Datos del asistente de IA

No cambian el esquema de Room. Preferences DataStore guarda las claves `ai_*`: activación, modelo, permisos, límites, instrucciones personales y contadores de consumo. La clave de API (`ai_api_key_gemini`) y, solo si se activa, el historial (`ai_history`) son archivos cifrados en `noBackupFilesDir`, excluidos de copias y traspasos. En otro dispositivo hay que introducir la clave de nuevo.

## Documentos por bloques · 29 de noviembre de 2026

`NoteDocument` admite `blocks` y `tags` como campos opcionales. Al leer documentos antiguos se ignora su campo `icon`. Con `blocks` presente, el contenido se escribe con el prefijo `CleanMind:document:2` y los campos `text`, `marks`, `images`, `checklist`, `markdown` y `textAlignment` quedan vacíos; `files` sigue siendo la lista de adjuntos. `TextMark` añade `url` y `target` para enlaces y referencias. El esquema de Room no cambia.

La conversión es perezosa, determinista e idempotente. Antes del primer guardado en bloques se copia el contenido anterior a `filesDir/note_backups/note-<id>.txt`; la copia no se actualiza y se borra con la nota. Los documentos ilegibles no se sobrescriben. El procedimiento de recuperación y la advertencia sobre volver a versiones anteriores están en [Editor por bloques](editor.md#migración-y-recuperación).

[Índice de documentación](README.md).
