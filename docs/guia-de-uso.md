# Guía de uso

Clean Mind permite guardar ideas y apuntes personales en Android. No necesitas una cuenta para utilizarla.

## Pantallas

| Zona | Qué muestra                                                                              |
| --- |------------------------------------------------------------------------------------------|
| Cuaderno | Lista de notas agrupadas por fecha de creación, con opción de cuadrícula. |
| Notas | Notas normales, sin incluir recordatorios.                                               |
| Recordar | Acceso a la colección de recordatorios. Su pantalla se titula «Recordatorios».           |
| Espacios | Entrada a Archivos, Proyectos, Cuentas y Estudio, y lo último que has usado.         |
| Buscar | Resultados en notas, recordatorios, archivos, proyectos, hojas y Estudio.              |
| Estudio | Cuadernos, temario, progreso de repaso y apuntes vinculados.                              |
| Editor | Cabecera con título y propiedades, bloques, estado de guardado y barra de herramientas.  |
| Ajustes | Apariencia, IA, almacenamiento, bloqueo biométrico , sincronización web y recordatorios. |

La barra inferior es una píldora flotante con los iconos de **Inicio, Notas, Recordar y Espacios** (con texto grande se ocultan los nombres). La pestaña activa se distingue por su fondo de alto contraste. La fila es la misma en todas las pestañas: a la derecha de la píldora está el botón **+** (TalkBack lo anuncia como «Crear»), que abre una hoja con **Nueva nota**, **Nuevo recordatorio**, **Nuevo proyecto**, **Nueva hoja** y, con el teléfono vinculado, **Subir archivo**. Primero aparece lo propio de la sección abierta. La cabecera solo tiene la **lupa**, que busca en todo desde cualquier pestaña, y el menú **⋮**. La barra y los botones se ocultan mientras se escribe una búsqueda y vuelven al cerrar el teclado. Durante una selección múltiple, las pestañas y el **+** siguen en su sitio pero desactivados hasta cancelar o completar la selección.

El menú **⋮** es el mismo en todas las pestañas y reúne el **Asistente** (con la IA activada), la vista de lista o cuadrícula (en Notas), **Sincronizar ahora** con el estado de la web (con el teléfono vinculado) y **Ajustes**. Un punto sobre el icono avisa de que algo necesita atención: un problema de sincronización o una versión nueva.

**Inicio** resume el día. Arriba aparece la fecha, siempre en español. Para crear una nota o un recordatorio se usa el **+** de la barra inferior, como en el resto de pestañas. **Tareas de hoy** indica cuántas llevas hechas (por ejemplo, «1 de 3») con una barra de progreso, y debajo agrupa en un solo bloque las tareas con aviso para hoy, ordenadas por hora, con su carpeta o etiqueta y una casilla para completarlas o reabrirlas. Cuando hay alguna hecha aparece **Ocultar hechas**. Al final, **Notas recientes** muestra en filas a todo lo ancho las cuatro últimas notas editadas, con su resumen y la hora (o «Ayer», o la fecha), y **Ver todas** abre Notas.

## Bloqueo biométrico

Activa **Bloqueo biométrico** en **Ajustes** y confirma tu identidad en el diálogo de Android. Para activarlo necesitas una huella o un rostro compatible registrado. Después, la app pide desbloqueo al abrirla o al volver de segundo plano, incluso al entrar desde un aviso. Puedes usar la biometría o el PIN, patrón o contraseña del dispositivo. Desactivar el bloqueo también requiere confirmación.

Con el bloqueo activo se oculta la vista previa en Recientes. En Android 12L y anteriores también se impiden las capturas de la app. El bloqueo protege el acceso a la interfaz; los archivos exportados conservan su formato habitual.

## Crear una nota

1. Pulsa el botón **+**, abajo a la derecha, en cualquier pestaña.
2. Elige **Nueva nota** en la hoja de creación. El cursor ya está en el cuerpo: empieza a escribir.
3. El título es opcional; si lo dejas vacío, la app utiliza la primera línea legible al guardar.
4. Escribe `/` o pulsa **Añadir bloque** en la barra inferior para insertar títulos, listas o tareas. **Más opciones → Tag** permite añadir y quitar etiquetas. Desde el mismo menú puedes mover la nota a una carpeta o configurar un recordatorio.
5. Comprueba el estado de guardado en la barra superior o pulsa la flecha de volver, que guarda y cierra.

