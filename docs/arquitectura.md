# Arquitectura

## Decisión

Clean Mind utiliza **MVVM con flujo unidireccional de datos (UDF), dos capas y un único módulo Gradle**. La decisión se tomó en noviembre de 2026 para notas, carpetas y recordatorios locales, y se mantiene con Estudio, Espacios, la sincronización y el asistente.

La capa de presentación recibe datos mediante repositorios y expone estado a Compose. La capa de datos encapsula Room, DataStore y los archivos privados. Los modelos compartidos no dependen de Android.

| Alternativa | Evaluación para esta app |
| --- | --- |
| Clean Architecture con casos de uso obligatorios | Los envoltorios de lectura y borrado anteriores no contenían reglas que justificaran una clase por llamada. Una capa de dominio puede incorporarse si aparecen flujos complejos. |
| MVI con infraestructura de reducers y efectos | La disciplina de estado y acciones es útil, pero la app no necesita un framework adicional para aplicarla. |
| MVVM + UDF con dos capas | Elegida por su separación de responsabilidades, capacidad de prueba y menor coste de mantenimiento en este proyecto. |

Esta elección no obliga a mantener siempre dos capas: cambiará si cambian las necesidades de la app.

## Flujo de dependencias y datos

```mermaid
flowchart TD
    Activity[MainActivity] --> App[NotesApp y enlaces de navegación]
    App --> Screens[Pantallas Compose]
    Screens -->|Acciones mediante callbacks| VM[ViewModels]
    VM -->|UiState mediante StateFlow| Screens
    VM --> Contracts[Contratos de repositorio]
    Contracts --> NoteRepo[NoteRepositoryImpl]
    Contracts --> PrefRepo[DataStoreUserPreferencesRepository]
    NoteRepo --> DAO[NoteDao]
    DAO --> DB[Room y SQLite]
    PrefRepo --> DS[Preferences DataStore]
    Hilt[Hilt] -->|Proporciona dependencias| VM
    Hilt --> NoteRepo
    Hilt --> PrefRepo
```

Los contratos permiten sustituir almacenamiento por dobles de prueba. Hilt construye los objetos; no sustituye el contrato ni introduce acceso directo a la base de datos desde la UI.

## Estructura del código

El paquete base es `com.example.cleannotes` dentro de `app/src/main/java/`.

```text
com/example/cleannotes/
├── MainActivity.kt, NotesApplication.kt
├── model/              # Nota, documento y bloques (model/blocks), sin Android
├── data/
│   ├── repository/     # Contrato y repositorio de notas, copias previas a la migración
│   ├── source/         # DAO, entidades, base de datos y migraciones
│   ├── preferences/    # Tema y bloqueo en DataStore
│   ├── attachments/    # Imágenes y archivos privados
│   ├── export/, links/, pdf/, reminders/, samples/
├── study/              # Cuadernos, temas y vínculos (Room)
├── workspace/          # Proyectos, hojas y archivos: modelos, almacén, fórmulas, miniaturas e intercambio
├── unload/             # Mind Unload: captura rápida, Room v7 + migrador JSON, sync y UI
├── sync/               # Vinculación por QR, sincronización, outbox Room, SyncWorker (WorkManager) y SyncTokenStore (Keystore)
├── share/              # Contenido recibido de otras aplicaciones
├── update/             # Actualizaciones desde GitHub
├── ai/                 # Asistente de IA: cliente central OkHttp (/api/sync/ai/*) y fallback BYOK Gemini
├── text/               # Lectura de documentos Markdown anteriores
├── di/                 # Módulos de Hilt
└── presentation/
    ├── navigation/     # Destinos y conexión de pantallas con ViewModels
    ├── notebook/       # Pestañas, selección y estado de las notas
    ├── spaces/         # Espacios, Archivos, Proyectos, Cuentas y búsqueda
    ├── study/, share/, update/
    ├── ui/
    │   ├── home/, folders/, edit_note/, ai/, settings/
    │   ├── components/, design/   # Cabecera, barra inferior, tarjetas, iconos y superficies
    │   └── theme/, motion/
    └── util/           # Fechas
```

