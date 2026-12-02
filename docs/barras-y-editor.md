# Barras, Home y editor

## Navegación y Home

- La navegación es una píldora flotante de 64 dp de alto, con los iconos de Inicio, Notas, Recordar y Buscar. Un círculo azul acero de alto contraste indica el destino seleccionado. La píldora y el botón de creación se centran en una sola fila. Cuando la IA está activada, el botón **✦** de 54 dp se centra justo encima del botón de creación.
- El botón cuadrado con esquinas redondeadas y el icono de un lápiz escribiendo, anunciado como «Nueva nota», mide 64 dp, muestra el icono a 42 dp y tiene fondo azul acero. Está al extremo derecho de la fila y abre la hoja **Crear**, con Nueva nota y Nuevo recordatorio desde cualquier pestaña, incluida Inicio. Se oculta durante la selección múltiple y con el teclado abierto.
- Buscar enfoca el campo al entrar. La barra se oculta con el teclado de búsqueda y reaparece al cerrarlo.
- Nuevo recordatorio está en la hoja Crear y en el **+** de la cabecera de Recordar, también cuando hay avisos en la colección.
- Inicio y Notas tienen 24 dp de margen superior en su contenido. Inicio conserva fechas y agrupación por creación, sin barra de búsqueda ni título «Tu agenda». El cambio entre cuadrícula y agenda está junto a Ajustes. En Notas y Buscar, el mismo lugar cambia lista/cuadrícula.
- La pluma de `ic_launcher_foreground`, el mismo dibujo del icono de la app, acompaña a Clean Mind. El resto conserva Material Symbols con peso 500.
- La barra superior sigue la referencia visual: fondo plano, altura de 64 dp, título de peso normal y botones de 48 dp. La pluma ocupa el espacio inicial de la cabecera de Inicio; las pantallas secundarias usan ese espacio para Volver.
- Bajo la cabecera, el contenido va en un panel (`ContentSheet`) de color `surface` con esquinas superiores de 32 dp, que contrasta con el fondo de la barra. Lo comparten Inicio, Notas, Recordatorios, Buscar, Ajustes y ambos editores; al desplazar, el contenido se recorta con la curva.
- La cabecera se oculta al descender y reaparece al llegar al inicio. El contenido se desplaza por detrás de los controles inferiores y las listas dejan espacio al final para que el último elemento se vea por completo.

La pulsación larga selecciona directamente una nota o recordatorio, sin hoja intermedia. Un toque añade o retira otros elementos. Con una sola nota seleccionada, Más acciones de selección permite compartir, mover y fijar; eliminar usa el mismo diálogo y operación transaccional para uno o varios elementos.

## Editor

> Sustituido por el [editor por bloques](editor.md). Este apartado describe la revisión anterior.

La fila inferior ofrece **Dictar, Lista, Imagen y Recordar**. Con teclado usa iconos compactos y con texto grande puede distribuirse en dos filas para evitar recortes.

Se retira el menú global de tres puntos: Compartir está en la cabecera, Deshacer/Rehacer en la barra de formato y las inserciones en la fila inferior. Todos los botones de la barra de formato, incluido Más formato y espaciado, comparten el mismo scroll horizontal; no hay un botón fijo que recorte las opciones al pasar por debajo. El panel completo de formato y las opciones propias de cada imagen permanecen disponibles.

Las casillas se crean con Lista, mantienen su edición, borrado y Deshacer. Se retiran los accesos de casilla en la fila de formato y en su panel; las viñetas, números, estilos y espaciado permanecen disponibles.

Se eliminan concentración y archivo del editor y el menú de las notas. Las notas archivadas anteriormente se muestran en las colecciones habituales sin reescribir el documento. El campo antiguo se conserva por compatibilidad.

## Contraste

La app usa fondos casi negros y blanco roto, texto gris y contornos suaves. El azul acero es el acento principal. Crear usa `#3E7194` y el botón del asistente usa `#76529B`. El contenido contrasta con las barras. Oscuro utiliza cabecera `#141414`, contenido `#0A0A0A`, barras de los editores `#1F1F1F` y texto `#F5F5F5`; claro utiliza cabecera `#EEEEEE`, contenido `#FCFCFC`, tarjetas de notas `#E8EBEF`, barras de los editores `#EEEEEE` y texto `#1C1C1C`. La navegación principal usa gris claro (`#E5E5E5`) con iconos azul oscuro en claro, y gris carbón (`#333333`) con iconos azul muy claro en oscuro. No hay selector de paletas ni temas propios. Los errores conservan su color semántico.

## Verificación

Compilaciones debug/release, lint de ambas variantes y **97 pruebas locales** correctas, sin fallos ni omisiones. La suite conserva las regresiones del editor, casillas, metadatos, almacenamiento y selección múltiple. Incluye navegación de cuatro destinos y botón flotante a 320 dp con texto grande, ausencia de solapamientos, búsqueda con foco, colocación de cambio de vista junto a Ajustes y acceso a notas archivadas antiguas.


En la revisión anterior, la comprobación física se realizó en el Xiaomi Redmi Note 8 Pro conectado, Android API 36. Se verificaron los cinco accesos, creación contextual de aviso, cambio de vista en Home/Notas, ausencia de búsqueda en Home, dictado inferior con teclado, creación y persistencia de una casilla desde Lista, ausencia de casillas en formato y de archivo en el menú, búsqueda con foco y filtrado, navegación durante scroll y ambas apariencias. Las dos pruebas instrumentadas también pasaron. El modo previo Como el dispositivo se restauró. Se eliminó la nota temporal y su copia TXT y se compararon todos los campos de las 9 notas originales y las 2 carpetas. Las capturas del repositorio son sintéticas; las del dispositivo se mantienen fuera del repositorio.

Las capturas actuales de [Inicio](ui-preview/home-dark.png), [selección](ui-preview/selection-home-dark.png), [creación](ui-preview/creation-sheet-dark.png) y [editor](ui-preview/editor-dark.png) se generan con datos sintéticos de Robolectric.

La revisión actual añade validación de la variante release optimizada en el Xiaomi y repite las dos pruebas instrumentadas. Tras retirar los elementos temporales, las 10 notas originales, las 2 carpetas y las preferencias permanecen idénticas. El detalle está en [Pruebas](pruebas.md).