También puedes crear la primera nota desde el botón del estado vacío.

## Entender el guardado

El editor guarda unos 600 ms después de dejar de escribir, como máximo cada 5 s si no paras, y al salir de la app.

| Mensaje | Significado |
| --- | --- |
| (nada) | Nota nueva sin contenido: no se guarda. |
| Cambios sin guardar | Hay cambios pendientes. |
| Guardando… | Hay una escritura en curso. |
| Guardado | La última versión está guardada en el dispositivo. |
| No se pudo guardar · Reintentar | El intento ha fallado; tócalo para repetirlo. |
| No se pudo abrir | La nota no se pudo leer. No se modifica. |

Si intentas salir tras un error, puedes seguir escribiendo o descartar los cambios pendientes. Descartar no elimina una versión ya guardada.

No se garantiza recuperar un borrador tras un cierre forzado o un borrado de datos.

## Editar y consultar

En la lista y la cuadrícula de Cuaderno, las tarjetas se agrupan por día de creación. Encima de cada grupo aparecen la fecha completa, el número de notas y un separador. Las tarjetas muestran el título, el subtítulo si se ha escrito, la fecha de creación y el número de imágenes. Las notas de hoy y ayer muestran esas fechas en palabras. Para leer el cuerpo, abre la nota. La fecha de cada grupo se conserva al editar. Las notas antiguas utilizan la fecha que ya tenían almacenada. Puedes escribir su subtítulo en el editor.

Mantén pulsada una tarjeta para seleccionarla inmediatamente. Toca otras tarjetas para añadirlas o retirarlas de la selección. Con una sola seleccionada, **Más acciones de selección** ofrece **Compartir nota**, **Mover a carpeta** y fijar/desfijar. La pulsación normal fuera de la selección abre la nota.

Toca una tarjeta para abrir su contenido. Los cambios se guardan en la misma nota, manteniendo su identificador. Las colecciones conservan la fecha de última escritura para su orden habitual. Cuaderno ordena las notas por fecha de creación.

Cuaderno abre en una columna por defecto. El menú **⋮** alterna entre **Ver en cuadrícula** y **Ver como lista**. En cuadrícula, las notas fijadas aparecen primero. Tanto las fijadas como las demás se agrupan por fecha de creación, de más reciente a más antigua. Dentro de cada día, cada tarjeta ocupa la columna más corta.

La elección de vista pertenece al estado de cada pestaña. No hay un ajuste global de vista persistido en las preferencias.

## Crear un recordatorio

1. Desde cualquier pestaña, incluida Inicio, pulsa **+ → Nuevo recordatorio**. También puedes abrir **Recordar** y pulsar el **+** de su cabecera.
2. Escribe **¿Qué quieres recordar?**.
3. Activa **Avisarme** y elige la fecha y la hora, o desactívalo para guardar un pendiente sin notificación.
4. Añade un detalle opcional y pulsa **Guardar recordatorio**.
5. Consúltalo desde **Recordar**.

Los recordatorios independientes usan un formulario de tarea, sin herramientas de formato, fotografías ni archivo de notas. Se guardan al pulsar el botón; si vuelves con cambios pendientes, la app pide confirmar si quieres descartarlos. La lista muestra una casilla para completar, el título y la hora. El reloj permite posponer y la pulsación larga inicia la selección para compartir o eliminar. Puedes consultarlos en la pestaña **Recordar**.

**Repetición y opciones de aviso** permite configurar el mensaje, repetición (una vez o cada 1–365 minutos, horas, días, semanas o meses), sonido, vibración, prioridad y minutos de posposición. Puedes elegir el tono desde **Personalizar tono en Android**; Android controla los canales y puede silenciarlos.

También puedes añadir una notificación a una nota normal desde **Más opciones → Recordatorio** en su editor. En ese caso se conserva la nota y la fecha se configura desde una hoja inferior.