## Responsabilidades

| Componente | Responsabilidad |
| --- | --- |
| `MainActivity` | Instalar la splash nativa, activar edge-to-edge e instalar `NotesApp`. |
| `NotesApplication` | Punto de entrada de Hilt. |
| `NotesApp` | Aplicar el tema, gestionar el back stack, obtener ViewModels y conectar estado y callbacks. |
| `NotesViewModel` | Observar notas/carpetas, conservar consulta/pestaña/carpeta y gestionar mutaciones y errores. |
| `EditNoteViewModel` | Cargar una nota, mantener el borrador, coordinar autoguardado y solicitar la salida mediante estado. |
| `SettingsViewModel` | Observar la apariencia y el bloqueo biométrico y gestionar fallos de lectura o escritura. |
| `StudyViewModel` | Cuadernos, temas, progreso y vínculos de Estudio. |
| `WorkspaceViewModel` | Proyectos, hojas y archivos, y los avisos de sus operaciones. |
| Pantallas Compose | Representar estado, controlar interacciones visuales locales y emitir callbacks. |
| `NoteRepository` | Contrato para observar, consultar, guardar y eliminar notas. |
| `NoteRepositoryImpl` | Validar el título y traducir entre modelos y entidades usando el DAO. |
| `UserPreferencesRepository` | Contrato de observación y cambio del tema y del bloqueo. |
| `NoteDao` | Consultas y escrituras SQLite mediante Room. |
| `WorkspaceStore` | Tableros, hojas e índice de documentos en memoria y en `workspace.json`, escrito de forma atómica. Un archivo dañado se aparta, no se sobrescribe. |
| `UnloadStore` | Sesiones, pensamientos, análisis y propuestas de Mind Unload en Room v7 (`unload_*`) + cola `sync_outbox`; migra automáticamente `unload.json` legado mediante `UnloadJsonMigrator`. |
| `UnloadSync` | Cliente HTTP Bearer (`HttpURLConnection`) para `/api/sync/unload`, `/captures`, `/sessions/{id}/organize` y `/proposals/{id}/apply`, coordinando estados `sync_outbox` y backoff exponencial. |
| `UnloadViewModel` | Captura offline/online, edición/archivo/borrado y organización/aplicación de propuestas de Mind Unload. |
| `SyncEngine` | Vincular el teléfono (token cifrado en `SyncTokenStore`), intercambiar notas, recordatorios, adjuntos, Estudio, Espacios y Mind Unload con la web y encolar `SyncWorker` (`WorkManager`) en segundo plano. |
| `WorkspaceSync` | Intercambiar proyectos y hojas con `POST /api/sync/workspace` por revisión y fusionar la respuesta sin perder ediciones hechas mientras tanto. |
| `DocumentLibrary` | Descargar archivos a la caché y enviar favoritos, cambios y anotaciones. |
| `DocumentThumbnails` | Crear y conservar en caché las miniaturas de imágenes y PDF, con descargas de hasta 8 MB. |
| `SheetEvaluator` | Calcular fórmulas con los mismos resultados que el motor de la web, comprobado con un modelo exportado de ella. |
| Módulos Hilt | Mantener las instancias compartidas y enlazar contratos con implementaciones. |

Las pantallas no reciben repositorios ni controladores de navegación. Las llamadas a `hiltViewModel()` y la recopilación de estado se concentran en los enlaces de `NotesApp`.

## Estado y ciclo de vida

Los ViewModels exponen valores inmutables a través de `StateFlow`:

| Estado | Datos principales |
| --- | --- |
| `NotesUiState` | Colección completa, carpetas, consulta, pestaña, carpeta seleccionada, carga, errores y operaciones. |
| `EditNoteUiState` | Título, contenido, tipo, guardado, carga, cierre, cambios y solicitud de salida. |
| `SettingsUiState` | Tema, bloqueo biométrico, carga y errores. |

