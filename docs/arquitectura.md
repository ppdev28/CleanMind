# Arquitectura

## Decisión

Clean Mind utiliza **MVVM con flujo unidireccional de datos (UDF), dos capas y un único módulo Gradle**. La decisión se tomó para el alcance actual: notas locales, carpetas, recordatorios, búsqueda y preferencias de apariencia.

La capa de presentación recibe datos mediante repositorios y expone estado a Compose. La capa de datos encapsula Room y DataStore. Los modelos compartidos no dependen de Android.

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
├── MainActivity.kt
├── NotesApplication.kt
├── model/
│   ├── Note.kt
│   └── ThemeMode.kt
├── data/
│   ├── repository/     # Contrato y repositorio de notas
│   ├── source/         # DAO, entidad, base de datos y migración
│   └── preferences/    # Contrato y repositorio de preferencias
├── workspace/          # Proyectos, hojas e índice de documentos: modelos, almacén, motor de fórmulas e intercambio
├── di/                 # StorageModule y RepositoryModule
└── presentation/
    ├── navigation/     # Destinos y conexión de pantallas con ViewModels
    ├── spaces/         # Espacios, Archivos, Proyectos, Cuentas y búsqueda
    ├── notebook/       # Estado y lógica del cuaderno y sus pestañas
    ├── ui/
    │   ├── home/
    │   ├── search/
    │   ├── edit_note/
    │   ├── settings/
    │   ├── components/
    │   └── theme/
    └── util/           # Formato y agrupación de fechas