Concede el permiso de notificaciones en Android 13 o posterior. Para puntualidad, permite **avisos exactos** en Android 12 o posterior; sin ese acceso se programa un aviso aproximado que el sistema puede retrasar. Una fecha pasada sin repetición no programa otro aviso. Las repeticiones omiten ocurrencias pasadas. Al borrar el recordatorio o desactivar su notificación se cancela la alarma pendiente. Se recuperan las futuras tras reiniciar y actualizar la app. Una detención forzada desde Android puede impedir avisos hasta volver a abrir la app.

Pulsa la notificación para abrir su nota o **Posponer** (duración configurable de 1 a 180 minutos) para volver a recibirla. La repetición mantiene su calendario original. Puedes **Completar** un aviso sin eliminar la nota; si es periódico se programa la siguiente ocurrencia.

## Organizar en carpetas

En **Notas** cada carpeta aparece como un chip con su icono y su número de notas, y cada nota muestra la carpeta a la que pertenece. Toca el recuento junto al nombre de la carpeta seleccionada para elegir **Todas**, **Fijadas** o **Con imágenes**. El icono de carpeta con **+** abre **Gestionar carpetas**, donde puedes crearlas o renombrarlas. Selecciona una para consultar sus notas; la **Nueva nota** que crees con el **+** va a esa carpeta. Mantén pulsada una nota y abre **Más acciones de selección → Mover a carpeta**. **Sin carpeta** reúne las notas sin asignación. Eliminar una carpeta conserva sus notas. Notas no muestra una barra de búsqueda; utiliza la lupa de la cabecera. Estas carpetas son independientes del directorio de copias TXT de Ajustes. Consulta [Carpetas](carpetas.md).

## Buscar

Toca la lupa de la cabecera y escribe. Los resultados se agrupan por tipo y los filtros de arriba los reducen a uno solo. La búsqueda:

- Incluye notas, recordatorios, archivos (por nombre o etiqueta), proyectos y sus tareas, hojas y cuadernos.
- No distingue mayúsculas y minúsculas.
- Ignora los espacios al principio y al final de la consulta.
- Compara fragmentos literales; no implementa búsqueda aproximada ni normalización de tildes.
- Muestra una explicación inicial cuando la consulta está vacía.

El botón de borrar vacía la consulta. Si no hay resultados, prueba con un fragmento más corto o con otra palabra.

## Espacios

**Espacios** reúne Archivos, Proyectos, Cuentas y Estudio. Cada tarjeta resume su contenido y **Seguir por aquí** muestra lo último que has abierto o editado. Dentro de una sección, la flecha vuelve a Espacios.

### Archivos

Muestra la biblioteca de Clean Mind Web cuando el teléfono está vinculado. Puedes filtrar por tipo o favoritos, ordenar y buscar por nombre o etiqueta. PDF, imágenes, texto y Markdown se abren en la app; el resto, con otra aplicación. En un PDF se recuerda la página y el icono de marcador abre las **Notas de lectura**: marcadores, notas de página y los resaltados hechos en la web.

El botón junto al orden cambia entre **lista** y **cuadrícula**; la app recuerda la vista y el orden. Las imágenes y la primera página de los PDF aparecen como miniatura. Para crearlas, la app descarga con cualquier conexión los archivos de hasta 8 MB que se ven en pantalla; los más grandes muestran su icono hasta que los abres.

Mantén pulsado un archivo para seleccionar varios y marcarlos como favoritos, compartirlos o eliminarlos a la vez.

Los archivos abiertos quedan en la caché del teléfono y se pueden releer sin conexión, hasta que Android la libere. Marcar favoritos, editar, anotar, eliminar o subir archivos necesita conexión. **+ → Subir archivo** admite varios archivos de hasta 64 MB cada uno; un aviso indica cuáles se subieron, cuáles ya estaban y cuáles fallaron.

### Proyectos

Tableros con columnas y tareas, con prioridad, fecha y nota vinculada. Desliza entre columnas o toca su nombre. La casilla completa una tarea y al tocarla se edita o se mueve de columna. El icono de columnas permite añadirlas, renombrarlas, ordenarlas o eliminarlas.

### Cuentas