Los flujos derivados del repositorio usan `stateIn` con `SharingStarted.WhileSubscribed(5_000)`. La observación se mantiene durante un breve periodo al desaparecer sus suscriptores y después se detiene. Los enlaces recopilan con `collectAsStateWithLifecycle`.

El editor mantiene un `MutableStateFlow` privado porque su estado es principalmente un borrador editable, no una transformación continua de un flujo de la base de datos.

`SavedStateHandle` conserva consulta, pestaña e información del borrador. `rememberSaveableStateHolder` separa el estado visual de las pestañas. Los menús y diálogos usan estado local de Compose. Ninguno de estos mecanismos sustituye la persistencia de una nota en Room.

## Navegación

[Destination.kt](../app/src/main/java/com/example/cleannotes/presentation/navigation/Destination.kt) define destinos serializables; los principales son:

| Destino | Argumentos |
| --- | --- |
| `Notebook` | Ninguno. |
| `Settings`, `AISettings` | Ninguno. |
| `Editor` | `noteId`, `isReminder`, `quickCapture`, `folderId` y `studyTopicId`. |
| `Project`, `Sheet`, `Document` | Identificador del elemento; `Project` admite también la tarea que se abre. |

Las pestañas y las secciones de Espacios son vistas del mismo cuaderno, no back stacks independientes. Comparten el ViewModel del destino `Notebook` y conservan por separado su estado visual. Volver desde una sección lleva a Espacios, desde Buscar a la pestaña en la que se abrió y desde otra pestaña a Inicio.

Navigation 3 utiliza `rememberNavBackStack`, un decorador para estado guardable y otro para el ámbito de ViewModel por entrada. El editor recibe sus argumentos mediante la factoría asistida de Hilt. La nota completa no se pasa por navegación.

El tema se observa desde un ViewModel de ajustes obtenido en la raíz de la composición de la app. La selección afecta también a las pantallas que no son Ajustes.

## Edición y autoguardado

```mermaid
sequenceDiagram
    actor Persona
    participant UI as Editor Compose
    participant VM as EditNoteViewModel
    participant Repo as NoteRepository
    participant DB as Room
    Persona->>UI: Cambia el título o los bloques
    UI->>VM: EditNoteEvent
    VM->>VM: Actualiza UiState y SavedStateHandle
    VM-->>UI: Borrador y estado pendientes
    VM->>VM: Espera 600 ms sin ediciones, con máximo de 5 s
    VM->>VM: Adquiere Mutex de escritura
    VM->>Repo: saveNote con snapshot del borrador
    Repo->>DB: Inserta o actualiza
    DB-->>Repo: Identificador
    Repo-->>VM: Identificador estable
    VM->>VM: Conserva ID y compara con el borrador actual
    VM-->>UI: Guardado o cambios más recientes pendientes
```

Una nueva pulsación puede cancelar la espera, pero no cancela la escritura ya iniciada. El `Mutex` evita escrituras simultáneas y el ID devuelto permite actualizar la misma fila en los siguientes guardados.

Al guardar y cerrar, el ViewModel bloquea nuevas ediciones, espera la escritura necesaria y publica `exitRequested`. La UI observa esa propiedad y realiza la navegación. El ViewModel no conserva callbacks de la pantalla.

Los errores de almacenamiento se representan en el estado. Las cancelaciones de corrutinas se propagan. No hay un canal de eventos de navegación separado que deba consumirse una sola vez.

## Escalabilidad

Mantén la estructura actual mientras las reglas sigan siendo pequeñas. Valora extraer casos de uso cuando una operación combine reglas reutilizadas por varios ViewModels, por ejemplo sincronización con resolución de conflictos o exportación con transformación de datos.

