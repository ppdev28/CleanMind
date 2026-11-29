# Editor por bloques

El editor de notas trata cada nota como un documento formado por bloques ordenados. Los recordatorios independientes conservan su formulario propio.

## Pantalla

| Región | Contenido |
| --- | --- |
| Barra superior | Volver, estado de guardado y menú **Más opciones**: fijar, compartir o exportar, recordatorio, mover a carpeta, adjuntar archivo, seleccionar bloques, formato y espaciado, asistente (si la IA está activa) y eliminar. |
| Cabecera del documento | Icono opcional, título, subtítulo si existe, carpeta, etiquetas y aviso. **Propiedades** despliega subtítulo, icono, carpeta, etiquetas, recordatorio y fechas. Nada es obligatorio. |
| Bloques | Escritura continua. Tocar bajo el texto sigue escribiendo al final. |
| Barra de herramientas | Una fila sobre el teclado que cambia según lo que hagas. |

La barra tiene tres modos:

- **Escribir:** añadir bloque, formato y tipo, lista de tareas, deshacer, rehacer, referenciar nota, imágenes y archivos, dictar, acciones de IA (si procede), acciones del bloque y ocultar teclado.
- **Texto seleccionado:** negrita, cursiva, subrayado, tachado, resaltado, código en línea, enlace, borrar formato, IA, deshacer y rehacer.
- **Bloques seleccionados:** subir, bajar, cambiar nivel, convertir, duplicar, copiar, eliminar, seleccionar todos e IA.

## Bloques

Texto, Título 1–3, lista, lista numerada, lista de tareas, plegable, cita, destacado, código, separador, imagen, enlace y referencia a nota.

- **Insertar:** escribe `/` al principio de una línea o tras un espacio, o pulsa **+**. El menú filtra mientras escribes (`/heading`, `/todo`, `/bullet`, `/numbered`, `/toggle`, `/quote`, `/callout`, `/divider`, `/code`, `/image`, `/link`, `/note`, o su nombre en español). Una línea vacía se transforma; si tiene texto, el bloque nuevo se añade debajo. Direcciones y rutas no lo abren.
- **Referenciar:** escribe `@` y el título de otra nota. Tocar la referencia abre la nota. Si cambia su título, se actualiza; si se elimina, aparece tachada o como «Nota eliminada».
- **Acciones:** junto al bloque activo (o bajo el ratón) aparece un asa. Tócala para insertar arriba o debajo, subir, bajar, cambiar nivel, convertir, duplicar, copiar, seleccionar varios o eliminar. Arrástrala, o mantenla pulsada, para moverlo.
- **Mover:** el bloque viaja junto al dedo y una línea muestra dónde caerá; soltarlo sobre sí mismo no cambia nada. Cerca de los bordes la lista se desplaza sola. Imágenes, enlaces, referencias y separadores se arrastran manteniéndolos pulsados en cualquier punto (al soltar sin mover aparece su menú). Con varios bloques seleccionados, arrastrar el asa de uno los mueve todos. La franja del asa está excluida del gesto «Atrás» de Android.
- **Anidar:** hasta cinco niveles. Un plegable oculta los bloques anidados bajo él sin borrarlos.

### Atajos al escribir