```

## Responsabilidades

| Componente | Responsabilidad |
| --- | --- |
| `MainActivity` | Instalar la splash nativa, activar edge-to-edge e instalar `NotesApp`. |
| `NotesApplication` | Punto de entrada de Hilt. |
| `NotesApp` | Aplicar el tema, gestionar el back stack, obtener ViewModels y conectar estado y callbacks. |
| `NotesViewModel` | Observar notas/carpetas, conservar consulta/pestaña/carpeta y gestionar mutaciones y errores. |
| `EditNoteViewModel` | Cargar una nota, mantener el borrador, coordinar autoguardado y solicitar la salida mediante estado. |
| `SettingsViewModel` | Observar la apariencia y gestionar fallos de lectura o escritura. |
| Pantallas Compose | Representar estado, controlar interacciones visuales locales y emitir callbacks. |
| `NoteRepository` | Contrato para observar, consultar, guardar y eliminar notas. |
| `NoteRepositoryImpl` | Validar el título y traducir entre modelos y entidades usando el DAO. |
| `UserPreferencesRepository` | Contrato de observación y cambio del tema. |
| `NoteDao` | Consultas y escrituras SQLite mediante Room. |
| `WorkspaceStore` | Tableros, hojas e índice de documentos en memoria y en `workspace.json`, escrito de forma atómica. Un archivo dañado se aparta, no se sobrescribe. |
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
| `SettingsUiState` | Tema, carga y presencia de error. |

Los flujos derivados del repositorio usan `stateIn` con `SharingStarted.WhileSubscribed(5_000)`. La observación se mantiene durante un breve periodo al desaparecer sus suscriptores y después se detiene. Los enlaces recopilan con `collectAsStateWithLifecycle`.

El editor mantiene un `MutableStateFlow` privado porque su estado es principalmente un borrador editable, no una transformación continua de un flujo de la base de datos.

`SavedStateHandle` conserva consulta, pestaña e información del borrador. `rememberSaveableStateHolder` separa el estado visual de las pestañas. Los menús y diálogos usan estado local de Compose. Ninguno de estos mecanismos sustituye la persistencia de una nota en Room.

## Navegación

[Destination.kt](../app/src/main/java/com/example/cleannotes/presentation/navigation/Destination.kt) define destinos serializables; los principales son:

| Destino | Argumentos |
| --- | --- |
| `Notebook` | Ninguno. |
| `Settings` | Ninguno. |
| `Editor` | `noteId: Int?`, `isReminder: Boolean`, `quickCapture` y `folderId`. |
| `Project`, `Sheet`, `Document` | Identificador del elemento. |

Las pestañas y las secciones de Espacios son vistas del mismo cuaderno, no back stacks independientes. Comparten el ViewModel del destino `Notebook` y conservan por separado su estado visual. Volver desde una sección lleva a Espacios y desde una pestaña secundaria, a Inicio.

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

[Índice de documentación](README.md).

## Editor por bloques

El cuerpo de una nota es una lista ordenada de bloques (`NoteDocument.blocks`). Las operaciones son funciones puras en `model/blocks`; `BlockEditorController` mantiene una sesión de edición y `BlockEditText`, un EditText nativo por bloque, aporta IME, selección, portapapeles y accesibilidad. El `ViewModel` sigue siendo el responsable de guardar y conserva el historial de deshacer en memoria. El documento no se serializa en cada pulsación. Detalle, alternativas evaluadas y límites en [Editor por bloques](editor.md).

El editor emite `EnteredDocument`; el formulario de recordatorios mantiene `EnteredContent`. `EditNoteUiState.revision` solo cambia cuando el cuerpo se sustituye desde almacenamiento, y entonces empieza una sesión de edición nueva.

## Avisos y exportaciones

`NoteDocument.reminder` contiene la configuración opcional. `NoteRepositoryImpl` confirma la escritura Room, actualiza `ReminderScheduler` y, si hay carpeta elegida, intenta actualizar la copia TXT. Los fallos de la copia externa no invalidan el original Room: se conservan como aviso en Ajustes. `ReminderScheduler` usa AlarmManager, PendingIntent inmutable por ID y canales por combinación de sonido/vibración/prioridad. Conserva un índice en preferencias para reprogramar tras boot, cambio de hora y actualización. `ReminderReceiver` publica la notificación, pospone y programa la siguiente ocurrencia. La notificación abre `Destination.Editor` mediante el ID.

`NoteExport` encapsula TXT UTF-8, PDF A4 con saltos de página e imágenes, archivos compartidos en caché y escritura mediante DocumentsContract. El permiso persistente SAF limita el acceso a la carpeta elegida; no se solicitan permisos generales de almacenamiento. `ExportMenu` realiza IO en background. Room sigue siendo la fuente de verdad; las copias TXT no restauran formatos ni adjuntos.

`SyncEngine.phase` publica el estado tipado de la sincronización (`SyncPhase`) junto al texto de `status`; `NotesApp` los pasa a `NotebookScreen` como `SyncIndicator` y `SyncStatusButton` lo muestra en `CustomTopBar`, junto a Ajustes, solo mientras hay vinculación. La paleta obsidiana (`Color.kt`) define el tema oscuro y su inversión en papel define el claro; `res/values*/colors.xml`, los diálogos del sistema y el logo usan los mismos valores.

Inicio se presenta con `HomeDashboard` (`ui/home`): una fila de resumen (tareas de hoy completadas y notas, nuevas y vinculadas a hoy), las tareas con aviso para hoy ordenadas por hora y una cuadrícula de 2×2 con las cuatro notas editadas más recientemente. `homeDay()` calcula esos datos a partir de las notas observadas; una nota está «vinculada a hoy» si comparte carpeta con una tarea de hoy. El repositorio conserva la creación dentro del documento independientemente del timestamp de edición. En Inicio la cabecera queda fija; en las demás pestañas `CustomTopBar` se oculta al descender y solo reaparece al llegar al inicio; `NotebookBottomBar` concentra la navegación y abre `NoteCreationSheet` para crear notas o recordatorios. Ajustes expone de nuevo apariencia y almacenamiento directamente.

## Recordatorios como tareas

`NotesApp` muestra `ReminderEditorScreen` cuando el documento es un recordatorio independiente. Comparte el ViewModel y el repositorio con las notas para conservar compatibilidad de datos; la presentación y el guardado son distintos. `EditNoteViewModel` mantiene el borrador pero no inicia autoguardado para `isReminder`: solo `saveAndClose` persiste la tarea. Las notas normales conservan el debounce de 600 ms. Los recordatorios vinculados a notas mantienen su hoja de configuración y no cambian el tipo de la nota.

Las carpetas usan la misma capa de datos, con `FolderEntity` y una clave externa de nota. Su operación expone carga, error y revisión de persistencia; las hojas solo confirman al completarse la escritura. `AppMotion` centraliza las transiciones y el contenedor guardable de pestañas conserva el scroll durante el cambio de vista. Consulta [Carpetas](carpetas.md) y [Movimiento](movimiento.md).

`AppSurfaces.kt` centraliza las superficies tonales Material 3 y las hojas inferiores. El fondo se dibuja uniformemente desde el tema; ya no se captura ni se desenfoca mediante Haze. Las carpetas y las notas comparten una cuadrícula perezosa con spans distintos, y lista/cuadrícula usan contenedores separados durante el fundido. La colección científica se inicializa desde una implementación exclusiva de debug; el código release no añade ejemplos.


## Compatibilidad con documentos anteriores

`BlockMigration` convierte en memoria el texto plano, el texto con formato y las notas Markdown. Abrirlas no escribe; el primer guardado conserva una copia del contenido anterior. `MarkdownText` y `MarkdownRendering` siguen leyendo documentos antiguos para búsqueda y exportación. El esquema Room continúa en versión 4.

`NotebookBottomBar` presenta Inicio, Notas, Recordar, Buscar y Estudio como iconos seleccionables en una píldora flotante. `NewNoteFab` (el **+**, que abre `NoteCreationSheet`) se coloca a su derecha en la misma fila en todas las pestañas, de modo que la fila nunca cambia de forma; durante una selección ambos se desactivan en lugar de ocultarse. `CustomTopBar` tiene solo la búsqueda y `AppMenuButton`, el menú con el asistente, la vista, la sincronización, la actualización y Ajustes. `NotebookScreen` suma el margen inferior del Scaffold al final de cada lista para dejar espacio bajo el último elemento. El estado de pestaña sigue perteneciendo a NotesViewModel. Buscar solicita foco con un contador de petición. La creación de recordatorios está en la cabecera de su colección. Se retira NotebookFab.

## Extensiones de To Dos · 28 de noviembre de 2026

Se conserva MVVM + UDF. `UserPreferencesRepository` expone únicamente el modo claro/oscuro/sistema, `SettingsViewModel` lo observa y `NotesApp` lo aplica. `Theme.kt` contiene dos esquemas estáticos de Material 3 con acento azul acero. Se retiraron los modelos, flujos, callbacks, pantallas y generación dinámica de paletas. Una migración de limpieza retira las dos claves antiguas sin alterar el modo de apariencia ni otras preferencias.

`VoiceDictation` delega en `RecognizerIntent` mediante Activity Result y entrega texto al editor; no persiste ni graba audio en la app. `NoteFiles` realiza IO de adjuntos privados. `LinkPreviews` encapsula obtención y caché de metadatos HTML mediante jsoup; Compose solicita y presenta resultados en una corrutina cancelable, con una tarjeta de dominio como fallback. El guardado sigue pasando por `EnteredContent` al ViewModel.

La barra inferior del editor consume la unión de insets de teclado y navegación. El contenido consume una sola vez el padding de Scaffold. Un campo solo se redibuja cuando su bloque difiere, evitando reiniciar composición IME o selección.

La selección visual se conserva con `rememberSaveable`; `NoteDeletion` expone ocupado/error/revisión desde el ViewModel. El DAO borra en una transacción y el repositorio cancela los avisos por ID. La revisión solo avanza tras éxito, cerrando la confirmación y vaciando la selección. `visibleNotes` comparte el filtro entre tarjetas y Seleccionar visibles.

El efecto de pulsación de `DesignNoteCard` se dibuja dentro de Surface, que recorta su contenido al contorno redondeado. El escalado breve permanece fuera de esa interacción.


## Simplificación de editor y archivo

El editor no conserva un modo de concentración ni expone acciones de archivo.

`NoteDocument.archived` permanece únicamente por compatibilidad de serialización e historial. Las colecciones no lo utilizan para ocultar notas y no se reescriben documentos al retirar la función. `visibleNotes` sigue siendo la proyección compartida entre tarjetas y selección múltiple.

## Limpieza y trabajo reutilizado

`visibleNotes` es la única proyección de filtros y búsqueda; `NotebookScreen` la memoriza por colección, pestaña, carpeta, consulta y filtro. Esa misma colección alimenta las tarjetas y Seleccionar visibles. Los conteos por carpeta, los IDs seleccionados y la ordenación de recordatorios se calculan al cambiar sus entradas. `NotesUiState` evita almacenar tres listas derivadas que repetían este trabajo.

Cada instancia inmutable de `Note` decodifica su `document` y obtiene su `searchableText` de forma perezosa. Una copia editada crea sus propias cachés; no se guardan en Room ni forman parte de igualdad o serialización. La búsqueda conserva compatibilidad con documentos Markdown y nombres de adjuntos. Los formateadores de fecha se reutilizan por hilo y se renuevan al cambiar idioma o zona horaria.

El borrado individual y múltiple comparten `deleteNotes`, con transacción del DAO y retirada de metadatos de alarmas en un solo commit por lote, en IO. Los iconos vectoriales generados solo contienen los símbolos utilizados. Los campos antiguos de archivo, Markdown, alineación y color se mantienen para leer instalaciones anteriores.

## Módulo de IA

`ai/` es una tercera zona dentro del mismo módulo Gradle: dominio independiente del proveedor, el adaptador de Gemini, herramientas con permisos y servicios. Lee mediante `NoteRepository` y solo `ActionExecutor` escribe, tras la confirmación. La UI depende de servicios y modelos de dominio, nunca del protocolo del proveedor. Detalle y diagrama de paquetes en [Asistente de IA](ia.md).

## Contenido compartido y actualizaciones

`ShareActivity` recibe `SEND`, `SEND_MULTIPLE` y `PROCESS_TEXT`, y reenvía el contenido a `MainActivity` con el permiso de lectura de los archivos; así se abre en la ventana de la app y detrás de su bloqueo. Solo admite URI `content://`. `ShareViewModel` lo guarda hasta que el usuario elige destino en `ShareSheet`; si algo falla, borra las copias que haya hecho.

`AppUpdater` lee la última release de GitHub, descarga su `.apk` solo de ese repositorio y comprueba el tamaño, el SHA-256 que publica GitHub, el identificador y que `versionCode` sea mayor. Después abre el instalador de Android, que exige la misma firma. Para que una release llegue a los móviles debe ser la última, con etiqueta `vX.Y.Z`, `versionCode` mayor y el APK firmado adjunto.