Hojas de cálculo compatibles con las de la web, con plantillas de **Deudas** y **Gastos**, hoja en blanco e importación de CSV o TSV. Toca una celda para editarla en la barra inferior. Al escribir una fórmula, tocar otra celda inserta su referencia. **Añadir fila**, o el número de una fila, la abre como formulario con las fórmulas ya calculadas. También hay deshacer, rehacer y **Exportar CSV**.

Proyectos y Cuentas funcionan sin conexión y sin vincular la web. Al sincronizar, si lo mismo cambió en los dos lados se conserva la versión de la web y la del teléfono se guarda como **(conflicto)**. Eliminar un proyecto o una hoja también lo elimina en la web.

## Estudio

Abre **Espacios → Estudio** y toca **Nuevo cuaderno**. Dale un nombre y, si te ayuda a orientar el repaso, añade un objetivo. La lista de cuadernos muestra en un solo bloque el nombre, el objetivo y una barra con los temas repasados de cada uno.

Cada nivel tiene una cabecera con la flecha para volver, el título y un menú **⋮**: el del cuaderno permite editarlo o eliminarlo, y el del tema, renombrarlo o eliminarlo. El botón atrás del sistema también sube un nivel. Dentro del cuaderno, el progreso aparece arriba y, debajo, la tarjeta **Siguiente tema** abre de un toque el primero que aún está por repasar. Usa **Nuevo tema** o **Con IA** para organizar el temario. Cada tema muestra su estado con un círculo (vacío, medio lleno o con un check) y en palabras, junto con el número de apuntes. Su menú permite subirlo, bajarlo, renombrarlo o eliminarlo; con TalkBack, esas mismas acciones están en el menú de acciones de la fila. Dentro de un tema, el estado se cambia con un toque en **Pendiente**, **En curso** o **Repasado**; con texto grande, las tres opciones aparecen como una lista. Al marcarlo como **Repasado**, al final aparece el siguiente tema pendiente.

En cada tema puedes buscar y vincular notas de la biblioteca o escribir un **Nuevo apunte** con el editor. Una nota puede aparecer en varios temas. Al desvincularla o eliminar su tema, la nota sigue en la biblioteca. Si la nota se borra, el tema muestra **Nota no disponible** y permite quitar ese vínculo.

Con Gemini configurado, el botón **Con IA** (que TalkBack anuncia como «Crear cuaderno con IA» o «Añadir temas con IA») prepara un temario editable. Para ampliar uno existente, activa el permiso para consultar notas en Ajustes de IA. Gemini recibe tu petición y, en ese caso, el nombre, el objetivo y los títulos del cuaderno. Los temas nuevos empiezan como **Pendiente**.

Cuando Android está vinculado a un servidor compatible, los cuadernos, el temario, el progreso y los vínculos se sincronizan en ambos sentidos. Puedes seguir editándolos sin conexión. Si el mismo cuaderno cambia a la vez en Web y Android, se conserva una copia del conflicto. Los apuntes siguen formando parte de la biblioteca.

## Eliminar

Mantén pulsada una tarjeta o un recordatorio para seleccionarlo y toca los demás elementos que quieras añadir. La barra de selección ocupa el lugar de la cabecera, sin mover el contenido; muestra el total y ofrece **Seleccionar visibles**, **Eliminar seleccionados** y cancelar. El filtro actual limita qué añade Seleccionar visibles. Confirma **Eliminar selección** en el diálogo; cancelar no borra nada. Un error mantiene la selección para reintentar y los controles se bloquean mientras se completa la operación. Borrar recordatorios cancela sus notificaciones programadas.

La eliminación es permanente en la base de datos de la app: no hay papelera ni función de deshacer. Si falla, se muestra un mensaje y la nota sigue disponible para volver a intentarlo.

## Compartir

En el editor, abre **Más opciones → Compartir o exportar**. También puedes mantener pulsada una nota en una colección y abrir **Más acciones de selección → Compartir nota**. Android permite elegir la aplicación receptora.

La hoja **Comparte tu nota** muestra una vista previa y permite elegir **Texto** o **PDF**. La acción principal cambia a **Compartir texto** o **Compartir PDF**. Texto envía directamente título, subtítulo y cuerpo, sin adjuntos, para pegarlo fácilmente en otras aplicaciones. PDF envía el documento con formatos básicos, páginas e imágenes, concediendo acceso temporal al archivo.

