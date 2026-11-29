# Asistente de IA con Gemini

Barra de comandos que entiende el contexto de la pantalla, consulta notas y tareas y **propone** cambios. Nada se escribe hasta que la persona lo confirma. Con la IA desactivada (valor inicial) la aplicación no muestra rastro de ella.

> **Antes de distribuir la app.** Las [condiciones de la API de Gemini](https://ai.google.dev/gemini-api/terms) (23 de marzo de 2026) dicen que solo se pueden usar servicios de pago al ofrecer una aplicación a usuarios del Espacio Económico Europeo, Suiza o Reino Unido. También limitan el uso a mayores de 18 años y a fines profesionales o de desarrollo. La cuota gratuita sirve para desarrollar y probar; publicar en España con ella no cumple esas condiciones.

## Configurar la clave

1. Crea una clave en [Google AI Studio](https://aistudio.google.com/apikey). Usa un proyecto **sin facturación** para que solo pueda consumir cuota gratuita; la app no activa ni gestiona la facturación.
2. En Clean Mind abre **Ajustes → Inteligencia artificial**.
3. Pega la clave, pulsa **Guardar clave** y **Comprobar conexión**. La comprobación consulta el modelo y no consume tokens.
4. Activa **Activar la IA** y los permisos **Acceso a notas** y **Acceso a tareas** que quieras conceder.

La clave se cifra con AES-256-GCM y una clave de Android Keystore, en `noBackupFilesDir` (fuera de copias de seguridad y traspasos). No forma parte del APK ni del repositorio y viaja en la cabecera `x-goog-api-key`, nunca en la URL. No hay backend.

## Uso

La barra aparece sobre la navegación inferior en Inicio, Notas, Recordar y Buscar. En el editor de notas está en **Más opciones → Asistente**. El editor de recordatorios no la incluye.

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

Cada propuesta se puede marcar, editar o descartar. **Confirmar selección** y **Confirmar todo** aplican los cambios uno a uno; solo aparece «Hecho» cuando se ha guardado. Una propuesta se aplica como máximo una vez, los posibles duplicados llegan sin marcar y una petición nueva reemplaza las propuestas pendientes. Cerrar el panel cancela la generación.

## Acciones dentro del editor

**Acciones de IA** transforma la selección, un bloque o la nota completa: resumir, mejorar, simplificar, corregir ortografía, extraer tareas, convertir en checklist, organizar, dividir en pasos y sugerir título o etiquetas. Es una petición sin herramientas ni historial que envía **solo** el texto elegido, hasta 12.000 caracteres y 150 bloques. El resultado se previsualiza y solo se aplica al confirmarlo. Requiere **Acceso a notas**. Ver [Editor por bloques](editor.md#acciones-de-ia).

## Correspondencia con las entidades de la app

| Concepto | En Clean Mind |
| --- | --- |
| Nota, idea, pensamiento, lista | Nota, con bloques de tarea si es una lista |
| Tarea y recordatorio | Recordatorio, con fecha de aviso opcional |
| Subtareas | Casillas de una nota |
| Categorías y etiquetas | Carpetas; las etiquetas de nota solo se editan y sugieren en el editor |
| Prioridad, duración, dependencias | No se guardan; se comentan en la respuesta. Se puede proponer fijar una nota |

No se ha cambiado el esquema de Room ni se han añadido entidades.

## Herramientas

Lectura (se ejecutan solas, dentro de los permisos): `search_notes`, `list_notes`, `get_note`, `find_duplicates`, `list_folders`, `list_tasks`, `get_daily_context`.

Escritura (solo crean propuestas): `create_note`, `update_note` (título, subtítulo o añadir al final), `create_task`, `update_task`, `complete_task`, `add_subtasks`, `move_note_to_folder`, `set_pinned`.

Gemini no recibe las longitudes máximas de texto ni los límites de lista superiores a 40 elementos: se explican en la descripción y se comprueban al recibir la respuesta. Con un límite de 300 elementos, la API rechazaba las acciones del editor con un error 400 («too many states for serving»).

No existe ninguna herramienta de borrado. Cada una declara un esquema JSON, valida los argumentos y comprueba permisos; `ActionExecutor` vuelve a comprobarlos al guardar. La búsqueda usa la misma regla que la pantalla Buscar (`Note.matches`).

## Qué se envía

Solo al pedir algo: la petición, fecha y zona horaria, idioma del dispositivo, pantalla, permisos y, según estos, la nota abierta (hasta 8.000 caracteres; 24.000 al resumirla), hasta 20 nombres de carpeta, las 8 tareas pendientes más próximas, los últimos 4 intercambios y lo que devuelvan las herramientas. No se envía el contenido de imágenes ni adjuntos; sus nombres forman parte del texto de la nota. La app no registra peticiones ni respuestas en logs. Se usa `generateContent`, que no guarda la conversación en el servidor como estado; la retención de Google se rige por sus condiciones.

Según esas condiciones, en el EEE, Suiza y Reino Unido las reglas de datos del servicio de pago se aplican también a la cuota gratuita. En otras regiones los datos gratuitos pueden usarse para mejorar productos y ser revisados por personas.

### Inyección de instrucciones

El texto de las notas viaja como valores JSON marcados como datos no confiables, nunca en el mensaje de sistema. La defensa efectiva no depende de que el modelo obedezca: solo puede llamar a herramientas declaradas, no puede borrar, no puede abrir direcciones y todo cambio requiere confirmación. Las respuestas se muestran como texto plano. Un modelo engañado aún podría redactar una respuesta incorrecta o una propuesta no deseada, que hay que revisar.

## Cuotas, errores y consumo

| Control | Valor inicial | Configurable |
| --- | --- | --- |
| Peticiones por minuto | 8 | 1–30 |
| Peticiones por día | 100 | 1–1.000 |
| Tokens por día | 100.000 | 1.000–2.000.000 |
| Tokens por respuesta | 4.096 | 512–8.192 |
| Llamadas al modelo por petición | 4 | No |
| Llamadas a herramientas por petición | 16 | No |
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
ai/tools         esquemas, permisos y herramientas de notas, tareas y carpetas
ai/prompts       SystemPrompt (se le añaden las instrucciones de Ajustes)
ai/data          almacenamiento cifrado y ajustes en DataStore
presentation/ui/ai  barra, panel, respuesta, previsualización y ajustes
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

- Validar respuestas reales de Gemini con una clave: calidad, llamadas a herramientas, salidas estructuradas y cifras de cuota.
- Resolver el uso de servicios de pago antes de distribuir en Europa.
- Barra en el editor de recordatorios y selección de varias notas como contexto.
- Reemplazar texto desde el asistente general (solo añade); el reemplazo con vista previa está en las acciones del editor.
- Conservar propuestas si Android cierra el proceso.
- Traducir la interfaz: los textos del asistente están en español.

[Índice](README.md).
