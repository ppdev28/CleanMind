# Asistente de IA con Gemini

Barra de comandos que entiende el contexto de la pantalla y puede crear, leer, cambiar y eliminar notas, tareas, carpetas, etiquetas y el contenido de las notas. **Propone** cada cambio: nada se escribe hasta que la persona lo confirma. Con la IA desactivada (valor inicial) la aplicación no muestra rastro de ella.

> **Antes de distribuir la app.** Las [condiciones de la API de Gemini](https://ai.google.dev/gemini-api/terms) (23 de marzo de 2026) dicen que solo se pueden usar servicios de pago al ofrecer una aplicación a usuarios del Espacio Económico Europeo, Suiza o Reino Unido. También limitan el uso a mayores de 18 años y a fines profesionales o de desarrollo. La cuota gratuita sirve para desarrollar y probar; publicar en España con ella no cumple esas condiciones.

## Configurar la clave

1. Crea una clave en [Google AI Studio](https://aistudio.google.com/apikey). Usa un proyecto **sin facturación** para que solo pueda consumir cuota gratuita; la app no activa ni gestiona la facturación.
2. En Clean Mind abre **Ajustes → Inteligencia artificial**.
3. Pega la clave, pulsa **Guardar clave** y **Comprobar conexión**. La comprobación consulta el modelo y no consume tokens.
4. Activa **Activar la IA** y los permisos **Acceso a notas** y **Acceso a tareas** que quieras conceder.

La clave se cifra con AES-256-GCM y una clave de Android Keystore, en `noBackupFilesDir` (fuera de copias de seguridad y traspasos). No forma parte del APK ni del repositorio y viaja en la cabecera `x-goog-api-key`, nunca en la URL. No hay backend.

## Uso

El botón **✦** abre el panel del asistente desde Inicio, Notas, Recordar y Buscar. Está justo encima de **Nueva nota**. En el editor de notas aparece en **Más opciones → Asistente**.

| Función | Cómo |
| --- | --- |
| Petición libre, capturar y organizar | Escribir y enviar. Gemini usa herramientas cuando las necesita. |
| Buscar en lenguaje natural | «¿Qué ideas anoté la semana pasada?». Los resultados se pueden abrir. |
| Volcar ideas | Cambia el modo del campo; separa el texto en tareas y notas. |
| Dividir en pasos | En una nota añade casillas; para una tarea propone una nota «Pasos: …». Pasos de 5, 15 o 30 minutos. |
| Planificar mi día | Hasta 5 bloques. Los avisos que sugiere llegan sin marcar. |
| Priorizar | Hasta 7 tareas con motivo. No guarda prioridades. |
| Resumir | Resume la nota abierta o un texto pegado; ofrece añadir el resumen al final. |
| Organizar y duplicados | Sugerencias de la pestaña Notas. |

### Qué puede organizar

| | Crear | Leer | Cambiar | Eliminar |
| --- | --- | --- | --- | --- |
| Notas | Título, texto, casillas, carpeta y etiquetas | Buscar, listar por carpeta, etiqueta o fecha, abrir | Título, subtítulo, icono, etiquetas, carpeta, fijar | Sí |
| Contenido de una nota | Bloques nuevos en cualquier punto | Bloques numerados | Texto, tipo, casilla, sangría y orden | Bloques |
| Tareas y recordatorios | Con o sin aviso | Pendientes, completadas, plan del día | Título, detalle, fecha, repetición, completar y reabrir; aviso en una nota | Sí |
| Carpetas | Sí | Con número de notas | Renombrar | Sí; sus notas se conservan |
| Etiquetas | Al crear o cambiar una nota | Con número de notas | En una nota o en todas | De una nota o de todas |

No crea ni abre imágenes y archivos (sí puede mover o quitar el bloque de una imagen), y no cambia los ajustes de la app ni los de la IA.


Cada propuesta se puede marcar o descartar, y editar si crea o renombra algo. **Confirmar selección** y **Confirmar todo** aplican los cambios uno a uno; solo aparece «Hecho» cuando se ha guardado. Una propuesta se aplica como máximo una vez, los posibles duplicados llegan sin marcar y una petición nueva reemplaza las propuestas pendientes. Cerrar el panel cancela la generación.

### Eliminar

Las propuestas que pierden algo (eliminar una nota, tarea, carpeta, bloque o etiqueta) aparecen en rojo y piden una **segunda confirmación** que nombra lo que se va a perder. No hay papelera: no se puede deshacer. Antes de escribir se comprueba que lo propuesto sigue igual; si la nota o el bloque cambiaron entretanto, no se toca. Si se elimina la nota abierta, el editor se cierra al cerrar el asistente y no vuelve a guardarla.

Reescribir el texto de un bloque conserva los enlaces y referencias cuyas palabras sigan, pero pierde el resto del formato de ese texto.

## Acciones dentro del editor

**Acciones de IA** transforma la selección, un bloque o la nota completa: resumir, mejorar, simplificar, corregir ortografía, extraer tareas, convertir en checklist, organizar, dividir en pasos y sugerir título o etiquetas. Es una petición sin herramientas ni historial que envía **solo** el texto elegido, hasta 12.000 caracteres y 150 bloques. El resultado se previsualiza y solo se aplica al confirmarlo. Requiere **Acceso a notas**. Ver [Editor por bloques](editor.md#acciones-de-ia).

## Correspondencia con las entidades de la app

| Concepto | En Clean Mind |
| --- | --- |
| Nota, idea, pensamiento, lista | Nota, con bloques de tarea si es una lista |
| Tarea y recordatorio | Recordatorio, con fecha de aviso opcional |
| Subtareas | Casillas de una nota |
| Categorías y etiquetas | Carpetas y etiquetas de nota |
| Prioridad, duración, dependencias | No se guardan; se comentan en la respuesta. Se puede proponer fijar una nota |

No se ha cambiado el esquema de Room ni se han añadido entidades.

## Herramientas

Lectura (se ejecutan solas, dentro de los permisos): `search_notes`, `list_notes`, `get_note`, `get_note_blocks`, `find_duplicates`, `list_folders`, `list_tasks`, `get_daily_context`. Las listas se recorren por páginas de hasta 50 elementos y el contenido, de 40 bloques.

Escritura (solo crean propuestas): `create_note`, `update_note`, `edit_note_content`, `delete_item`, `create_task`, `update_task`, `complete_task`, `add_subtasks`, `create_folder`, `rename_folder`, `delete_folder`, `move_note_to_folder`, `rename_tag`, `set_pinned`.

Gemini no recibe las longitudes máximas de texto ni los límites de lista superiores a 40 elementos: se explican en la descripción y se comprueban al recibir la respuesta. Con un límite de 300 elementos, la API rechazaba las acciones del editor con un error 400 («too many states for serving»).

Cada herramienta declara un esquema JSON, valida los argumentos y comprueba permisos; `ActionExecutor` vuelve a comprobarlos al guardar. La búsqueda usa la misma regla que la pantalla Buscar (`Note.matches`).

## Qué se envía

Solo al pedir algo: la petición, fecha y zona horaria, idioma del dispositivo, pantalla, permisos y, según estos, la nota abierta (hasta 8.000 caracteres; 24.000 al resumirla), hasta 20 nombres de carpeta, las 8 tareas pendientes más próximas, los últimos 4 intercambios y lo que devuelvan las herramientas. No se envía el contenido de imágenes ni adjuntos; sus nombres forman parte del texto de la nota. La app no registra peticiones ni respuestas en logs. Se usa `generateContent`, que no guarda la conversación en el servidor como estado; la retención de Google se rige por sus condiciones.

Según esas condiciones, en el EEE, Suiza y Reino Unido las reglas de datos del servicio de pago se aplican también a la cuota gratuita. En otras regiones los datos gratuitos pueden usarse para mejorar productos y ser revisados por personas.

### Inyección de instrucciones

El texto de las notas viaja como valores JSON marcados como datos no confiables, nunca en el mensaje de sistema. La defensa efectiva no depende de que el modelo obedezca: solo puede llamar a herramientas declaradas, no puede abrir direcciones ni cambiar ajustes, todo cambio requiere confirmación y eliminar requiere dos. Las respuestas se muestran como texto plano. Un modelo engañado aún podría redactar una respuesta incorrecta o una propuesta no deseada, que hay que revisar.

## Cuotas, errores y consumo

| Control | Valor inicial | Configurable |
| --- | --- | --- |
| Peticiones por minuto | 8 | 1–30 |
| Peticiones por día | 100 | 1–1.000 |
| Tokens por día | 100.000 | 1.000–2.000.000 |
| Tokens por respuesta | 4.096 | 512–8.192 |
| Llamadas al modelo por petición | 6 | No |
| Llamadas a herramientas por petición | 32 | No |
| Propuestas por petición | 30 | No |
| Reintentos | 2, con espera exponencial de hasta 20 s | No |

Los límites diarios usan el día local y son independientes de la cuota de Google, que se consulta en AI Studio. Un 429 de cuota diaria no se reintenta; uno por minuto sí, respetando la espera indicada. No se reintenta una respuesta de la que ya se ha mostrado texto. El consumo mostrado es el que informa Gemini; una petición cancelada puede no contarse.

Una petición libre que consulta datos gasta al menos dos llamadas. Las funciones dirigidas gastan una. No se usa caché explícita de contexto.

## Modelos

Predeterminado: `gemini-3.5-flash-lite`. También `gemini-3.6-flash` y `gemini-3.8-flash`, o cualquier identificador Flash de texto escrito en Ajustes. Se eligieron por figurar como estables y con nivel gratuito en la [página de precios](https://ai.google.dev/gemini-api/docs/pricing) consultada el 29 de noviembre de 2026; comprueba ahí cambios posteriores. Un modelo Flash escrito a mano puede ser de pago si la clave tiene facturación.

## Arquitectura

```
ai/domain        AIProvider, AIRequest/AIMessage, AIAction, ajustes y errores
ai/providers     gemini/: único código que conoce el protocolo de Google
ai/services      AIService, ContextService, ConversationService, ActionExecutor,
                 SmartFeatures, ProposalFactory, UsageService
ai/tools         esquemas, permisos y herramientas de notas, contenido, tareas y carpetas
ai/prompts       SystemPrompt (se le añaden las instrucciones de Ajustes)
ai/data          almacenamiento cifrado y ajustes en DataStore
presentation/ui/ai  panel, campo de petición, respuesta, previsualización y ajustes
di/AiModule      enlaces de Hilt
```

Se usa REST sobre OkHttp porque no hay un SDK de Google utilizable aquí: la [lista de bibliotecas](https://ai.google.dev/gemini-api/docs/libraries) da por retirado el SDK de Android y recomienda Firebase AI Logic, que exige un proyecto Firebase y gestiona la clave de otra forma; el SDK Java no menciona Android y requiere Java 17. Google considera `generateContent` heredado pero plenamente compatible; la alternativa, Interactions API, guarda las interacciones en servidor de forma predeterminada.

### Añadir otro proveedor

Implementa `AIProvider`, añade su valor a `AIProviderId` y un `@Provides @IntoSet` en `AiProviderModule`. Servicios, herramientas y UI no cambian. La pantalla de ajustes aún no permite pulsar para cambiar de proveedor: hay que conectar esa selección.

## Pruebas

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
./gradlew :app:testDebugUnitTest --tests 'com.example.cleannotes.ai.*'
```

Usan un proveedor simulado o un servidor HTTP local: no gastan cuota. Para la prueba opcional con la API real, copia `.env.example` a `.env`, pon una clave y ejecuta:

```bash
set -a; . ./.env; set +a
./gradlew :app:testDebugUnitTest --tests '*GeminiLiveTest' --rerun
```

Las pruebas instrumentadas (`com.example.cleannotes.ai`) comprueban el Keystore real y el recorrido enviar–editar–confirmar–guardar con una base en memoria. **Ejecútalas solo en un emulador**: las tareas `connected…` de Gradle desinstalan la app al terminar y borrarían las notas de un teléfono.

```bash
adb -s emulator-5554 install -r -t app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5554 install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s emulator-5554 shell am instrument -w -e package com.example.cleannotes.ai \
  com.example.cleannotes.test/androidx.test.runner.AndroidJUnitRunner
```

## Pendiente

- Validar con Gemini real las funciones dirigidas, los modelos distintos del predeterminado y las cifras de cuota. Una petición que organiza varios elementos consumió entre 7.000 y 13.000 tokens.
- Resolver el uso de servicios de pago antes de distribuir en Europa.
- Barra en el editor de recordatorios y selección de varias notas como contexto.
- Deshacer o recuperar lo eliminado: la app no tiene papelera.
- Organizar más de 30 cambios en una sola petición: hay que pedir el resto después.
- Conservar propuestas si Android cierra el proceso.
- Traducir la interfaz: los textos del asistente están en español.

[Índice](README.md).

## Mind Unload

Desde **Inicio**, toca el icono **Mind Unload** en la cabecera. Escribe o pega texto en el espacio de captura. El indicador de la cabecera confirma el guardado local. Puedes salir y volver al borrador, incluso en modo avión. **Guardar como nota** crea una nota de bloques a partir del texto original. **Borrar borrador** requiere confirmación.

Para probar el flujo con contenido ficticio, escribe «Tengo que comprar comida, llamar al dentista e investigar Kubernetes. Se me ocurrió una app y tengo pendiente decidir qué hacer con un proyecto antiguo».

1. Pulsa **Organizar con IA** y revisa el aviso antes de enviar. Para analizar con Gemini se usa la configuración habitual de **Ajustes → Inteligencia artificial**.
2. En **Organiza tus pensamientos**, abre una categoría y revisa el fragmento original de cada propuesta. **Editar** permite cambiar su título, descripción, tipo, etiquetas, prioridad, duración, fecha y pasos.
3. Ante una posible coincidencia, puedes conservar la entidad existente, añadirle el contenido revisado o crear otro elemento. Las coincidencias locales empiezan desmarcadas.
4. Selecciona qué guardar. **Guardar por separado** crea notas y recordatorios con los servicios habituales. **Guardar en una nota** crea encabezados, listas, casillas y referencias en el editor de bloques. Puedes incluir el original dentro de un bloque plegado.
5. Con un fallo parcial, los elementos pendientes y el original quedan disponibles para revisar o reintentar. También puedes cancelar el análisis o descartar solo las propuestas.

El análisis envía el texto confirmado y la fecha local. Al activar **Incluir títulos y etiquetas pertinentes**, también puede enviar hasta ocho coincidencias según los permisos de notas y tareas. Los cuerpos de otras notas, el historial y las instrucciones personalizadas del asistente quedan fuera de esta petición. Las coincidencias también se comprueban localmente. Google indica que, en sus servicios gratuitos, puede utilizar entradas y salidas para mejorar sus productos y realizar revisión humana. Pide mantener la información personal, confidencial y sensible fuera de esos servicios. Los términos también establecen requisitos de edad, finalidad y distribución por región. [Condiciones adicionales de Gemini API](https://ai.google.dev/gemini-api/terms)

### Decisiones y límites de Mind Unload

- El borrador es un único archivo cifrado en `noBackupFilesDir`, gestionado por el mismo almacén seguro que la IA. La escritura usa un debounce de 350 ms y se completa al salir por la navegación de la pantalla. Las propuestas y un guardado interrumpido vuelven con el borrador.
- El análisis reutiliza `AIService`, el modelo seleccionado, la clave y la gestión de cuotas. Usa JSON Schema y una validación local, sin herramientas de escritura. Cada propuesta debe señalar un fragmento literal. [Salidas estructuradas de Gemini](https://ai.google.dev/gemini-api/docs/structured-output)
- El límite de 32.000 caracteres se aplica al envío a Gemini. La captura local admite texto más largo. El análisis devuelve hasta 30 propuestas por petición.
- Las fechas reconocidas usan expresiones inequívocas en ISO, fechas numéricas con año o «hoy» y «mañana» y sus equivalentes en inglés. Una fecha sin hora se conserva como texto. Un aviso requiere fecha y hora futuras. Las demás expresiones se pueden completar durante la revisión.
- Proyectos, ideas, reflexiones y referencias se guardan como notas. En recordatorios los pasos son texto, y en notas agrupadas son casillas. Prioridad y duración se conservan como texto sugerido. La relación se guarda como bloque de referencia en una nota agrupada. El modo individual de vinculación reutiliza la entidad existente, y **Añadir a existente** agrega el contenido solo tras la confirmación de guardado.
- Room registra el identificador de cada operación junto con su resultado, en la misma transacción de escritura. Ese recibo contiene identificadores técnicos y evita duplicados tras una cancelación, un fallo parcial o un reinicio. El borrador se mantiene fuera de la sincronización. La captura de voz tiene un callback opcional en la pantalla.

### Código de Mind Unload

| Área | Archivos |
| --- | --- |
| Modelo y borrador | `mindunload/MindUnload.kt` |
| Análisis | `mindunload/AnalyzeMindUnloadUseCase.kt`, `MindUnloadDates.kt`, `ai/prompts/MindUnloadPrompt.kt`, `ai/services/AIService.kt` |
| Aplicación | `mindunload/ApplyMindUnload.kt`, `data/repository/NoteRepositoryImpl.kt`, `data/source/MindUnloadReceipt.kt`, `NoteDao.kt`, `NoteDatabase.kt`, `di/AppModule.kt` y el esquema Room `5.json` |
| Android UI | `presentation/ui/mindunload/MindUnloadScreen.kt`, `MindUnloadReview.kt`, `MindUnloadViewModel.kt`, `presentation/navigation/Destination.kt`, `NotesApp.kt`, `presentation/notebook/NotebookScreen.kt`, `presentation/ui/components/CustomTopBar.kt` |
| Pruebas | `MindUnloadAnalysisTest.kt`, `MindUnloadStorageTest.kt`, `MindUnloadUiTest.kt`, `FolderStorageTest.kt` y `NoteStorageTest.kt` |

La funcionalidad usa las dependencias de Compose, Room, Hilt, Kotlin Serialization y Gemini que ya estaban en Clean Mind.
