# Pruebas y verificación

## Comprobación local

Desde la raíz:

```bash
./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
```

Este comando compila el APK, ejecuta análisis estático y lanza las pruebas JVM. No instala ni abre la app en un teléfono o emulador. En Windows utiliza `gradlew.bat`.

La primera ejecución puede descargar dependencias y los componentes de Android que utiliza Robolectric para sus pruebas en el ordenador.

## Ejecutar una parte

```bash
# Todas las pruebas locales de debug.
./gradlew :app:testDebugUnitTest

# Solo el editor.
./gradlew :app:testDebugUnitTest --tests 'com.example.cleannotes.blocks.*' --tests 'com.example.cleannotes.editor.*' --tests '*EditNoteViewModelTest'

# Solo almacenamiento y preferencias.
./gradlew :app:testDebugUnitTest --tests 'com.example.cleannotes.data.*'

# Solo análisis estático.
./gradlew :app:lintDebug
```

Los filtros mostrados corresponden a las clases presentes en el repositorio.

## Cobertura implementada

| Clase | Casos | Comportamiento comprobado |
| --- | --- | --- |
| `EditNoteViewModelTest` | 29 | Autoguardado sobre la misma fila, plazo máximo escribiendo sin pausa, guardado al pasar a segundo plano, salida inmediata, escritura lenta, fallos y reintento, descarte, eliminación durante una escritura, documentos ilegibles, borradores restaurados sin pisar contenido nuevo, recarga tras cambios externos, carpeta elegida, guardado explícito de recordatorios y nota de solo archivo. |
| `NotesViewModelTest` | 12 | Filtros y búsqueda, reintento de carga, error de eliminación, detención de observación sin suscriptores y restauración de consulta/pestaña/carpeta, creación de carpetas, fallo/reintento de movimientos y borrado múltiple con error, reintento y bloqueo de envíos duplicados; acceso a notas antiguas archivadas sin reescritura y renovación de búsqueda/metadatos en copias editadas. |
| `SettingsViewModelTest` | 5 | Conservación del tema persistido cuando falla una escritura y recuperación al reintentar. |
| `NoteStorageTest` | 6 | Migración 2→4 con SQLite y operaciones de repositorio con IDs estables y orden de consulta; rollback entre bloques de borrado y cancelación de avisos seleccionados. |
| `FolderStorageTest` | 3 | Migración 3→4 conservando todos los campos; creación/renombrado/borrado, movimientos y guardados obsoletos, duplicados con acentos, carpetas desaparecidas y separación de recordatorios. |
| `SampleNoteCollectionTest` | 3 | Seis estrofas breves, importación repetida y reintento parcial sin duplicar, conservación de notas/metadatos y reutilización de carpetas existentes. |
| `UserPreferencesRepositoryTest` | 2 | Migración del tema anterior a DataStore y conservación de una nueva selección al reabrir y limpieza de las antiguas claves de paletas conservando el modo y otras preferencias. |
| `DestinationTest` | 1 | Serialización y deserialización de destinos con argumentos tipados. |
| `DateUtilsTest` | 3 | Agrupación de fechas de años distintos, detección de hoy/ayer y reutilización de formatos por hilo con cambio de idioma/zona horaria. |
| `BlockOpsTest` | 29 | Dividir, unir, borrar, duplicar, mover, soltar, sangrar y convertir bloques sin perder texto; plegables, numeración, pegado y rangos de formato. |
| `BlockMigrationTest` | 14 | Migración de texto plano, con formato y Markdown: orden, contenido, formato, metadatos, determinismo, idempotencia, serialización y documentos ilegibles. |
| `BlockInterchangeTest` | 7 | Ida y vuelta por Markdown y HTML, HTML de otras apps sin contenido activo, texto que no debe interpretarse y direcciones permitidas. |
| `BlockEditorControllerTest` | 31 | Deshacer y rehacer, foco, atajos, menús `/` y `@`, referencias, formato, enlaces, código, selección, arrastre y dictado. |
| `BlockEditTextTest` | 18 | Campo nativo: composición IME, Intro y Retroceso de teclado táctil y físico, atajos, pegado, estilos, referencias y accesibilidad. |
| `BlockEditorUiTest` | 39 | Pantalla completa: migración sin escritura, herramientas contextuales, menús, arrastre, selección, propiedades, menú de la nota, bloques avanzados, IA con vista previa, texto grande, nota larga y colocación del menú. |
| `BlockStorageTest` | 6 | Copia única antes de convertir, fechas y carpeta conservadas, documentos ilegibles intactos, escritura del asistente sobre bloques y exportación. |
| `EditorAssistTest` | 14 | Envío solo del contenido elegido, permisos y límites, respuestas inválidas, cancelación y aplicación de propuestas sin perder bloques ni referencias. |
| `MarkdownCompatibilityTest` | 3 | Estilos, tablas, tareas y código de documentos Markdown, HTML literal y texto legible para buscar y compartir. |
| `VoiceDictationTest` | 2 | Intent de reconocimiento, resultados cancelados o vacíos, inserción en la selección y deshacer conservando adjuntos. |
| `AttachmentsAndLinksTest` | 4 | Serialización, historial, copia privada independiente y validación de rutas, extracción de URLs y metadatos HTML. |
| `AppColorsTest` | 1 | Contraste de texto y acciones de la paleta en claro y oscuro. |
| `ExampleUnitTest` | 1 | Prueba aritmética de ejemplo del proyecto; no valida funcionalidad de Clean Mind. |
| `ReminderExportTest` | 5 | Repetición y serialización, programación/recuperación/cancelación de alarmas, TXT UTF-8 y paginación visual de exportación. |
| `DesignUiTest` | 24 | Capturas locales, privacidad de previews, compartir con pulsación larga, búsqueda y cuadrícula, completado, ajustes, selección de fecha y hora, formulario de recordatorio con confirmación al descartar, carpetas, cabecera que se oculta y reaparece, borrado múltiple, navegación inferior y botón flotante. |
| `StudyStorageTest` | 4 | Cuadernos, temas, vínculos y migración de Estudio en Room (encadenada hasta v7). |
| `Migration6To7Test` | 1 | Migración real Room v6 → v7 conservando notas/carpetas/estudio y verificando las 6 nuevas tablas, índices, `UNIQUE(operationId)` y cascada FK. |
| `StudyUiTest` | 3 | Recorrido de Estudio y texto grande. |
| `SpacesUiTest` | 14 | Espacios, archivos en lista y cuadrícula, selección de archivos, tableros, hojas y búsqueda. |
| `SheetsTest` | 4 | Motor de fórmulas comparado con resultados de la web. |
| `WorkspaceTest` | 12 | Trabajo sin conexión, archivo dañado, conflictos, archivos y miniaturas. |
| `SyncEngineTest` | 9 | Intercambio de notas con el servidor, direcciones admitidas, persistencia/retrocompatibilidad de `deviceId` en `/api/sync/pair` (sin token en claro) y disparo debounced de `unload().edits`. |
| `StudySyncTest` | 4 | Intercambio de cuadernos, conflictos y migración v5 → v7. |
| `SyncOutboxTest` | 4 | Ciclo `PENDING → IN_FLIGHT → ACKNOWLEDGED`, `RETRYABLE_ERROR` con backoff exponencial, `CONFLICT` y sustitución limpia de ID en `captureQuick`. |
| `SyncWorkerTest` | 3 | `SyncWorker` (`Result.success()`/`Result.retry()`), programación periódica y encolado one-time de `WorkManager` con `NetworkType.CONNECTED`. |
| `SyncTokenStoreTest` | 4 | Ausencia de `"token"` en claro en `cleanmind-sync.json`, migración perezosa con verificación de lectura, protección ante fallo de verificación y borrado en `disconnectNow`. |
| `ContractParityTest` | 8 | Paridad exacta de parsers, serializers y flujos reales de Android frente a las 8 *golden fixtures* OpenAPI 3.1 en `app/src/test/resources/contracts/` (incluida `sync-ai.json`). |
| `CentralAIClientTest` | 4 | Cliente central OkHttp: `/api/sync/ai/status`, `testConnection`, streaming NDJSON (`heartbeat`/`delta`/`done` con `toolCalls`, `providerState` opaco y `usage`), `503 ai_unavailable`, `401`/`403`/`429`, evento `error`, desconexión y timeout. |
| `CentralAIRoutingTest` | 7 | Enrutamiento `AUTO`, `CENTRAL_ONLY`, `LOCAL_BYOK`, fallback BYOK antes de texto solo con clave local, sin fallback tras texto o en `401`/`403`/`429`, confirmación obligatoria antes de escribir y `AISettingsViewModel` con selector de modo. |
| `PairingQrTest` | 5 | Contenido y caducidad del QR de vinculación. |
| `UnloadStoreTest` | 5 | Sesiones de Mind Unload en Room v7, idempotencia por `operationId`, duplicados deterministas, preservación de `originalText` y exportación de rollback. |
| `UnloadJsonMigratorTest` | 5 | Migración completa de `unload.json` → Room v7 con backup SHA-256 y `sync_outbox`, idempotencia, cuarentena de JSON corrupto, rollback atómico y `exportSnapshotForRollback`. |
| `UnloadSyncTest` | 5 | Endpoints `/api/sync/unload`, `/captures`, `/sessions/{id}/organize` (`200` y `503 ai_unavailable`), `/proposals/{id}/apply` (`accept`/`reject`/`modify`) y errores `401`/`500`. |
| `UnloadViewModelTest` | 5 | Captura offline y remota con `createdAt`, edición/archivo/borrado marcando dirty, organización con IA y aplicación/rechazo/modificación de propuestas. |
| `ShareTest` | 7 | Contenido recibido de otras aplicaciones y su destino. |
| `AppUpdaterTest` | 8 | Búsqueda, descarga y comprobación de versiones nuevas. |

