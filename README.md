# Clean Mind

Aplicación Android para escribir, consultar y organizar notas, recordatorios, cuadernos de estudio, proyectos y cuentas. Todo se guarda en el teléfono y funciona sin conexión. De forma opcional se sincroniza con [Clean Mind Web](docs/guia-de-uso.md#sincronizar-con-clean-mind-web), un servidor propio, que también da acceso a tu biblioteca de archivos.

Versión actual: **1.11.0** ([descarga y novedades](https://github.com/ppdev28/CleanMind/releases/latest)). Requiere Android 7.0 o posterior.

La interfaz está construida con Jetpack Compose y Material 3. La arquitectura utiliza MVVM con flujo unidireccional de datos, dos capas y un único módulo Gradle.

## Funciones

- Escribir notas como documentos de [bloques](docs/editor.md): títulos, listas, tareas, plegables, citas, destacados, código, imágenes, enlaces y referencias entre notas, con menús `/` y `@`, arrastre y deshacer/rehacer.
- Dictar texto mediante el reconocimiento de voz de Android y abrir fotografías a pantalla completa.
- Obtener vistas previas automáticas de enlaces y eliminar selecciones de notas o recordatorios.
- Guardar automáticamente mientras escribes, mostrar el estado de guardado y conservar las notas anteriores.
- Con Gemini activado, transformar texto desde el editor con vista previa y confirmación.
- Añadir icono y etiquetas opcionales a las notas.
- Ver en Inicio las tareas de hoy y las últimas notas, y las notas en lista o cuadrícula.
- Navegar con la barra inferior Inicio, Notas, Recordar y Espacios, igual en todas las pestañas, crear cualquier cosa con su botón **+** y buscar en todo desde la cabecera.
- Guardar texto, enlaces, imágenes y archivos desde el menú Compartir de otras apps o al seleccionar texto.
- Actualizar la app desde ella misma con las versiones publicadas en GitHub.
- Leer los archivos de la biblioteca de Clean Mind Web, en lista o cuadrícula con miniaturas, con favoritos, marcadores y notas de lectura.
- Llevar proyectos en tableros y cuentas en hojas de cálculo, también sin conexión, sincronizados con la web.
- Organizar notas en [carpetas](docs/carpetas.md), visibles como filtros y en cada nota.
- Preparar temarios en Estudio, con progreso de repaso y apuntes vinculados.
- Capturar pensamientos al vuelo en Mind Unload (texto o voz, incluso sin conexión) y organizarlos con propuestas de IA del servidor al sincronizar con Clean Mind Web.
- Sincronizar con Clean Mind Web en ambos sentidos, vinculando el teléfono con un QR.
- Crear recordatorios con formulario propio de tarea, fecha y hora y guardado explícito.
- Compartir texto mediante el selector de aplicaciones de Android.
- Asistente opcional de IA (vía Clean Mind Web en modo automático/servidor o con tu clave local de Gemini BYOK): capturar, buscar, resumir, dividir tareas y planificar, con [propuestas que se confirman antes de guardar](docs/ia.md).
- Elegir modo claro, oscuro o del dispositivo, y proteger la app con bloqueo biométrico.
- Arranque monocromo, [superficies Material 3 de contraste suave](docs/glass-ui.md) y transiciones breves entre pantallas, pestañas y herramientas.
- Conservar el tema y restaurar determinados estados de navegación y edición.

Los recordatorios permiten notificaciones configurables, repetición y posposición. Se pueden guardar y compartir TXT/PDF y mantener copias TXT en una carpeta elegida. La app no tiene cuentas de usuario, un servicio de sincronización en la nube, restauración de copias completas ni papelera. El asistente requiere activarlo y usar tu propia clave de API; consulta sus [condiciones y límites](docs/ia.md). Consulta los detalles en la [guía de uso](docs/guia-de-uso.md).

## Documentación

| Documento | Contenido |
| --- | --- |
| [Índice de documentación](docs/README.md) | Recorridos recomendados y fuentes de verdad. |
| [Guía de uso](docs/guia-de-uso.md) | Pantallas, notas, recordatorios, búsqueda, ajustes y errores. |
| [Desarrollo](docs/desarrollo.md) | Preparación del entorno, compilación, dependencias y artefactos. |
| [Arquitectura](docs/arquitectura.md) | Decisión MVVM + UDF, responsabilidades, navegación y estado. |
| [Editor por bloques](docs/editor.md) | Uso, atajos, modelo, migración, recuperación y límites. |
| [Datos y migraciones](docs/datos-y-migraciones.md) | Modelo, Room, DataStore, compatibilidad y almacenamiento. |
| [Asistente de IA](docs/ia.md) | Clave de API, funciones, privacidad, límites y arquitectura. |
| [Pruebas](docs/pruebas.md) | Comandos locales, cobertura real y validación pendiente. |
| [Mantenimiento](docs/mantenimiento.md) | Cómo ampliar la aplicación, publicar versiones y actualizar su documentación. |
| [Historial de versiones](docs/cambios-clean-mind.md) | Qué cambió en cada versión publicada. |

## Preparación rápida

Necesitas Android Studio con soporte para Android Gradle Plugin 9.5.3, Android SDK Platform 37.1 y la JVM 21 configurada para el daemon de Gradle. La configuración completa está en [Desarrollo](docs/desarrollo.md).

```bash
git clone https://github.com/ppdev28/CleanMind.git
cd CleanMind
```

El nombre visible es **Clean Mind**. Se conserva el identificador histórico `com.example.cleannotes` para actualizar las instalaciones existentes sin perder datos.

Abre la carpeta en Android Studio y sincroniza Gradle. Desde la raíz puedes compilar y verificar sin instalar ni abrir la aplicación:

```bash
./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
```

En Windows utiliza `gradlew.bat`. El APK debug se genera en `app/build/outputs/apk/debug/app-debug.apk`.

## Base técnica

| Área | Implementación |
| --- | --- |
| Lenguaje | Kotlin |
| Interfaz | Jetpack Compose y Material 3 |
| Estado | ViewModel, StateFlow y SavedStateHandle |
| Navegación | Navigation 3 y destinos serializables |
| Inyección | Hilt |
| Notas, Estudio, Mind Unload y Outbox | Room sobre SQLite (esquema v7) |
| Proyectos, cuentas e índice de archivos | JSON con escritura atómica (`workspace.json`) |
| Sincronización en segundo plano | WorkManager (`SyncWorker`) |
| Red | `HttpURLConnection` (sync de Clean Mind Web), OkHttp (orquestador central de IA, Gemini BYOK y actualizaciones) y Jsoup (previsualizaciones) |
| Contratos | 8 *golden fixtures* OpenAPI 3.1 en `app/src/test/resources/contracts/` verificadas en pruebas (`ContractParityTest` 8/8) |
| Preferencias y credenciales | Preferences DataStore, `KeystoreSecureStore` (IA) y `KeystoreSyncTokenStore` (token Bearer de sincronización) |
| Pruebas locales | JUnit, kotlinx-coroutines-test, Robolectric, WorkManager Testing y MockWebServer |

Las versiones configuradas están en [libs.versions.toml](gradle/libs.versions.toml). El SDK y las opciones de compilación están en [app/build.gradle.kts](app/build.gradle.kts).

## Estado de verificación

La comprobación local incluye compilación, lint y pruebas JVM/Robolectric; el recuento está en [Pruebas](docs/pruebas.md). Las funciones que dependen del teléfono se han revisado en dispositivos reales, sobre todo un Xiaomi Redmi Note 8 Pro con Android 16; cada revisión indica qué se probó y qué no.

Las imágenes de [ui-preview](docs/ui-preview/) son capturas generadas por las pruebas con datos inventados. Las de [screenshots](screenshots/) son de versiones anteriores y no representan el diseño actual.

La variante debug incluye [seis notas científicas breves](docs/ciencia-breve.md), que se incorporan una sola vez sin sobrescribir contenido. Release no instala muestras.