En una línea de texto: `# `, `## `, `### `, `- `, `1. `, `[] `, `> `, `---` y ` ``` `. **Retroceso justo después** devuelve los caracteres tal como los escribiste. No se aplican al pegar ni dentro de código.

### Teclado físico

| Teclas | Acción |
| --- | --- |
| Intro / Mayús+Intro | Bloque nuevo / salto de línea dentro del bloque |
| Retroceso al inicio / Supr al final | Quitar formato o unir con el bloque contiguo |
| Flechas en los bordes | Pasar al bloque anterior o siguiente |
| Tab / Mayús+Tab | Aumentar o reducir nivel |
| Ctrl+Z / Ctrl+Y o Ctrl+Mayús+Z | Deshacer / rehacer |
| Ctrl+B, I, U, E, K | Negrita, cursiva, subrayado, código, enlace |
| Ctrl+Mayús+X / Ctrl+Mayús+H | Tachado / resaltado |
| Ctrl+D / Alt+Mayús+↑↓ | Duplicar / mover el bloque |
| Ctrl+Intro | Marcar tarea o plegar |
| Ctrl+A dos veces | Seleccionar todos los bloques |
| ↑↓, Intro, Esc con un menú abierto | Elegir o cerrar |

En un bloque de código, Intro escribe un salto de línea; Intro en una última línea vacía sale del bloque.

Al dividir con Intro, o unir con Retroceso, el campo en el que se escribe pasa con el cursor al bloque siguiente o anterior (`BlockEditorController.rowKey`). El teclado no se reconecta, así que no se pierde lo que se teclea enseguida. Los identificadores de los bloques no cambian.

## Decisión de tecnología

Se necesitaba edición por bloques con IME, selección, portapapeles y accesibilidad fiables, sin cambiar el stack (Kotlin, Compose, minSdk 24).

| Alternativa | Evaluación (29 de noviembre de 2026) |
| --- | --- |
| [CascadeEditor](https://github.com/linreal/cascade-editor) 1.10.1 | Editor por bloques para Compose. Exige minSdk 26 y compileSdk 37 y se construye con Compose 1.12; la app usa 24, 36 y 1.10.5. Adoptarlo retiraría Android 7 y obligaría a actualizar la interfaz de toda la app. No incluye plegable, destacado, imagen ni referencias. Proyecto joven con un mantenedor principal. |
| [Compose Rich Editor](https://github.com/MohamedRejeb/compose-rich-editor) | Texto enriquecido en un único campo; no aporta el modelo de bloques. |
| Editores web (TipTap, BlockNote…) en WebView | Cambian el stack y complican IME, tema, accesibilidad y archivos privados. |
| Un único `EditText` para todo el documento | Selección entre párrafos gratuita, pero identidad de bloques, plegado, imágenes y reordenación frágiles sobre *spans*. |
| **Un `EditText` nativo por bloque en `LazyColumn`** | **Elegida.** El motor de texto es el de Android, como en el editor anterior; la app solo añade la estructura de bloques. Sin dependencias ni cambios de versiones mínimas. |

No se añade ninguna dependencia. Markdown usa CommonMark y el pegado enriquecido jsoup, que ya estaban en el proyecto.

## Arquitectura

```text
model/blocks/                 Kotlin sin Android
  Block, Marks                tipos de bloque y rangos de formato
  BlockOps, BlockRewrite      operaciones puras sobre la lista
  BlockMigration              formatos anteriores → bloques
  MarkdownBlocks, HtmlBlocks  pegado y lectura de Markdown
  BlockText                   texto plano, Markdown y HTML
  Triggers, EditHistory       atajos, menús y deshacer
presentation/ui/edit_note/
  blocks/BlockEditorController  estado de una sesión de edición
  blocks/BlockEditText          campo nativo: teclado, IME, portapapeles
  blocks/BlockList, BlockRow    documento perezoso y filas
  blocks/BlockDrag, SuggestionMenu
  EditNoteScreen, NoteHeader, EditorTopBar, BlockToolbar, EditorSheets
  EditorAI*                     acciones de IA
ai/services/EditorAssist        tareas, esquemas y validación
```

El campo nativo informa de lo que ocurre; `BlockEditorController` aplica una operación pura, muestra el resultado en los campos y entrega el documento al `ViewModel`, que lo guarda. Un campo solo se redibuja cuando su contenido difiere, de modo que escribir no reinicia la composición del teclado. El campo del bloque activo permanece vivo al desplazarse.

## Modelo de datos

Los bloques se guardan **dentro** del documento de cada nota (`Note.content`). Room sigue en el esquema 4.

```text
NoteDocument
  blocks: List<Block>?   null en el formato anterior
  icon, tags             opcionales
  subtitle, reminder, files, pinned, espaciado…
Block
  id          estable; no cambia al editar, convertir ni mover
  type        PARAGRAPH … NOTE_REFERENCE
  content     Text(text, marks) | Image(file) | Link(url, title)
              | NoteReference(noteId, noteCreatedAt, title) | Divider
  properties  depth, checked, collapsed, align, start