Valora módulos adicionales cuando haya responsabilidades de equipo, tiempos de compilación o funcionalidades independientes que los justifiquen. Para colecciones muy grandes, mide primero el coste de derivar búsqueda y filtros en memoria; después considera consultas específicas, índices o paginación.

## Referencias de la decisión

La revisión arquitectónica del 23 de noviembre de 2026 utilizó estas fuentes oficiales:

- [Recomendaciones de arquitectura Android](https://developer.android.com/topic/architecture/recommendations).
- [Navigation 3](https://developer.android.com/guide/navigation/navigation-3).
- [Conservación del estado de navegación](https://developer.android.com/guide/navigation/navigation-3/save-state).
- [DataStore](https://developer.android.com/topic/libraries/architecture/datastore).
- [Migraciones Room](https://developer.android.com/training/data-storage/room/migrating-db-versions).

## Editor por bloques

El cuerpo de una nota es una lista ordenada de bloques (`NoteDocument.blocks`). Las operaciones son funciones puras en `model/blocks`; `BlockEditorController` mantiene una sesión de edición y `BlockEditText`, un EditText nativo por bloque, aporta IME, selección, portapapeles y accesibilidad. El `ViewModel` sigue siendo el responsable de guardar y conserva el historial de deshacer en memoria. El documento no se serializa en cada pulsación. Detalle, alternativas evaluadas y límites en [Editor por bloques](editor.md).

El editor emite `EnteredDocument`; el formulario de recordatorios mantiene `EnteredContent`. `EditNoteUiState.revision` solo cambia cuando el cuerpo se sustituye desde almacenamiento, y entonces empieza una sesión de edición nueva.

## Avisos y exportaciones

`NoteDocument.reminder` contiene la configuración opcional. `NoteRepositoryImpl` confirma la escritura Room, actualiza `ReminderScheduler` y, si hay carpeta elegida, intenta actualizar la copia TXT. Los fallos de la copia externa no invalidan el original Room: se conservan como aviso en Ajustes. `ReminderScheduler` usa AlarmManager, PendingIntent inmutable por ID y canales por combinación de sonido/vibración/prioridad. Conserva un índice en preferencias para reprogramar tras boot, cambio de hora y actualización. `ReminderReceiver` publica la notificación, pospone y programa la siguiente ocurrencia. La notificación abre `Destination.Editor` mediante el ID.

`NoteExport` encapsula TXT UTF-8, PDF A4 con saltos de página e imágenes, archivos compartidos en caché y escritura mediante DocumentsContract. El permiso persistente SAF limita el acceso a la carpeta elegida; no se solicitan permisos generales de almacenamiento. `ExportMenu` realiza IO en background. Room sigue siendo la fuente de verdad; las copias TXT no restauran formatos ni adjuntos.

`SyncEngine.phase` publica el estado tipado de la sincronización (`SyncPhase`) junto al texto de `status`; `NotesApp` los pasa a `NotebookScreen` como `SyncIndicator`, y `AppMenuButton` los muestra en el menú **⋮** mientras hay vinculación. Un punto sobre el icono avisa de un problema de sincronización o de una versión nueva.

Inicio se presenta con `HomeDashboard` (`ui/home`): la fecha, las tareas con aviso para hoy ordenadas por hora y las cuatro notas editadas más recientemente. `homeDay()` calcula esos datos a partir de las notas observadas. En Inicio la cabecera queda fija; en las demás pestañas `CustomTopBar` se oculta al descender y reaparece al llegar al inicio.

## Recordatorios como tareas

`NotesApp` muestra `ReminderEditorScreen` cuando el documento es un recordatorio independiente. Comparte el ViewModel y el repositorio con las notas para conservar compatibilidad de datos; la presentación y el guardado son distintos. `EditNoteViewModel` mantiene el borrador pero no inicia autoguardado para `isReminder`: solo `saveAndClose` persiste la tarea. Las notas normales conservan el debounce de 600 ms. Los recordatorios vinculados a notas mantienen su hoja de configuración y no cambian el tipo de la nota.

Las carpetas usan la misma capa de datos, con `FolderEntity` y una clave externa de nota. Su operación expone carga, error y revisión de persistencia; las hojas solo confirman al completarse la escritura. `AppMotion` centraliza las transiciones y el contenedor guardable de pestañas conserva el scroll durante el cambio de vista. Consulta [Carpetas](carpetas.md) y [Movimiento](movimiento.md).

`AppSurfaces.kt` centraliza las superficies tonales Material 3 y las hojas inferiores. El fondo se dibuja uniformemente desde el tema; no se captura ni se desenfoca. En Notas, los filtros de carpeta y las tarjetas comparten una cuadrícula escalonada, y lista y cuadrícula usan contenedores separados durante el fundido. La colección científica se inicializa desde una implementación exclusiva de debug; el código release no añade ejemplos.


## Compatibilidad con documentos anteriores

`BlockMigration` convierte en memoria el texto plano, el texto con formato y las notas Markdown. Abrirlas no escribe; el primer guardado conserva una copia del contenido anterior. `MarkdownText` y `MarkdownRendering` siguen leyendo documentos antiguos para búsqueda y exportación. Los bloques no cambiaron el esquema de Room.

`NotebookBottomBar` presenta Inicio, Notas, Recordar y Espacios en una píldora flotante; las secciones de Espacios mantienen marcado Espacios. `NewNoteFab` (el **+**, que abre `NoteCreationSheet`) se coloca a su derecha en la misma fila en todas las pestañas. `CustomTopBar` tiene solo la búsqueda y `AppMenuButton`, con el asistente, la vista, la sincronización, la actualización y Ajustes. `NotebookScreen` suma el margen inferior del Scaffold al final de cada lista para dejar espacio bajo el último elemento. El estado de pestaña pertenece a `NotesViewModel`. Buscar solicita foco con un contador de petición.

Al seleccionar varias notas o archivos, `SelectionBar` se dibuja encima de la cabecera, con su misma altura y la franja de estado incluida, así que el contenido no se desplaza. La fila inferior se desactiva sin ocultarse, y tarjetas y filas reservan siempre el espacio de la casilla.

`NoteLibrary` lee de una sola vez las notas y su pertenencia a Estudio. `NotesUiState` recibe solo `generalNotes`: los apuntes vinculados a un tema no aparecen en Inicio, Notas ni Buscar.

## Extensiones de To Dos · 28 de noviembre de 2026

Se conserva MVVM + UDF. `UserPreferencesRepository` expone el modo claro/oscuro/sistema y el bloqueo biométrico; `SettingsViewModel` los observa y `NotesApp` los aplica. `Theme.kt` contiene dos esquemas estáticos de Material 3, con la misma paleta que la web. Se retiraron los modelos, flujos, callbacks, pantallas y generación dinámica de paletas. Una migración de limpieza retira las dos claves antiguas sin alterar el modo de apariencia ni otras preferencias.

`VoiceDictation` delega en `RecognizerIntent` mediante Activity Result y entrega texto al editor; no persiste ni graba audio en la app. `NoteFiles` realiza IO de adjuntos privados. `LinkPreviews` encapsula obtención y caché de metadatos HTML mediante jsoup; Compose solicita y presenta resultados en una corrutina cancelable, con una tarjeta de dominio como fallback. El guardado sigue pasando por `EnteredContent` al ViewModel.

La barra inferior del editor consume la unión de insets de teclado y navegación. El contenido consume una sola vez el padding de Scaffold. Un campo solo se redibuja cuando su bloque difiere, evitando reiniciar composición IME o selección.

La selección visual se conserva con `rememberSaveable`; `NoteDeletion` expone ocupado/error/revisión desde el ViewModel. El DAO borra en una transacción y el repositorio cancela los avisos por ID. La revisión solo avanza tras éxito, cerrando la confirmación y vaciando la selección. `visibleNotes` comparte el filtro entre tarjetas y Seleccionar visibles.

El efecto de pulsación de `DesignNoteCard` se dibuja dentro de Surface, que recorta su contenido al contorno redondeado. El escalado breve permanece fuera de esa interacción.


## Simplificación de editor y archivo

El editor no conserva un modo de concentración ni expone acciones de archivo.

`NoteDocument.archived` permanece únicamente por compatibilidad de serialización e historial. Las colecciones no lo utilizan para ocultar notas y no se reescriben documentos al retirar la función. `visibleNotes` sigue siendo la proyección compartida entre tarjetas y selección múltiple.

## Limpieza y trabajo reutilizado

`visibleNotes` es la única proyección de filtros por pestaña y carpeta; `NotebookScreen` la memoriza por sus entradas. Buscar usa un índice propio (`searchIndex`) con todos los tipos de contenido, sin distinguir tildes. Esa misma colección alimenta las tarjetas y Seleccionar visibles. Los conteos por carpeta, los IDs seleccionados y la ordenación de recordatorios se calculan al cambiar sus entradas. `NotesUiState` evita almacenar tres listas derivadas que repetían este trabajo.

Cada instancia inmutable de `Note` decodifica su `document` y obtiene su `searchableText` de forma perezosa. Una copia editada crea sus propias cachés; no se guardan en Room ni forman parte de igualdad o serialización. La búsqueda conserva compatibilidad con documentos Markdown y nombres de adjuntos. Los formateadores de fecha se reutilizan por hilo y se renuevan al cambiar idioma o zona horaria.

El borrado individual y múltiple comparten `deleteNotes`, con transacción del DAO y retirada de metadatos de alarmas en un solo commit por lote, en IO. Los iconos vectoriales generados solo contienen los símbolos utilizados. Los campos antiguos de archivo, Markdown, alineación y color se mantienen para leer instalaciones anteriores.

## Módulo de IA

`ai/` es una tercera zona dentro del mismo módulo Gradle: dominio independiente del proveedor, el adaptador de Gemini, herramientas con permisos y servicios. Lee mediante `NoteRepository` y solo `ActionExecutor` escribe, tras la confirmación. La UI depende de servicios y modelos de dominio, nunca del protocolo del proveedor. Detalle y diagrama de paquetes en [Asistente de IA](ia.md).

## Contenido compartido y actualizaciones

`ShareActivity` recibe `SEND`, `SEND_MULTIPLE` y `PROCESS_TEXT`, y reenvía el contenido a `MainActivity` con el permiso de lectura de los archivos; así se abre en la ventana de la app y detrás de su bloqueo. Solo admite URI `content://`. `ShareViewModel` lo guarda hasta que el usuario elige destino en `ShareSheet`; si algo falla, borra las copias que haya hecho.

`AppUpdater` lee la última release de GitHub, descarga su `.apk` solo de ese repositorio y comprueba el tamaño, el SHA-256 que publica GitHub, el identificador y que `versionCode` sea mayor. Después abre el instalador de Android, que exige la misma firma. Para que una release llegue a los móviles debe ser la última, con etiqueta `vX.Y.Z`, `versionCode` mayor y el APK firmado adjunto.

## Miniaturas de archivos

`DocumentThumbnails` busca primero en memoria y después en `cacheDir/thumbnails`. Si no existe, usa el archivo ya descargado o, hasta 8 MB, lo descarga con cualquier conexión. Prepara dos a la vez, a 480 px como máximo, y tras un fallo de conexión espera 30 segundos. Los PDF se dibujan en `PdfRenderService`, un proceso aislado; `OrientedImages` aplica la orientación EXIF. Los archivos sin imagen posible conservan su icono.

## Contratos OpenAPI 3.1, sincronización actual y Mind Unload (Fase 1)

Los contratos HTTP con Clean Mind Web se mantienen como especificación OpenAPI 3.1 en el repositorio `cleanmindweb` (`contracts/openapi.yaml`). Ocho *golden fixtures* validadas contra esa especificación y contra el servidor real se replican byte a byte en `app/src/test/resources/contracts/` (`sync-pair.json`, `sync-exchange.json`, `sync-study.json`, `sync-workspace.json`, `sync-documents.json`, `sync-unload.json`, `sync-ai.json` y `note-document-v2.json`) y se comprueban automáticamente desde `ContractParityTest` (8/8).

### Endurecimiento retrocompatible aplicado (Fase 1, commit `700342d`)

- **Identificador de dispositivo (`deviceId`):** `POST /api/sync/pair` persiste el campo opcional `deviceId` en `noBackupFilesDir/cleanmind-sync.json`, expuesto mediante `SyncEngine.configuredDeviceId(...)` y eliminado al desvincular. Sigue siendo totalmente compatible con archivos `cleanmind-sync.json` legados y respuestas sin `deviceId`.
- **Disparo reactivo de Mind Unload:** `SyncEngine.install` se suscribe a `unload().edits.debounce(2_000)` (vía `observeUnloadEdits`), siguiendo el mismo patrón seguro que `workspace().edits`: no actúa sin vinculación, no rompe el modo offline y respeta `protectEditor`.
- **Alineación de DTOs y errores:**
  - `UnloadCaptureRequest` añade `createdAt: String? = null` y `UnloadViewModel.captureThought` reenvía la marca temporal real de captura en `POST /api/sync/unload/captures`.
  - `UnloadApplyProposalRequest` soporta `"modify"` además de `"accept"` y `"reject"`, con overrides opcionales (`kind`, `title`, `body`, `folderName`, `due`, `projectId`) omitidos en JSON cuando son `null`.
  - `UnloadTargetRef.id` utiliza `FlexibleIdSerializer` para aceptar tanto enteros JSON (notas) como cadenas UUID (proyectos/tarjetas).
  - `UnloadSync.organize` parsea el bloque opcional `ai` (`UnloadAiInfo`) en respuestas `503` con `code = "ai_unavailable"`.
  - `UnloadSync` unifica el manejo explícito de HTTP `401` (dispositivo desvinculado) en sus cuatro endpoints.
  - `WorkspaceRequest` define `etag: String? = null` por defecto y `SyncEngine` lee `folderName` de forma defensiva frente a valores nulos.

### Evolución de almacenamiento, sincronización y seguridad (Fase 4)

- **Room v7 (`MIGRATION_6_7`):** `NoteDatabase` pasa a versión 7 (`exportSchema = true`, esquema en `app/schemas/.../7.json`) incorporando `unload_meta`, `unload_session`, `unload_thought`, `unload_analysis`, `unload_proposal` y `sync_outbox`, sin `fallbackToDestructiveMigration`.
- **`UnloadStore` en Room y `UnloadJsonMigrator`:** las operaciones de Mind Unload son atómicas en Room y registran entradas `PENDING` en `sync_outbox`. En instalaciones previas con `noBackupFilesDir/unload.json`, `UnloadJsonMigrator` crea un backup verificado por SHA-256 (`unload.json.pre-room.bak`), importa y comprueba recuentos dentro de una única transacción Room y renombra el origen a `unload.json.migrated` conservando el backup; además ofrece `exportSnapshotForRollback(...)`.
- **`SyncOutbox` y backoff exponencial:** `UnloadSync` transiciona las operaciones (`PENDING → IN_FLIGHT → ACKNOWLEDGED`, `CONFLICT`, o `RETRYABLE_ERROR` con backoff exponencial acotado a 15 minutos) y solicita `SyncEngine.enqueuePendingSync(context)`.
- **`WorkManager` (`SyncWorker`):** sustituye al antiguo `JobScheduler` (`SyncJob`, cancelando su `jobId = 8606` heredado al arrancar). `SyncEngine.install` registra `"cleanmind_periodic_sync"` (cada 15 min, `NetworkType.CONNECTED`, backoff exponencial) y `enqueuePendingSync` encola `"cleanmind_outbox_sync"` bajo demanda.
- **Token Bearer cifrado (`SyncTokenStore`):** en producción, `KeystoreSyncTokenStore` cifra el token con AES-256-GCM en Android Keystore (`cleanmind_sync_v1`) dentro de `noBackupFilesDir/sync_bearer_token`; `cleanmind-sync.json` nunca almacena `"token"` en claro y migra perezosamente instalaciones legadas solo tras verificar la lectura cifrada.

### Orquestador central de IA y fallback BYOK opcional (Fase 5)

- **Preferencia de enrutamiento (`AIRoutingMode`):** persistida en Preferences DataStore (`ai_routing_mode`) con tres modos: `AUTO` (por defecto), `CENTRAL_ONLY` y `LOCAL_BYOK`.
- **Cliente central (`ai/providers/central/`):** `CentralAIClient` (implementando `CentralAIGateway`, enlazado en `AiStorageModule`) usa OkHttp + `kotlinx.serialization` con el Bearer token cifrado de `SyncTokenStore` (cero claves de proveedor en Android) para `GET /api/sync/ai/status` y `POST /api/sync/ai/complete` (streaming NDJSON con `heartbeat`, `delta`, `done` preservando `providerState` opaco y `usage`, y `error`).
- **Enrutamiento seguro en `AIService`:**
  - `AUTO`: cuando el teléfono está vinculado, usa el backend central sin exigir clave local; si falla antes de emitir texto por `NOT_CONFIGURED`, `DISABLED`, `NETWORK` o `TIMEOUT`, realiza fallback al `GeminiProvider` local **solo** si existe clave BYOK guardada. No hay fallback silencioso tras emitir texto ni ante errores `401`/`403`/`429` o de contrato.
  - `CENTRAL_ONLY`: exige vinculación con Clean Mind Web y nunca recurre a BYOK.
  - `LOCAL_BYOK` (o sin vinculación): conserva el flujo BYOK directo a Gemini.
  - Todas las escrituras siguen pasando por `ActionExecutor` tras confirmación explícita del usuario.

### Estado real actual frente a fases futuras

- **Transporte HTTP:** la sincronización de notas, Estudio, Espacios, Archivos y Mind Unload usa `java.net.HttpURLConnection`. `OkHttp` se utiliza en `CentralAIClient` (`/api/sync/ai/*`), `GeminiProvider` (BYOK directo a Gemini) y `AppUpdater` (releases de GitHub); `LinkPreviews` usa `Jsoup`.
- **Ejecución en segundo plano:** `WorkManager` (`SyncWorker`, periódico 15 min + one-time `"cleanmind_outbox_sync"`) junto a un bucle en primer plano cada 20 s y los flujos debounced de `workspace().edits` y `unload().edits`.
- **Persistencia:** Room v7 (`notes_db`) almacena notas, carpetas, Estudio, Mind Unload (`unload_*`) y `sync_outbox`. Espacios (`filesDir/workspace.json`) y los metadatos/correspondencias de sincronización (`noBackupFilesDir/cleanmind-sync.json`, sin token) permanecen en archivos JSON atómicos; el token Bearer vive cifrado en `noBackupFilesDir/sync_bearer_token`.
- **IA centralizada + BYOK opcional:** el asistente general, editor, Estudio y Mind Unload pueden operar mediante el backend central de Clean Mind Web sin claves de proveedor en el dispositivo, manteniendo el flujo BYOK directo a Gemini como modo opcional o fallback controlado.
- **Compatibilidad con el almacenamiento del servidor:** Clean Mind Web opera sobre SQLite (`data/cleanmind.db`) manteniendo intacto `protocol: 1`.
- **Trabajo reservado a fases futuras (no implementado todavía):** migrar `workspace.json` a Room o añadir sincronización P2P/smartwatch no están implementados todavía.

[Índice de documentación](README.md).