Total actual: **504 pruebas locales en 58 suites** (**501 superadas**, 0 fallos, 0 errores y **3 omitidas**, las de `GeminiLiveTest`, que necesitan una clave); una es el ejemplo aritmético original. La tabla no detalla las clases restantes del asistente, descritas en [Asistente de IA](ia.md). Esta cifra describe la suite actual; no es un porcentaje de cobertura de código.

Las pruebas de ViewModel usan `kotlinx-coroutines-test` para controlar la ejecución y el tiempo virtual. `FakeNoteRepository` permite simular lentitud, errores y cambios observables.

Las pruebas de integración de almacenamiento usan Robolectric con API 28 y una `Application` de prueba. No arrancan un dispositivo, no comprueban toda la interfaz y no sustituyen una prueba de migración en las versiones Android de destino.

## Informes

| Resultado | Ubicación |
| --- | --- |
| Informe HTML de pruebas | `app/build/reports/tests/testDebugUnitTest/index.html` |
| Resultados XML | `app/build/test-results/testDebugUnitTest/` |
| Informe HTML de lint | `app/build/reports/lint-results-debug.html` |
| APK de debug | `app/build/outputs/apk/debug/app-debug.apk` |

Las carpetas `build/` contienen salidas generadas. No forman parte de la documentación permanente ni deben usarse como fuente de código.

## Estado conocido

Las revisiones y comprobaciones físicas se documentan al final de esta página. Lint conserva avisos sobre versiones de dependencias y recursos.

La comprobación de formato de Android Studio usa el estilo compartido; la revisión del 28 de noviembre abarca 108 archivos.

## Validación en Xiaomi · 24 de noviembre de 2026

Se actualizó la instalación debug existente en un Redmi Note 8 Pro, Android API 36, 1080×2340 y escala de texto 1.0. Se guardó una copia local privada antes de la prueba y se compararon los registros originales después: permanecen idénticos. Las notas, recordatorios, archivos TXT y PDF creados exclusivamente para esta prueba se eliminaron al terminar.

Resultados observados:

- Arranque con el nombre Clean Mind y actualización sin borrar datos.
- Hoja del botón central con Nueva nota y Nuevo recordatorio.
- Creación y autoguardado de una nota con título, subtítulo y cuerpo; Home muestra título/subtítulo bajo el separador con fecha, sin exponer el cuerpo.
- Formulario de tarea, fecha y hora con selectores nativos, guardado explícito y lista compacta de recordatorios.
- Notificación del sistema recibida con la app en segundo plano; se permitió el acceso de alarmas exactas en Ajustes de Android y se conserva habilitado.
- Completado de la tarea y retirada de la lista de pendientes.
- Pulsación larga desde Home, hoja de compartir y apertura/cierre del selector de Android para texto y PDF, sin enviar contenido a aplicaciones externas.
- PDF generado por Android, válido, de una página, con título, subtítulo y cuerpo comprobados mediante extracción de texto.
- Apariencia oscura y cambio a claro desde Ajustes; restauración de la preferencia previa de seguir el sistema.
- Ningún fallo del paquete en el registro de crashes conservado por Android durante la revisión.

Esta prueba comprueba una notificación real; no certifica la entrega bajo todas las políticas de batería de MIUI ni tras una detención forzada.

## Ampliación: carpetas, splash y movimiento

En el mismo Xiaomi se comprobó la actualización real del esquema 3 al 4. La comparación de los campos anteriores confirmó que los registros originales permanecen idénticos, con pertenencia inicial nula.

Se creó una carpeta y una nota dentro de ella, se renombró, se movió la nota a Sin carpeta y de vuelta y se eliminó la carpeta conservando el contenido. Se comprobó entrar/salir de concentración y se eliminaron al terminar la nota, la carpeta y su TXT de prueba. El arranque en frío se grabó localmente para revisar la pluma monocroma, sin publicar contenido del dispositivo. Se repitieron navegación, vuelta desde Ajustes y cierre del formulario de recordatorio vacío con la escala de animación normal y desactivada. La configuración original se restauró y el teléfono quedó en Inicio. El registro de crashes no contiene fallos del paquete durante la revisión.

## Validación pendiente

- Entrega a aplicaciones receptoras reales desde el selector de compartir.
- Cambios de la 1.10.0 en Notas (carpeta en cada tarjeta y selección) en un teléfono: solo se han comprobado con pruebas de interfaz.
- Otras escalas de texto, tamaños de ventana, multiventana y fabricantes adicionales; la rotación, recreación y escala 1.35 se revisaron en el realme.
- Sesión completa de accesibilidad con lector de pantalla; se verificó el campo nativo del editor en el árbol de accesibilidad y se añadió su regresión.
- Permisos denegados, reinicio, restricciones de batería y repeticiones durante periodos largos en hardware real.
- Migración desde una instalación real de la base de datos versión 2, backup y restauración del sistema.