```

- La anidación es una lista ordenada con profundidad: los hijos de un bloque son los siguientes con mayor nivel. Mover, duplicar y eliminar actúan sobre ese conjunto.
- Cuando hay `blocks`, son la **única** fuente del cuerpo: `text`, `marks`, `images`, `checklist`, `markdown` y `textAlignment` quedan vacíos. Búsqueda, tarjetas, exportación y asistente se derivan de los bloques.
- El prefijo `CleanMind:document:2` identifica el formato de bloques; `:1` y `CleanNotes:document:1` se siguen leyendo.
- Una referencia guarda el ID y la fecha de creación de la nota. SQLite puede reutilizar el ID de una nota borrada; la fecha evita que la referencia apunte a otra. `NoteDocument.referencedNoteIds` queda disponible para futuros *backlinks*.

## Migración y recuperación

1. Abrir una nota antigua la convierte **en memoria**. No se escribe nada.
2. La conversión es determinista e idempotente. Cada línea es un bloque; las marcas `•`, `1.`, `☐`, `☑` y los tamaños grandes pasan a listas y títulos; casillas e imágenes siguen después del texto, en ese orden. Las notas Markdown convierten encabezados, listas, tareas, citas, código, tablas (como código) y enlaces.
3. Título, fechas, carpeta, subtítulo, fijado, aviso y adjuntos no cambian.
4. En el primer guardado de la versión en bloques, el repositorio copia el contenido anterior a `files/note_backups/note-<id>.txt`. Si la copia falla, no se sustituye el original. La copia se escribe una sola vez y se borra al eliminar la nota; no es un historial.
5. Un documento dañado o de una versión desconocida se muestra como **No se pudo abrir** y el repositorio se niega a sobrescribirlo.

**No instales una versión anterior encima** después de editar notas: esa versión no entiende el formato 2 y mostraría el JSON como texto. Android lo permite mientras `versionCode` no cambie.

Recuperar una nota en una compilación **debug** (comprobado en el emulador API 35), con la app detenida y sustituyendo `emulator-5554` por la serie y `12` por el ID:

```bash
adb -s emulator-5554 shell am force-stop com.example.cleannotes
adb -s emulator-5554 shell "run-as com.example.cleannotes sh -c 'ls files/note_backups'"
adb -s emulator-5554 shell "run-as com.example.cleannotes sh -c 'sqlite3 databases/notes_db \"UPDATE note SET content = CAST(readfile(\\\"files/note_backups/note-12.txt\\\") AS TEXT) WHERE id = 12\"'"
```

`sqlite3` no está en todos los dispositivos. Antes de actuar sobre datos reales, copia la base de datos. En una compilación release los archivos privados no son accesibles con `run-as` y la app aún no ofrece restaurar desde la interfaz.

## Guardado

- 600 ms después de la última pulsación y, escribiendo sin pausa, como máximo cada 5 s.
- Al pasar a segundo plano, al volver y como último intento al destruirse el editor.
- Las escrituras se serializan; una escritura iniciada no se cancela. Eliminar espera a la escritura en curso para no resucitar la nota.
- Estados: **Cambios sin guardar**, **Guardando…**, **Guardado** y **No se pudo guardar · Reintentar**.
- El borrador pendiente se conserva al recrear el proceso (hasta 100.000 caracteres; por encima manda la base de datos).
- Deshacer y rehacer son de la sesión: sobreviven al giro y a visitar una referencia, no a cerrar el editor. No hay historial de versiones.

## Acciones de IA

Solo aparecen con la IA activada y requieren el permiso **Acceso a notas**. Ámbitos: selección, bloque (o bloques seleccionados) y nota completa.

Resumir, mejorar redacción, simplificar, corregir ortografía, extraer tareas, convertir en checklist, organizar, dividir en pasos y, para la nota completa, sugerir título y etiquetas.

- Se envía únicamente el texto del ámbito elegido y la instrucción (más las preferencias de Ajustes). Sin carpetas, tareas, otras notas ni historial. Imágenes y adjuntos no se envían.
- Máximo 12.000 caracteres y 150 bloques; nunca se recorta en silencio.
- Siempre hay vista previa: reemplazar, insertar debajo, añadir como nuevos bloques o descartar. Aplicar es un solo paso de deshacer y se rechaza si el contenido cambió.
- Reemplazar conserva los bloques no enviados y recupera enlaces y referencias cuyas palabras sigan presentes; el resto del formato en línea del texto reemplazado se pierde.

Comparten proveedor, clave, límites y errores con el [asistente](ia.md).

## Accesibilidad y pantallas

- Cada bloque es un campo nativo; un campo vacío sin indicación anuncia su tipo. Las referencias son enlaces activables.
- El asa ofrece las acciones **Subir bloque** y **Bajar bloque**; las casillas y plegables tienen nombre y estado.
- Los márgenes e *insets* propios del editor no afectan a otras pantallas.
- El teclado no pasa a pantalla completa en horizontal; ahí la barra superior se oculta mientras está abierto.

## Pruebas

```bash
./gradlew :app:testDebugUnitTest --tests 'com.example.cleannotes.blocks.*' --tests 'com.example.cleannotes.editor.*' --tests '*EditNoteViewModelTest' --tests '*EditorAssistTest' --tests '*BlockStorageTest'
```

El detalle y los resultados están en [Pruebas](pruebas.md).

## Límites y pendientes

- La selección de texto no cruza bloques; para varios bloques usa la selección de bloques.
- En teclado táctil no hay salto de línea dentro de un bloque (sí en código).
- Máximo cinco niveles. No hay tablas.
- Deshacer no cubre título, propiedades, adjuntos ni espaciado.
- Los títulos 4–6 antiguos conservan su tamaño, pero ya no se crean.
- Etiquetas e icono se ven en el editor; las etiquetas se pueden buscar. Las tarjetas y filtros de otras pantallas no cambian.
- No hay vista de *backlinks*. El selector de referencias no incluye recordatorios.
- Los archivos privados sin referencia siguen sin limpieza automática.
- Sin probar: respuestas reales de Gemini, TalkBack, ratón o escritorio, teléfonos físicos y dispositivos con Android anterior al 15.

[Índice de documentación](README.md).