**Guardar archivo…** abre el selector de Android para elegir nombre y destino del TXT (UTF-8, sin marcas ni imágenes) o PDF. **Guardar en mi carpeta** aparece si hay un directorio configurado. **Copiar texto** copia título, subtítulo y cuerpo al portapapeles, independientemente del formato seleccionado. Los controles se desactivan mientras se prepara el archivo; se muestran errores y confirmaciones de guardado, sin dar por enviado un archivo al abrir el selector de aplicaciones.

En **Ajustes → Carpeta de las notas → Elegir carpeta**, autoriza un directorio. Cada guardado posterior actualiza `nota-ID.txt` en esa carpeta. Al elegir carpeta se copian también las notas existentes; **Copiar todas las notas ahora** permite repetir la copia. Las copias no se eliminan al borrar una nota en la app. La base de datos y los adjuntos originales siguen en almacenamiento privado. Esto no es una copia completa restaurable. El menú de exportación también ofrece **Guardar en mi carpeta** para TXT y PDF. Los fallos de copia se indican en Ajustes; el original local permanece guardado.

## Cambiar el aspecto

En Ajustes puedes elegir:

- **Como el dispositivo:** sigue la apariencia del sistema.
- **Claro:** fuerza el tema claro.
- **Oscuro:** fuerza el tema oscuro.

El acento es siempre **azul acero**, adaptado al modo claro u oscuro. Se han retirado el selector de paletas y la creación, edición y eliminación de temas propios. Los diálogos de fecha y hora también utilizan azul acero y siguen el modo de apariencia elegido.

La selección se aplica al guardarse y se conserva en DataStore. No hay un botón adicional para confirmar los ajustes. Si aparece un error de escritura, vuelve a seleccionar el tema; **Reintentar** vuelve a consultar las preferencias.

## Datos y límites

Las notas se guardan localmente y se pueden consultar sin conexión. Android puede hacer copias de seguridad según la configuración del dispositivo. El token de vinculación web se guarda en el directorio privado excluido de las copias de Android. Consulta [Datos y migraciones](datos-y-migraciones.md).

## Sincronizar con Clean Mind Web

1. En Clean Mind Web, abre **Ajustes → Dispositivos y sincronización → Vincular dispositivo** para generar un código temporal.
2. En Android, abre **Ajustes → Sincronización web** e introduce la dirección de tu servidor. Puedes añadir una segunda dirección en otra línea para alternar entre Tailscale y Wi-Fi local.
3. Pulsa **Escanear QR** para rellenar los campos con el QR de la web. También puedes escribir las direcciones y el código manualmente. Revisa los campos y pulsa **Vincular** para iniciar el intercambio. El estado muestra cuándo terminó. Puedes pulsar **Sincronizar** para pedir otro.

Las notas, recordatorios, cuadernos, proyectos y hojas se guardan primero en el dispositivo y se intercambian en ambos sentidos cuando hay conexión. La app busca cambios cada 20 segundos en primer plano con el editor cerrado. En segundo plano, Android decide cuándo ejecutar el trabajo periódico. Si se edita la misma nota en ambos lados, el servidor conserva una copia del conflicto. Puedes desvincular el dispositivo desde Android conservando sus notas locales o revocar su acceso desde la web. Un teléfono vinculado puede leer toda la biblioteca de Archivos. Proyectos, Cuentas y Archivos necesitan un servidor actualizado; si no lo está, la app avisa y el resto sigue sincronizando.

El historial de pruebas físicas está en [Pruebas](pruebas.md). Consulta la revisión de restauración del editor, FAB desplegable y cuadrícula en [Pruebas](pruebas.md).

[Índice de documentación](README.md).

## Escribir con bloques

Cada párrafo, título, elemento de lista, imagen o separador es un bloque. Escribir se comporta como en un documento: Intro crea el siguiente, Retroceso al principio quita el formato o une líneas, e Intro sobre un elemento vacío termina la lista.