`app/src/androidTest/` contiene nueve pruebas instrumentadas: identificador del paquete, pegado de una imagen desde el portapapeles, visor de PDF, almacén cifrado con Keystore, recorrido del asistente y sincronización con un servidor de prueba en la red local. No constituyen una suite completa de navegación. **Ejecútalas solo en un emulador**: las tareas `connected…` de Gradle desinstalan la app al terminar y borran sus notas.

## Añadir pruebas útiles

Añade casos cuando cambie una regla de comportamiento o exista un riesgo de regresión: concurrencia de guardado, transformación de datos, compatibilidad o tratamiento de errores. Para pantallas que solo cambien texto o estilo, evita pruebas que se limiten a duplicar la implementación.

Cuando modifiques la entidad Room, comprueba además que una base migrada permite editar, insertar y borrar; validar solo que se añade una columna no cubre el uso posterior.

[Índice de documentación](README.md).

La composición del PDF se comprueba con Canvas nativo sobre bitmaps, revisando páginas de una nota larga. Robolectric no implementa aquí la creación nativa de `PdfDocument`; la escritura del contenedor final se comprobó además en el Xiaomi. El selector SAF se comprobó posteriormente en el realme, tanto para archivos individuales como para una carpeta de copias TXT.

El rediseño, sus capturas y las referencias que no se pudieron contrastar se documentan en [UI de Figma](figma-ui.md).

Las pruebas de almacenamiento comprueban que la fecha de creación no cambia al editar y que las notas antiguas utilizan la fecha persistida. Las pruebas de UI verifican la agrupación por creación aunque una nota se haya editado hoy, las dos acciones del botón central y los ajustes visibles sin desplegables.

## Revisión de cristal y cuadrícula

Compilación debug y release, lint debug y las 66 pruebas locales han finalizado correctamente. Se verificó además el contenido de ambos APK: `science-notes.json` se incluye únicamente en debug. Las pruebas de UI renderizan el acabado translúcido sin GPU; no certifican el desenfoque acelerado de Haze.

Se obtuvo una copia privada del realme (Android API 33) antes de efectuar cambios. Al perder la conexión ADB se omitieron la instalación y las pruebas de teléfono, como indicó el usuario. Esta situación se resolvió después al recuperar la conexión USB; la validación real se describe a continuación.

[Material de cristal](glass-ui.md) · [Colección de ciencia](ciencia-breve.md).

## Validación en realme · 24 de noviembre de 2026

Dispositivo RMX3370, Android API 33, 1080×2400, conectado por USB. Se conservó una copia privada previa y se actualizó la instalación existente sin borrar datos. Se utilizaron notas, carpetas, imágenes y exportaciones identificadas como QA para las operaciones de edición y eliminación.

Comprobaciones realizadas:

- Importación de las seis notas científicas con sus textos completos en Ciencia y conservación exacta de los cuatro registros originales tras la actualización.
- Cristal acelerado en hardware con apariencia clara y oscura; restauración de la preferencia Oscuro. Cuadrícula de carpetas, ausencia de búsqueda en Notas y búsqueda global por una palabra del cuerpo.
- Creación dentro de una carpeta, título/subtítulo/cuerpo, autoguardado, continuación y salida de listas numeradas con Intro, negrita, deshacer/rehacer, concentración y reapertura. Guardado de interlineado, separación de párrafos y espacio extra entre líneas.
- Se corrigió la exclusión del cuerpo nativo del árbol de accesibilidad: Android 13 expone ahora los tres campos editables. Esto no sustituye una sesión completa con TalkBack.
- Selección de una imagen sintética mediante el selector del sistema, captura real con la cámara y cancelación sin cambios; adjuntos guardados. Dos pruebas instrumentadas superadas, incluida la entrega de una URI de imagen desde el menú Pegar del portapapeles nativo al callback de inserción. La prueba instrumentada verifica esa URI; la importación y persistencia de imágenes se comprobaron mediante galería y cámara.
- Apertura y cancelación del selector de compartir de Android para texto y PDF, sin envío a otras aplicaciones. Guardado de ambos formatos mediante SAF. TXT comparado con el texto esperado.
- PDF nativo de dos páginas: extracción de título, subtítulo y cuerpo, dos imágenes y revisión visual de ambas páginas renderizadas con Poppler.
- Selección de una carpeta mediante SAF, copia de las 11 entradas existentes y actualización del mismo TXT mediante autoguardado; restauración de la configuración inicial sin carpeta adicional.
- Creación y renombrado de carpeta, movimientos de ida y vuelta, eliminación de carpeta conservando la nota en Sin carpeta y conservación de su ID y fecha de creación. Fijar/desfijar, archivar/desarchivar, filtros y cuatro cambios entre lista y cuadrícula sin fallos.
- Recordatorio con fecha/hora nativas, repetición por minutos y mensaje propio. Notificación recibida con la app en segundo plano; acción de posponer diez minutos observada en Android, completado que avanza la siguiente repetición y eliminación que retira su programación. Se habilitaron las notificaciones de Clean Mind; el permiso de alarmas exactas ya estaba activado y se conservó así. El registro de ciclo de vida confirma que MainActivity estaba detenida cuando se observó la notificación y no se reanudó hasta después. La entrega sigue sujeta a las políticas de batería y alarmas de realme.
- Rotación horizontal y regreso a vertical; cuadrícula de carpetas, editor y navegación con escala de fuente 1.35. Se corrigieron los botones del editor para colocar icono y texto en vertical con fuente grande, evitando palabras partidas. La regresión reproduce el fallo previo a 320 dp y comprueba los tres nombres completos después.
- Navegación desde Ajustes y cierre de recordatorio vacío con las tres escalas de animación a cero, activadas desde Accesibilidad del sistema. Se restauraron las escalas originales a 1, la fuente a 0.9 y la rotación bloqueada vertical.

- Arranque desde proceso detenido, tras guardar los borradores y comprobar que no había alarmas de usuario pendientes en esta instalación. Los datos persistieron y las muestras no se duplicaron.
- Limpieza de la nota, carpeta, aviso, adjuntos, imagen de galería, copias y exportaciones temporales, además del APK de pruebas. La comparación final conserva idénticos los cuatro registros originales y mantiene exactamente las seis notas científicas. No aparecen crashes ni ANR del paquete en los registros conservados durante la validación. El teléfono queda en Inicio, con su tema Oscuro y sus preferencias de pantalla restauradas.

La compilación debug y release, lint debug y release, las 68 pruebas locales y la repetición final de las dos instrumentadas han pasado. El APK release continúa sin contener el archivo científico de desarrollo.

## Material 3 y contraste · 25 de noviembre de 2026

La revisión adopta la alternativa Material 3 pedida por el usuario. Se retiraron Haze y los efectos de cristal simulados. La compilación debug/release y lint de ambas variantes finalizaron correctamente, con las **69 pruebas locales** superadas. La nueva regresión recorre una agenda larga, comprueba que la cabecera se oculta y reaparece y conserva visible la acción Crear.

