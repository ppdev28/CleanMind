# Navegación, Inicio y selección

## Cabecera

`CustomTopBar` mide 64 dp y tiene el nombre de la sección, la **lupa** y el menú **⋮**, iguales en todas las pestañas. En Buscar y en las secciones de Espacios añade la flecha de volver. Con texto grande, el título se reduce en lugar de cortarse.

El menú (`AppMenuButton`) reúne la actualización disponible, el asistente, la vista de Notas, la sincronización y Ajustes; cada entrada aparece solo cuando tiene sentido. Un punto sobre el icono avisa de una versión nueva o, en rojo, de un problema de sincronización.

En Inicio la cabecera queda fija. En las demás pestañas se oculta al bajar y reaparece al llegar al inicio de la lista.

## Barra inferior

`NotebookBottomBar` es una píldora flotante con **Inicio, Notas, Recordar y Espacios**: destinos de 48 dp de alto, con iconos de trazo redondeado (`RoundedIcons.kt`) y su nombre debajo. Con texto grande se ocultan los nombres, que TalkBack sigue leyendo. Dentro de una sección de Espacios sigue marcado Espacios.

A su derecha está el **+**, de 56 dp, que abre la hoja de creación: nota, recordatorio, proyecto, hoja y, con el teléfono vinculado, subir archivo. Primero aparece lo propio de la sección abierta. La fila ocupa el mismo sitio en todas las pestañas y se oculta con el teclado abierto.

## Inicio

Muestra la fecha en español, las tareas de hoy con su progreso y las cuatro últimas notas editadas. Todo cabe en bloques de filas a lo ancho y se reordena con texto grande.

## Selección múltiple

La pulsación larga selecciona directamente una nota, un recordatorio o un archivo, y un toque añade o retira otros. La barra de selección ocupa el lugar de la cabecera, así que el contenido no se mueve, y la fila inferior queda desactivada en su sitio.

| Elementos | Acciones |
| --- | --- |
| Notas y recordatorios | Seleccionar visibles y eliminar. Con uno solo, también compartir y fijar; las notas se pueden mover a una carpeta. |
| Archivos | Seleccionar visibles, favoritos, compartir y eliminar. |

En Buscar no se ofrece Seleccionar visibles.

## Capturas

Generadas por las pruebas con datos inventados: [Inicio](ui-preview/home-dark.png), [Notas](ui-preview/notes-folders-dark.png), [selección](ui-preview/selecting-list-dark.png), [Archivos](ui-preview/files-grid-dark.png), [Espacios](ui-preview/spaces-light.png) y [creación](ui-preview/creation-sheet-dark.png). La pantalla de edición se describe en [Editor por bloques](editor.md).

[Índice de documentación](README.md).
