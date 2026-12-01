# Clean Mind

**Notas y recordatorios para Android, disponibles sin conexión.** Escribe en un editor por bloques, organiza tus ideas y consulta o edita tus notas desde el navegador con [Clean Mind Web](https://github.com/ppdev28/cleanmindweb).

[Guía de uso](docs/guia-de-uso.md) · [Sincronización web](#sincronización-con-clean-mind-web) · [Compilar el proyecto](#compilar-el-proyecto)

## Capturas

| Inicio | Editor por bloques | Recordatorios | Sincronización web |
| :---: | :---: | :---: | :---: |
| [<img src="screenshots/web-sync/inicio.png" width="200" alt="Inicio de Clean Mind con notas de ejemplo agrupadas por fecha">](screenshots/web-sync/inicio.png) | [<img src="screenshots/web-sync/editor.png" width="200" alt="Editor por bloques con encabezados, texto y lista de tareas">](screenshots/web-sync/editor.png) | [<img src="screenshots/web-sync/recordatorios.png" width="200" alt="Recordatorios pendientes agrupados por fecha">](screenshots/web-sync/recordatorios.png) | [<img src="screenshots/web-sync/sincronizacion.png" width="200" alt="Ajustes de sincronización con campos de servidor y código de vinculación">](screenshots/web-sync/sincronizacion.png) |

*Capturas de la app en un emulador Android con datos de ejemplo. Pulsa una imagen para verla a tamaño completo.*

## Qué puedes hacer

- **Escribir y editar.** El editor guarda automáticamente y admite encabezados, listas, casillas, imágenes, código y referencias entre notas. Usa `/` para insertar bloques y `@` para enlazar notas. [Editor por bloques](docs/editor.md).
- **Organizar y encontrar notas.** Alterna entre cuadrícula y agenda, agrupa notas en carpetas, usa etiquetas y busca por título o contenido. [Carpetas](docs/carpetas.md).
- **Programar recordatorios.** Añade fecha y hora, repetición y posposición. También puedes marcar una tarea como completada. [Recordatorios](docs/guia-de-uso.md#crear-un-recordatorio).
- **Compartir y exportar.** Exporta notas en TXT o PDF y guarda copias TXT automáticas en una carpeta elegida. [Compartir](docs/guia-de-uso.md#compartir).
- **Usar Gemini de forma opcional.** Consulta tus notas, planifica tareas o revisa un texto con tu propia clave. La app muestra las propuestas antes de aplicarlas. [Asistente de IA](docs/ia.md).

## Sincronización con Clean Mind Web

Android conserva una copia local en Room. Al vincular un servidor, los cambios de notas y recordatorios viajan en ambos sentidos por Wi‑Fi local o Tailscale.

1. En Clean Mind Web, abre **Ajustes → Dispositivos y sincronización → Vincular dispositivo** para obtener un código temporal.
2. En Android, abre **Ajustes → Sincronización web** y escribe la dirección de tu servidor. Puedes poner una segunda dirección en otra línea para alternar entre Wi‑Fi y Tailscale.
3. Introduce el código y pulsa **Vincular**. Usa **Sincronizar** para pedir otro intercambio manualmente.

Si ambos lados editan la misma nota, el servidor conserva una copia del conflicto. La sincronización se activa por dispositivo y, en segundo plano, su frecuencia depende de Android. [Guía de vinculación](docs/guia-de-uso.md#sincronizar-con-clean-mind-web) · [Configurar el servidor](https://github.com/ppdev28/cleanmindweb#readme).

## Compilar el proyecto

Necesitas **Android SDK 36**, **JDK 21** y una versión de Android Studio compatible con **AGP 9.1.0**. La app admite Android 7.0 (API 24) o posterior.

```bash
git clone --branch feature/web-sync https://github.com/ppdev28/CleanMind.git
cd CleanMind
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

El APK de desarrollo se genera en `app/build/outputs/apk/debug/app-debug.apk`. En Windows usa `gradlew.bat`. La compilación de desarrollo incluye [seis notas de muestra](docs/ciencia-breve.md) para explorar el editor.

La integración se comprobó con una prueba de ida y vuelta entre el emulador y un servidor temporal en LAN, incluida la propagación de un borrado. [Entorno y compilación](docs/desarrollo.md) · [Pruebas](docs/pruebas.md).

## Arquitectura y documentación

Clean Mind utiliza Kotlin, Jetpack Compose y Material 3. El proyecto tiene un módulo Gradle y aplica MVVM con flujo de datos unidireccional. Room almacena notas y recordatorios, DataStore guarda las preferencias y Hilt conecta las dependencias.

| Documento | Contenido |
| --- | --- |
| [Guía de uso](docs/guia-de-uso.md) | Pantallas, edición, recordatorios, ajustes y sincronización. |
| [Arquitectura](docs/arquitectura.md) | Capas, navegación y gestión del estado. |
| [Datos y migraciones](docs/datos-y-migraciones.md) | Modelo de datos, almacenamiento y compatibilidad. |
| [Mantenimiento](docs/mantenimiento.md) | Cambios, convenciones y actualización de documentación. |
| [Índice de documentación](docs/README.md) | Referencias de diseño, historial y guías técnicas. |