En el realme RMX3370, API 33, se revisaron el fondo negro uniforme, el contraste de texto, la fecha de la agenda, la cabecera al desplazar y la permanencia de la barra inferior. Se eliminó un recorte redundante en las superficies que interfería con su dibujo en hardware. La franja de estado protege el reloj al pasar contenido por debajo.

Se abrieron y cerraron las hojas de creación, carpetas, formato e imágenes. Su contenedor se prolonga hasta el borde inferior, cubriendo el área de navegación en lugar de dejar ver la barra de la app. Se comprobó también el tema claro y se restauró la preferencia previa Oscuro. Esta revisión física utiliza navegación por gestos; no se cambió la configuración de navegación del teléfono.

La comparación final conservó idénticos los 11 registros de notas y recordatorios y la carpeta que había al comenzar esta revisión. Las capturas de `ui-preview/` se regeneraron con datos sintéticos; las capturas del dispositivo y sus copias de datos se conservan solo como material privado local.

## Barras fijas · 26 de noviembre de 2026

La barra inferior se cambia a `NavigationBar` Material 3 de ancho completo, acoplada al borde y con insets de sistema propios. Las cabeceras del cuaderno, pantallas con Volver y editor usan un fondo opaco del tema. Se retira `enterAlways` y el contenido del cuaderno reserva el espacio de ambas barras mediante el padding de `Scaffold`, sin duplicarlo dentro de las listas.

La regresión de cabecera comprueba ahora que el título permanece visible al desplazar en ambos sentidos, que Crear sigue accesible y que los límites de los viewports de agenda y cuadrícula no invaden las barras. Esta revisión sustituye el comportamiento de ocultación descrito para el día 25. No había ningún teléfono conectado por ADB; se verifica localmente y no se afirma una nueva instalación o prueba física.

Resultado local: compilaciones debug y release, lint de ambas variantes y las 69 pruebas correctas, sin fallos ni omisiones. Se regeneraron las capturas sintéticas con las barras fijas.

## Cabecera que reaparece al inicio · 26 de noviembre de 2026

La cabecera de las pestañas del cuaderno usa ahora `exitUntilCollapsed`, conservando el fondo opaco. Se oculta al descender y no reaparece con un pequeño desplazamiento de vuelta mientras la lista siga lejos del principio. El padding de `Scaffold` se adapta a su altura sin permitir que el contenido se superponga. La barra inferior sigue acoplada al borde.

La regresión de UI comprueba una agenda larga: cabecera visible al empezar, oculta tras descender, todavía oculta al invertir brevemente el desplazamiento con posición mayor que cero y visible de nuevo con la posición de scroll a cero. También comprueba el colapso en la cuadrícula y que Crear permanece visible. Esta revisión sustituye la cabecera siempre fija del apartado anterior.

Resultado: compilaciones debug/release, lint de ambas variantes y las 69 pruebas locales correctas. Se instaló el APK debug en el realme mediante ADB inalámbrico. No se completó la comprobación manual de scroll al encontrarse el editor con una nota abierta; no se registra como prueba física superada.


## Nota «To Dos» · 26 de noviembre de 2026

Se comprobaron los seis puntos en orden: retirada de pantallas y recursos sin referencias; FAB con creación y navegación; doble toque en Buscar con campo enfocado; Markdown y vista previa; formato visible y panel único; cuadrícula de Inicio con vuelta a agenda y separadores por creación.

La regresión de scroll sigue comprobando ocultación al bajar y reapertura solo al llegar al inicio. Las pruebas nuevas comprueban el foco directo de búsqueda, la distribución real en dos columnas y su cambio a agenda, la ausencia de contenido privado en tarjetas y la alternancia de vista previa sin cambios de documento. Se mantienen las pruebas de editor nativo, almacenamiento, recordatorios y exportación.

El realme estuvo conectado al leer «To Dos» mediante una copia privada de la base. Después dejó de aparecer tanto en `adb devices` como en el descubrimiento mDNS. No se instaló ni se probó físicamente esta revisión, ni se modificó la nota original. Las imágenes actualizadas de `docs/ui-preview/` son capturas sintéticas de Robolectric, con datos de prueba.

Resultado final: **80 pruebas locales superadas**, sin fallos, errores ni omisiones. `assembleDebug`, `assembleRelease`, `lintDebug` y `lintRelease` correctos. El formateador de Android Studio revisó 98 archivos. Se corrigió el helper de capturas JVM para invalidar las capas cacheadas de Compose antes de dibujar en Canvas; esto evita documentar capturas incompletas y no cambia el código de la app.


## Correcciones: editor normal, FAB anclado y cuadrícula

El editor vuelve al formato visual anterior. Se mantiene lectura de documentos Markdown existentes y se comprueba que abrirlos no altera el contenido almacenado. La prueba de UI verifica la ausencia de controles Markdown y la disponibilidad del formato normal.

El FAB presenta sus seis acciones en la propia pantalla. La regresión comprueba que aparecen encima del botón, que este conserva su posición, que no hay un diálogo y que Volver cierra el menú. Se conservan las dos acciones de creación y la búsqueda con doble toque.

La regresión de Home usa ahora un ancho de 360 dp, el ancho lógico del realme (1080 px y 480 dpi), y verifica con coordenadas la distribución en dos columnas y el cambio real a una columna. El tamaño anterior de celda de 156 dp solo permitía una columna en ese dispositivo; pasa a 128 dp.

Resultado: **79 pruebas locales superadas**, sin fallos ni omisiones; compilaciones debug/release y lint de ambas variantes correctos. Se instaló el APK en el realme RMX3370 mediante USB y se verificaron la cuadrícula (tarjetas de 450 px) frente a agenda (936 px), el despliegue anclado al FAB, su cierre con Volver, la creación de un borrador vacío con editor normal, la apertura del formato visual y el foco de búsqueda con doble toque. El borrador se cerró sin contenido. La comparación de las 12 notas y la carpeta antes y después confirmó que todos sus campos permanecen idénticos. Las capturas del repositorio siguen siendo sintéticas; las capturas privadas del teléfono no se publican.


## Menú de formato, eliminación de casillas y FAB radial

La fila visible y el panel único se restauran sobre el editor normal. La regresión comprueba la disponibilidad directa de negrita y del panel con H6, sin controles Markdown. La prueba de casillas elimina una fila normal, la recupera con deshacer y elimina filas marcadas y vacías, conservando cuerpo, rangos y metadatos.

La prueba del FAB usa 320 dp de ancho, comprueba los radios de 108 y 216 dp, la ausencia de solapamientos entre los seis objetivos táctiles y la posición estable del botón principal. Se mantienen navegación, ambas opciones de creación, cierre con Volver y foco de búsqueda con doble toque.

Resultado: **80 pruebas locales superadas**, sin fallos ni omisiones; compilaciones debug/release y lint de ambas variantes correctos. El formateador revisó 98 archivos. En el realme RMX3370 se comprobó la distribución radial sin solapamientos, la aplicación y persistencia de negrita en el cuerpo normal, el panel nuevo con H6 y la eliminación de casillas marcadas y vacías. Deshacer recuperó sus identificadores y estado; eliminar todas conservó el cuerpo y la negrita. Se eliminó la nota exclusiva de prueba y la comparación de las 12 notas originales y la carpeta confirmó todos sus campos intactos. Las imágenes del repositorio son capturas sintéticas.