- Escribe `/` para insertar un bloque o `@` para referenciar otra nota. Ambas acciones están en la barra inferior.
- Selecciona texto para aplicar estilos desde la barra inferior. **Formato y tipo de bloque** permite convertir el bloque, alinearlo o ajustar el espaciado de la nota.
- **Ordenar:** toca el asa junto al bloque para ver sus acciones, o mantenla pulsada para arrastrarlo. **Más opciones → Seleccionar bloques** permite actuar sobre varios.
- Usa **Deshacer** y **Rehacer** desde la barra inferior. Al eliminar un bloque también puedes deshacerlo desde el aviso.
- **Atajos:** `# `, `- `, `1. `, `[] `, `> ` y `---`. Retroceso justo después recupera los caracteres.

La lista completa de bloques, gestos y teclas está en [Editor por bloques](editor.md).

Las notas anteriores se abren como bloques conservando su contenido y no se modifican hasta que las edites.

## Imágenes

**Imágenes y archivos** permite elegir una fotografía, hacerla con una cámara instalada, pegarla desde el portapapeles o adjuntar un archivo. La imagen queda donde estabas escribiendo; puedes moverla como cualquier bloque. Tócala para verla completa y mantén pulsada para ver sus acciones. Se guardan como JPEG privados, con reducción de resolución y orientación corregida. Quitarla no borra la original y los archivos sin referencia aún no se limpian solos.

## Fijado

La pulsación larga en una colección abre la selección, donde puedes fijar. En el editor está en **Más opciones**. En la lista, las notas fijadas permanecen en su día. En la cuadrícula de Cuaderno aparecen al principio. También puedes encontrarlas con el filtro **Fijadas**. Las archivadas por versiones anteriores aparecen en las colecciones normales sin reescribir sus datos.

## Dictado, archivos y enlaces

**Dictar por voz** abre el reconocimiento del sistema. El texto sustituye la selección o se inserta en el cursor, y puede deshacerse. Requiere una aplicación de reconocimiento; su disponibilidad y uso de red dependen del dispositivo.

**Adjuntar archivo** abre el selector de Android. Se copian a almacenamiento privado, con un máximo de 25 MB. Aparecen al final de la nota; toca para abrirlos o usa **×** para quitarlos. Los nombres se incluyen en búsqueda y exportaciones, que no empaquetan los binarios.

Los enlaces HTTP/HTTPS y `www.` escritos generan hasta cinco tarjetas al final; el bloque **Enlace** muestra la suya en su sitio. Solo se solicitan metadatos, sin ejecutar HTML ni descargar imágenes, con caché temporal. Sin red se muestra el dominio.

## Asistente

Se activa en **Ajustes → Inteligencia artificial** con una clave de Gemini. Aparecen **Asistente** en el menú **⋮** de todas las pestañas y en el del editor, y **Acciones de IA** en su barra de herramientas. El asistente siempre muestra una vista previa antes de aplicar cambios. Se le puede pedir crear, consultar, cambiar o eliminar notas, tareas, carpetas, etiquetas y el contenido de una nota. Eliminar pide una segunda confirmación porque no hay papelera. Sin conexión o sin cuota, el resto de la app funciona igual. Pasos, privacidad y límites en [Asistente de IA](ia.md).

[Índice de documentación](README.md).

## Guardar desde otras aplicaciones

- **Compartir → Clean Mind** acepta texto, enlaces, imágenes y cualquier archivo, uno o varios.
- Al **seleccionar texto** en otra app, el menú de la selección ofrece **Guardar en Clean Mind**.

La app pregunta dónde guardarlo: en una **nota nueva**, al final de **una que ya tengas** o, si son archivos y el teléfono está vinculado, en **Archivos**. Las imágenes entran en la nota y el resto queda como adjunto (hasta 25 MB cada uno; 64 MB en Archivos). Con el bloqueo activado, primero hay que desbloquear.

## Actualizar la app

La app consulta en GitHub si hay una versión nueva, como mucho dos veces al día, al abrirla. Si la hay, aparece un aviso en Inicio y en el menú **⋮**. También se puede buscar en **Ajustes → Buscar actualizaciones**.

**Descargar e instalar** baja el APK, comprueba que ha llegado íntegro y abre el instalador de Android, que siempre pide confirmación. La primera vez hay que permitir a Clean Mind instalar aplicaciones; Android puede reiniciar la app al darlo, y basta con volver a pulsar el botón. Play Protect puede ofrecer analizar la app. Las notas se conservan.