## To Dos · 28 de noviembre de 2026

Se implementaron los puntos 2–8 de la nota real en orden, excluyendo Biometría. Los commits y accesos están en [To Dos](to-dos-28-noviembre.md). `assembleDebug`, `assembleRelease`, `testDebugUnitTest`, `lintDebug` y `lintRelease` finalizaron correctamente: **96 pruebas locales**, sin fallos ni omisiones. Lint informa de 0 errores y 53 avisos en debug. El formateador de Android Studio revisó 108 archivos.

En el realme RMX3370, API 33, conectado por USB, se verificaron:

- Actualización sobre la instalación existente, conservando datos.
- Creación, reapertura, edición y eliminación de un tema personalizado; aspecto claro y oscuro y tema Gris. Restauración del modo anterior Como el dispositivo y de Original.
- Barra de formato sobre el teclado real, con inserción accesible desde Más opciones; negrita, H3 e interlineado 1.5 guardados en Room. Apertura del panel completo retirando el teclado y conservando el texto seleccionado.
- Archivo TXT seleccionado mediante SAF desde almacenamiento interno, copia privada comparada byte a byte y apertura/cancelación del selector de aplicaciones, sin enviar contenido. El proveedor Descargas no mostraba el archivo introducido por ADB; se completó la importación con el proveedor de almacenamiento interno.
- Fotografía sintética elegida en el selector del sistema, copia JPEG persistida y apertura/cierre de la imagen a pantalla completa.
- Obtención real del título «Example Domain» para un enlace HTTPS.
- Pulsación de tarjeta con indicación limitada al contorno redondeado, sin esquina cuadrada.
- Selección de dos notas de prueba, cancelación sin borrar y eliminación confirmada. Selección de dos recordatorios futuros, eliminación conjunta y retirada de su programación, conservando exactamente las preferencias de avisos originales.
- **Dos pruebas instrumentadas superadas**, incluidas la entrega de una URI de imagen desde el portapapeles nativo y la restauración del portapapeles previo.

El micrófono del editor está accesible y el dispositivo resuelve el Intent de reconocimiento de voz. Los resultados, cancelación e inserción se comprobaron en pruebas locales; no se grabó audio ambiente en esta revisión.

Se eliminaron las notas, recordatorios, archivos privados y medios temporales de prueba y el APK instrumentado. La comparación final conserva idénticos todos los campos de las **12 notas originales y la carpeta**, incluida To Dos. El teléfono queda en Inicio y no aparecen crashes del paquete en el buffer conservado. Las capturas y copias privadas del dispositivo no se incorporan al repositorio.


## Barras y editor simplificados · 28 de noviembre de 2026

La revisión sustituye el FAB radial por navegación inferior Material 3 Expressive, retira la búsqueda de Home y mueve el cambio de vista a la cabecera. El dictado pasa a la fila inferior del editor; se conservan las casillas de Lista y se retiran del menú de formato. No quedan acciones de concentración ni archivo.

Las **98 pruebas locales**, compilaciones debug/release y lint de ambas variantes finalizaron correctamente. La regresión de navegación comprueba objetivos sin solapamientos a 320 dp y escala 1.35; la de scroll vuelve a comprobar los límites superior e inferior del viewport. El caso de compatibilidad conserva accesibles las notas archivadas antiguas sin modificar sus datos. La paleta suavizada mantiene el contraste de texto/acciones comprobado por la suite.

Los accesos y la referencia oficial están en [Barras, Home y editor](barras-y-editor.md).


En el Xiaomi Redmi Note 8 Pro, API 36, conectado en esta revisión, se instalaron los cambios y se verificaron navegación, editor, listas, panel de formato, búsqueda, scroll, cambio de vista y ambos modos de apariencia. **Dos pruebas instrumentadas superadas**, incluida la del portapapeles nativo. Tras retirar la nota de prueba y su copia TXT, la comparación conserva idénticos los campos de las 9 notas y las 2 carpetas originales; DataStore y las preferencias de avisos coinciden con la copia inicial. El teléfono queda en Home y sin APK de pruebas, sin crashes del paquete en el buffer conservado. No se realizó una nueva prueba física en el realme en esta revisión.

## Revisión: selección directa, creación desde Inicio y limpieza · 28 de noviembre de 2026

Las **100 pruebas locales** pasaron sin fallos ni omisiones. Debug y release compilaron y completaron lint sin errores; permanecen recomendaciones de dependencias/API/KTX. Las regresiones comprueban selección inmediata sin diálogo intermedio, creación de ambos tipos desde la hoja, ausencia de «Tu agenda», compartir directo, Deshacer/Rehacer y dos inserciones de Lista sin perder el cuerpo. Se añadieron comprobaciones de copias editadas tras inicializar la búsqueda y de formateadores concurrentes con cambios de idioma y zona horaria.

La variante release activa R8 y reducción de recursos. Se instaló en el Xiaomi Redmi Note 8 Pro, Android API 36, firmada con la clave local de desarrollo solo para la prueba; no se configura una firma de distribución. Se verificaron lectura de notas anteriores, selección con pulsación larga y segundo toque, la hoja Crear desde Inicio y el guardado de una nota y un recordatorio independiente. En el editor se comprobaron Deshacer/Rehacer, dos casillas persistentes, el panel con H6, ausencia del menú global duplicado y acceso directo a Compartir. El PDF generado abrió el selector de Android; se canceló sin enviar. El archivo resultó válido y su título y cuerpo fueron extraíbles, aunque la extracción de la ligadura «fi» no fue fiel; esta revisión no certifica una extracción Unicode completa del PDF nativo.

Se reinstaló debug, se verificó la serialización real en Room y se eliminaron la nota y el recordatorio de prueba mediante selección múltiple y confirmación desde Buscar. Las **dos pruebas instrumentadas** pasaron, incluida imagen pegada desde el portapapeles real, con restauración del portapapeles y eliminación de su archivo. No se incorporó contenido del dispositivo a las capturas publicadas. Al terminar se compararon todos los campos de las **10 notas originales** y las **2 carpetas**, las preferencias de apariencia, la carpeta de exportación y la programación de avisos: permanecieron idénticos. Se eliminaron los dos TXT y el PDF temporales, se retiraron las copias privadas de verificación y no hubo crashes del paquete. El dispositivo quedó en Inicio, modo agenda y con la preferencia de apariencia original.

## Retirada de temas seleccionables y acento azul acero

Se eliminaron las paletas incorporadas, los temas propios, su formulario, los modelos `Appearance`/`CustomTheme`/`ThemePalette`, sus flujos y escrituras y el cálculo de colores a partir de acentos arbitrarios. Los modos claro, oscuro y del sistema se conservan. Compose usa esquemas estáticos y los selectores nativos de fecha/hora utilizan el mismo azul acero.

Resultado: **97 pruebas locales** sin fallos ni omisiones, compilaciones debug/release y lint de ambas variantes correctos. Se retiraron tres casos exclusivos de personalización y se adaptaron las regresiones restantes para comprobar acento fijo, contraste, ausencia del selector y migración de las preferencias antiguas. La prueba de actualización parte de una selección personalizada con JSON inválido y comprueba que se borren ambas claves, manteniendo el modo y otra preferencia sin relación. No cambia el esquema ni el contenido de Room. La captura actual de Ajustes se genera con datos sintéticos; esta revisión no añade una prueba física.

## Asistente de IA con Gemini · 29 de noviembre de 2026

`:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:lintDebug`, `:app:assembleRelease` y `:app:assembleDebugAndroidTest` terminaron correctamente tras `clean`. **194 pruebas locales: 193 superadas, 0 fallos y 1 omitida** (`GeminiLiveTest`, que necesita una clave). La rama de partida tenía 97. Lint: 0 errores y 46 avisos, dos más que antes, ambos por existir una versión más reciente de OkHttp.

Cubren el protocolo y los errores de Gemini contra un servidor HTTP local (streaming progresivo, cancelación, timeout, 401/403/404/429/5xx, respuestas incompletas), esquemas y argumentos, permisos, contexto, inyección de instrucciones, bucles de herramientas, reintentos, límites, ejecución única de propuestas, ajustes y estados de la interfaz. Usan datos ficticios y un proveedor simulado. El formulario de edición se prueba sin su diálogo porque, con Robolectric, un campo de texto dentro de `AlertDialog` no llega a estado inactivo; el diálogo real se comprueba en Android.

En un emulador Android API 35 pasaron las **3 pruebas instrumentadas** de IA: cifrado con Keystore (incluida la detección de archivos alterados) y recorrido enviar–editar–confirmar–guardar en una base Room en memoria, con proveedor simulado. También se recorrió la app y una release firmada con la clave de depuración: activar la IA, guardar una clave ficticia y comprobar la conexión y una petición contra el servidor real de Google, que la rechazó como se esperaba, sin crashes. Los cuerpos de petición generados por la app para todos los modos superaron el análisis de campos del servidor real.

**No verificado:** ninguna respuesta real de Gemini, porque no se dispuso de una clave. Quedan sin comprobar la validación del contenido de los esquemas por la API, la calidad de las respuestas y las cuotas. No se instaló ni probó nada en los teléfonos físicos.

## Editor por bloques · 29 de noviembre de 2026

Tras `clean`, `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:lintDebug`, `:app:lintRelease`, `:app:assembleRelease` y `:app:assembleDebugAndroidTest` terminaron correctamente: **335 pruebas, 334 superadas, 0 fallos y 1 omitida**. La rama de partida tenía 194. Lint no informa errores; permanecen recomendaciones de dependencias, API y KTX.

Se retiraron `RichEditorTest` y los casos de `MarkdownCompatibilityTest` y `DesignUiTest` ligados al editor anterior; sus comportamientos se comprueban ahora en las clases de bloques.

En un emulador Android API 35 (1080×2400), actualizando una instalación anterior con sus notas:

- Abrir notas de texto, con formato y Markdown no escribió ninguna fila; editar una modificó solo esa fila y dejó una copia idéntica al original. El comando de recuperación restauró el contenido byte a byte.
- Teclado táctil LatinIME: Intro, Retroceso al inicio, menú `/` filtrado y elegido con Intro, referencia `@`, atajo de lista y selección de texto.
- Arrastre con pulsación larga, navegación a una referencia y regreso, nota nueva con foco inmediato, apariencia clara y oscura, horizontal, texto al 150 % y nota de 800 líneas sin ANR. Las métricas de fluidez del emulador sin GPU no son representativas.
- Compilación release con R8 firmada con la clave local de desarrollo: apertura, migración y guardado.
- **5 pruebas instrumentadas** superadas, incluido el pegado de una imagen desde el portapapeles.

La revisión en el emulador corrigió imágenes que tapaban bloques, el menú sobre la línea escrita, el desplazamiento involuntario al arrastrar, la pérdida del historial al volver de una referencia y la falta de altura en horizontal.

**No verificado:** respuestas reales de Gemini, TalkBack, ratón o escritorio, teléfonos físicos y dispositivos anteriores a Android 15. No se instaló nada en los teléfonos conectados.

## Arrastre, barra de inicio e IA del editor · 29 de noviembre de 2026

En un Redmi Note 8 Pro (Android 16, navegación por gestos, Gboard):

- **Con la app ya instalada** se reprodujeron los fallos: el asa desplazaba la página si se movía sin esperar, un dedo desviado activaba «Atrás» y las acciones de IA del editor recibían de Gemini un error 400 por el esquema. Con la petición corregida (límite de lista retirado con el depurador) Gemini respondió; también funcionaron las sugerencias de título y etiquetas y la inserción de una propuesta. La nota temporal se eliminó y las siete notas previas quedaron idénticas.
- **Con una instalación de prueba aparte** (`applicationIdSuffix` temporal, retirada al terminar): arrastre inmediato, con dedo desviado, en una nota larga con desplazamiento en ambos sentidos, de un separador y de varios bloques seleccionados; escritura continua, Intro y Retroceso sin pérdida de caracteres; fila de asistente y botón en Inicio y Notas.

La versión con los cambios no se probó con una clave real: la instalación de prueba no tiene ninguna.

## Organización completa desde el asistente · 30 de noviembre de 2026

- **Pruebas locales:** `OrganizationCrudTest` cubre creación, lectura, cambio y borrado, permisos, propuestas caducadas, edición de bloques y el editor ante una nota eliminada; `AIUiTest`, la segunda confirmación.
- **Gemini real** (`GeminiLiveTest`, 3.5 Flash-Lite, datos inventados): conexión, esquemas de las acciones del editor y una petición que crea, mueve, etiqueta, edita bloques y elimina nota, tarea y carpeta; las propuestas aplicadas dejaron el estado esperado.
- **Redmi Note 8 Pro**, instalación de prueba aparte y desinstalada al terminar: crear carpeta y nota; marcar, borrar y añadir casillas y cambiar la etiqueta de la nota abierta; eliminarla junto a la carpeta, con segunda confirmación y cierre del editor; crear y eliminar una tarea; rechazo sin el permiso de tareas. La app instalada no se abrió ni se modificó.
- La prueba en el móvil mostró que el teclado seguía tapando las propuestas tras enviar; se corrigió y se repitió.

## Barra inferior flotante · 30 de noviembre de 2026

- `DesignUiTest` comprueba que la barra está centrada, que solo muestra iconos con destinos de 56 dp y que la última nota se puede desplazar por encima de los controles.
- Redmi Note 8 Pro, instalación de prueba aparte y desinstalada al terminar: Inicio y Notas en claro y oscuro, desplazamiento y barra oculta con el teclado de Buscar. Con los controles totalmente transparentes, el texto de las tarjetas se cruzaba con el de la barra del asistente; se añadió el fundido.

## Inicio con tareas de hoy y paleta obsidiana · 15 de diciembre de 2026

- `DesignUiTest.homeCombinesTodaysTasksWithRecentNotes` (390 dp, oscuro) comprueba el resumen (1 / 2, 50 %, nuevas y vinculadas), que las tareas de otros días no aparecen, el orden por hora, el chip de carpeta, el filtro **Pendientes**, completar y reabrir una tarea con persistencia, las cuatro notas recientes en dos columnas, **+ Nueva nota** y **Ver todas**.
- `homeDayKeepsOnlyTodaysTasksInTimeOrder` cubre el cálculo de `homeDay()` sin interfaz.
- Las regresiones existentes se adaptaron: la cabecera de Inicio queda fija, su barra inferior es solo navegación y está centrada, y el asistente aparece junto a Ajustes. Las comprobaciones del botón de creación pasan a la pestaña Notas.
- Suite local: 396 pruebas, 0 fallos y 3 omitidas (Gemini en vivo). Lint debug sin errores. No se probó en un teléfono.

## Paleta en toda la app, estado de sincronización, arrastre y QR · 15 de diciembre de 2026

- **Pruebas locales:** 398, 0 fallos y 3 omitidas (Gemini en vivo). `AppColorsTest` mantiene los contrastes con la paleta obsidiana y su inversión clara. `syncStatusSitsNextToSettingsAndSyncsOnRequest` comprueba la posición junto a Ajustes, sincronizar desde el menú y que desaparece sin vinculación. `noDropLineWhereTheBlocksWouldStayPut` cubre cuándo no hay línea de destino. Lint debug y release sin errores; compilan las APK debug y release.
- **Redmi Note 8 Pro**, instalación de prueba aparte y desinstalada al terminar, sin tocar la app instalada:
  - Arrastre de bloques: antes, la línea de destino se dibujaba sobre el borde entre bloques y tachaba el texto. Ahora se abre un hueco donde caerá el bloque y la línea va en su centro, recortada al área del editor. El bloque se soltó en el lugar indicado.
  - El escáner QR abre en vertical, tras conceder la cámara solo esa vez.
  - Splash y tema claro con la paleta invertida.
- No se probó una sincronización real en el teléfono: la instalación de prueba no estaba vinculada.

## Subir archivos a Documentos desde Inicio y línea de arrastre persistente · 17 de diciembre de 2026

- **Pruebas locales:** 401, 0 fallos y 3 omitidas (Gemini en vivo).
  - `homeUploadsChosenFilesToDocumentsWhileLinked` sustituye el selector del sistema por un registro de resultados falso. Comprueba que el botón está antes de **Nueva nota** en la misma línea, que pide los tipos admitidos, que envía los archivos elegidos, que muestra el resultado y que desaparece sin vinculación.
  - `uploadResultReadsAsOneSentence` cubre el texto del aviso.
  - `noDropLineLingersOnceTheDragIsOver` cubre la línea de destino que quedaba pintada tras soltar un bloque.
- Lint debug sin errores.
- **Clean Mind Web:** la prueba `a paired phone adds files to the document library` sube un Markdown con un dispositivo vinculado. Comprueba que no se duplica, que se rechaza el contenido inválido (415) y que la ruta no admite sesión web ni peticiones sin credenciales (403).

## Inicio reorganizado · 18 de diciembre de 2026

- **Pruebas locales:** 402, 0 fallos y 3 omitidas (Gemini en vivo).
  - `homeCombinesTodaysTasksWithRecentNotes` comprueba la fecha en español, el progreso «1 de 2» junto a las tareas, el orden por hora, **Ocultar hechas** y las cuatro notas recientes en filas a todo lo ancho, una debajo de otra.
  - `homeKeepsItsRowsApartWithLargeText` (360 dp, texto al 150 %) comprueba que el título, el progreso y el filtro no se pisan y que **Nueva nota** y **Subir** se apilan en lugar de cortarse.
  - `homeUploadsChosenFilesToDocumentsWhileLinked` sitúa ahora **Subir** a la derecha de **Nueva nota**, más estrecho y con al menos 48 dp de alto.
  - `homeDayKeepsOnlyTodaysTasksInTimeOrder` comprueba también que la fecha sale en español con el idioma del sistema en inglés.
- **Xiaomi (instalación `.prueba`, idioma del sistema en inglés):** la fecha aparece como «Viernes, 18 de diciembre», **Nueva nota** ocupa todo el ancho y las notas recientes muestran el título y el resumen completos.

## Estudio más cómodo, eficiente y accesible · 18 de diciembre de 2026

- **Pruebas locales:** 404, 0 fallos y 3 omitidas (Gemini en vivo). Lint debug sin errores.
  - `studyMovesFromNotebookToTopicWithFewTapsAndReadsWellWithTalkBack` (320 dp) recorre cuadernos, cuaderno y tema. Comprueba la flecha atrás y el menú de 48 dp, el progreso leído como una sola frase, «En curso · 2 apuntes» en la fila, las acciones de TalkBack (el primer tema no ofrece **Subir tema**) y que **Bajar tema** reordena. También comprueba que la tarjeta **Siguiente tema** abre el tema, que el selector de estado mide al menos 48 dp, que al marcar **Repasado** aparece el siguiente pendiente y que el progreso pasa a «2 de 5».
  - `studyKeepsEveryWordWithLargeText` (320 dp, texto al 150 %) comprueba que **Nuevo tema** y **Con IA** se apilan y que el estado pasa a una lista de opciones con palabras completas que sigue funcionando.
  - Las pruebas de Inicio siguen pasando con los componentes compartidos (`DesignGroup`, `ActionRow`, `PillAction`).
- **Xiaomi (instalación `.prueba`):** se creó un cuaderno con dos temas desde la app. **Siguiente tema** abrió DNS, el selector lo marcó como **Repasado**, el botón atrás del sistema volvió al cuaderno y la tarjeta pasó a «Siguiente tema: Subredes». No hubo cierres.

## Barra inferior igual en todas las pestañas y crear recordatorios desde Inicio · 19 de diciembre de 2026

- **Pruebas locales:** 404, 0 fallos y 3 omitidas (Gemini en vivo). Lint debug sin errores.
  - `every tab offers the assistant from its header and keeps one bottom row` recorre las cinco pestañas. Comprueba que **✦** está junto a Ajustes y que Inicio, Estudio y **+** ocupan exactamente la misma posición en todas.
  - `the bottom row fits 320 dp with 48 dp targets` comprueba que los cinco destinos y **+** caben en fila sin solaparse.
  - `homeCombinesTodaysTasksWithRecentNotes` comprueba que Inicio ya no tiene **Nueva nota** propio y que **+ → Nuevo recordatorio** crea un recordatorio.
  - `homeKeepsItsRowsApartWithLargeText` y `homeUploadsChosenFilesToDocumentsWhileLinked` sitúan **Subir** junto a la fecha o debajo, sin cortarse y con 48 dp de alto.
  - `studyScreen` espera a que la lista de cuadernos esté dibujada antes de tocarla; antes podía tocar demasiado pronto y fallar de forma intermitente.
- **Xiaomi (instalación `.prueba`):** en Inicio, **+ → Nuevo recordatorio** abrió el formulario de recordatorio. La barra y el **+** quedan en el mismo sitio en Inicio y Estudio. La instalación de prueba se desinstaló después.

## Espacios: Documentos, Proyectos y Cuentas · 25 de diciembre de 2026

- **Pruebas locales:** 429, 0 fallos y 3 omitidas (Gemini en vivo). Lint debug sin errores.
  - `SheetsTest` compara el motor de fórmulas con resultados exportados del de la web.
  - `WorkspaceTest` cubre el trabajo sin conexión, el archivo dañado, los conflictos y las ediciones hechas durante un intercambio.
  - `SpacesUiTest` recorre Espacios, Documentos, tableros, hojas y búsqueda. `undoWaitsForAChangeThatArrivesLate` cubre un fallo visto en el teléfono: **Deshacer** quedaba desactivado tras añadir una fila.
- **Xiaomi (instalación `.prueba`, compilación release minificada):** con un servidor aparte y datos inventados se vinculó el teléfono, se abrieron un PDF, una imagen y un Markdown, y se marcó una página. Sin conexión se editaron un tablero y una hoja que también cambiaron en la web: al volver se conservaron las dos versiones. Los borrados llegaron a la web y el PDF ya abierto se leyó sin conexión.

## Compartir, actualizar y cabecera · 26 de diciembre de 2026 (1.9.0)

- **Pruebas locales:** 446, 0 fallos y 3 omitidas (Gemini en vivo). Lint debug sin errores.
- **Xiaomi (instalación `.prueba`):** se guardaron texto, enlaces, archivos y texto seleccionado desde otras aplicaciones. La descarga de una versión nueva, su comprobación y la apertura del instalador funcionaron. Play Protect pidió enviar la app a Google para analizarla; se canceló y se instaló por cable, conservando las notas.

## Archivos, carpetas y selección · 26 de diciembre de 2026 (1.10.0)

- **Pruebas locales:** 450, 0 fallos y 3 omitidas (Gemini en vivo). Lint debug sin errores.
  - `selectingNotesNeverMovesThem` y su equivalente para archivos comparan la posición de cada elemento antes y durante la selección.
  - `thumbnailsAreMadeOnceAndSpareTheConnection` cubre la caché, el límite de 8 MB y la pausa tras un fallo.
- **Xiaomi (instalación `.prueba`, compilación release minificada):** con un servidor aparte y archivos inventados se vieron las miniaturas de una foto, de otra girada por EXIF y de un PDF; un PDF dañado y una imagen de 18 MB mostraron su icono. Se marcaron, compartieron y eliminaron varios archivos a la vez, y los cambios llegaron al servidor.

## Fase 1: contratos OpenAPI 3.1 y cobertura de Mind Unload · 30 de diciembre de 2026

- **Pruebas locales:** **475 pruebas en 51 suites** (**472 superadas**, 0 fallos, 0 errores y **3 omitidas** en `GeminiLiveTest`). `:app:assembleDebug` y `:app:lintDebug` sin errores (0 avisos en los archivos nuevos o modificados).
  - **`ContractParityTest` (7/7):** valida los parsers, serializers y clientes reales de Android frente a las 7 *golden fixtures* OpenAPI 3.1 copiadas byte a byte en `app/src/test/resources/contracts/` (`sync-pair.json`, `sync-exchange.json`, `sync-study.json`, `sync-workspace.json`, `sync-documents.json`, `sync-unload.json` y `note-document-v2.json`).
  - **`UnloadSyncTest` (5/5):** comprueba los cuatro endpoints de Mind Unload con `MockWebServer` (dirty sync y conflictos, captura con `createdAt`, `organize` `200` y `503 ai_unavailable` con bloque `ai`, `apply` para `accept`/`reject`/`modify` con overrides y `targetRef`, y errores `401`/`500`).
  - **`UnloadViewModelTest` (5/5):** comprueba captura offline y remota, conservación de `originalText` en edición/archivo/borrado, organización con IA (éxito y `AiUnavailable`) y aplicación de propuestas.
  - **`SyncEngineTest` (9/9, +3):** añade persistencia y limpieza de `deviceId` en `/api/sync/pair`, compatibilidad con `cleanmind-sync.json` legados o sin `deviceId`, y disparo seguro de `unload().edits` vinculado frente a desvinculado.
  - **`UnloadStoreTest` (5/5):** mantiene cubierta la persistencia JSON atómica, idempotencia y duplicados deterministas.
- No se realizó prueba física adicional en dispositivo durante esta fase (validación JVM/Robolectric y compilación debug).

## Fase 4: Room v7 (`UnloadStore` + `SyncOutbox`), `WorkManager` y token cifrado · 30 de diciembre de 2026

- **Pruebas locales:** **492 pruebas en 56 suites** (**489 superadas**, 0 fallos, 0 errores y **3 omitidas** en `GeminiLiveTest`). `:app:assembleDebug` y `:app:lintDebug` sin errores (0 avisos nuevos en archivos creados o modificados).
  - **`Migration6To7Test` (1/1):** valida la migración real v6 → v7, la conservación de notas/carpetas/estudio, las 6 tablas nuevas (`unload_*` y `sync_outbox`), índices, unicidad de `operationId` y cascada FK en `unload_proposal`.
  - **`UnloadJsonMigratorTest` (5/5):** cubre migración de `unload.json` completo, verificación SHA-256 del backup `unload.json.pre-room.bak`, idempotencia al reabrir, cuarentena de JSON corrupto, rollback transaccional ante fallo y `exportSnapshotForRollback`.
  - **`SyncOutboxTest` (4/4):** cubre `PENDING → IN_FLIGHT → ACKNOWLEDGED`, `RETRYABLE_ERROR` con backoff exponencial acotado a 15 minutos, `CONFLICT` y sustitución limpia de ID local en `captureQuick`.
  - **`SyncWorkerTest` (3/3):** cubre `SyncWorker` (`Result.success()` / `Result.retry()`) y encolado periódico/one-time en `WorkManager` mediante `WorkManagerTestInitHelper`.
  - **`SyncTokenStoreTest` (4/4):** comprueba que `pairNow` nunca escribe `"token"` en claro en `cleanmind-sync.json`, la migración perezosa segura con verificación de lectura y el borrado en `disconnectNow`.
  - **`ContractParityTest` (7/7):** paridad íntegra con `protocol: 1` tras la migración a Room v7.
- La prueba instrumentada real del Keystore de sincronización en hardware físico queda pendiente para validación en dispositivo/emulador.

## Fase 5: orquestador central de IA y fallback BYOK opcional · 30 de diciembre de 2026

- **Pruebas locales:** **504 pruebas en 58 suites** (**501 superadas**, 0 fallos, 0 errores y **3 omitidas** en `GeminiLiveTest`). `:app:assembleDebug` y `:app:lintDebug` sin errores (**36 avisos**, 0 nuevos).
  - **`ContractParityTest` (8/8):** incorpora `app/src/test/resources/contracts/sync-ai.json` (copia exacta byte a byte desde `cleanmindweb`) validando `SyncAIStatusResponse`, `SyncAIUnavailableError`, `SyncAICompleteRequest`, eventos NDJSON (`heartbeat`, `delta`, `done`, `error`), `SyncAIApplyRequest`/`Response` y `CentralAIClient` contra `MockWebServer`.
  - **`CentralAIClientTest` (4/4):** valida cabecera `Authorization: Bearer`, `fetchStatus`/`testConnection`, NDJSON con `toolCalls`, `providerState` opaco y `usage`, errores `503 ai_unavailable`, `401`/`403`/`429`, evento `error`, desconexión y timeout.
  - **`CentralAIRoutingTest` (7/7):** valida `AUTO`, `CENTRAL_ONLY`, `LOCAL_BYOK`, fallback BYOK antes de texto solo cuando existe clave local, ausencia de fallback tras texto o en `401`/`403`/`429`, confirmación obligatoria antes de escribir vía `ActionExecutor` y selector/test en `AISettingsViewModel`.
- Esquema Room v7 sin modificaciones.
