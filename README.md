<div align="center">

<img src="screenshots/icon.svg" width="96" alt="Icono de Clean Mind">

# Clean Mind

**Notas y recordatorios en una app Android tranquila, local y sin cuentas.**

[![Última versión](https://img.shields.io/github/v/release/ppdev28/CleanMind?label=versi%C3%B3n&color=3E7194)](https://github.com/ppdev28/CleanMind/releases/latest)
![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.3.20-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)

[**Descargar APK**](https://github.com/ppdev28/CleanMind/releases/latest) · [Guía de uso](docs/guia-de-uso.md) · [Documentación](docs/README.md)

</div>

## Capturas

| Inicio | Inicio en oscuro | Editor | Editor en oscuro |
| :---: | :---: | :---: | :---: |
| <img src="screenshots/home-light.png" width="200" alt="Inicio con las notas agrupadas por fecha, en modo claro"> | <img src="screenshots/home-dark.png" width="200" alt="Inicio con las notas agrupadas por fecha, en modo oscuro"> | <img src="screenshots/editor-light.png" width="200" alt="Editor con texto enriquecido, viñetas y casillas, en modo claro"> | <img src="screenshots/editor-dark.png" width="200" alt="Editor con texto enriquecido, viñetas y casillas, en modo oscuro"> |
| **Carpetas** | **Recordatorios** | **Búsqueda** | **Crear** |
| <img src="screenshots/folders-light.png" width="200" alt="Carpetas en cuadrícula con el número de notas de cada una"> | <img src="screenshots/reminders-dark.png" width="200" alt="Recordatorios pendientes agrupados por día"> | <img src="screenshots/search-dark.png" width="200" alt="Resultados de búsqueda en título y contenido"> | <img src="screenshots/create-light.png" width="200" alt="Hoja para crear una nota o un recordatorio"> |

<sub>Capturas de la versión 1.0.0 en un emulador, con contenido de ejemplo.</sub>

## Funciones

### Escribir

- Texto enriquecido: negrita, cursiva, subrayado, tachado, tamaños, alineación, viñetas y numeración.
- Listas de casillas, imágenes y archivos adjuntos, con deshacer y rehacer.
- Dictado mediante el reconocimiento de voz de Android.
- Vistas previas automáticas de los enlaces.
- Guardado automático con el estado siempre a la vista.

### Organizar

- Inicio agrupado por fecha, en agenda o en cuadrícula.
- Carpetas, notas fijadas, filtros y búsqueda en título y contenido.
- Selección múltiple para eliminar, y acciones para compartir, mover o fijar una nota.

### Recordar y compartir

- Recordatorios con fecha, hora, repetición, posposición y notificaciones configurables.
- Exportación a TXT y PDF, y copias TXT en la carpeta que elijas.
- Modo claro, oscuro o el del dispositivo, con Material 3.

## Instalación

1. Descarga el APK de la [última versión](https://github.com/ppdev28/CleanMind/releases/latest) en un dispositivo con **Android 7.0 (API 24) o posterior**.
2. Ábrelo y permite la instalación desde esa fuente cuando Android lo solicite.

La publicación incluye la suma SHA-256 del APK y sus notas indican la huella del certificado de firma.

<details>
<summary><b>«No se ha instalado la app porque hay un conflicto con un paquete»</b></summary>

<br>

Hay otra copia de Clean Mind firmada con una clave distinta, normalmente una instalada desde Android Studio. Puede seguir en el dispositivo aunque hayas borrado el icono, por ejemplo en otro usuario, en un perfil de trabajo o en un espacio clonado.

> **Atención:** desinstalar la app **borra sus notas** y no existe una restauración de copias completas. Exporta antes lo que quieras conservar.

- En **Ajustes → Aplicaciones → Clean Mind**, usa **Desinstalar para todos los usuarios** (el nombre puede variar según el fabricante).
- O, con la depuración USB activada, ejecuta `adb uninstall com.example.cleannotes`.

Después vuelve a instalar el APK.

</details>

## Privacidad y permisos

Las notas se guardan en el dispositivo y se pueden escribir y consultar sin conexión. La app no tiene cuentas ni sincronización propia. Permite la copia de seguridad de Android, que depende de los ajustes del dispositivo.

| Permiso | Para qué se usa |
| --- | --- |
| Internet | Obtener las vistas previas de los enlaces que escribes. |
| Notificaciones | Mostrar los recordatorios. |
| Alarmas exactas | Avisar a la hora elegida. |
| Inicio del dispositivo | Reprogramar los recordatorios tras reiniciar. |

El dictado usa el servicio de reconocimiento de voz instalado en el dispositivo, con sus propias condiciones.

## Tecnología

| Área | Implementación |
| --- | --- |
| Lenguaje | Kotlin, corrutinas y Flow |
| Interfaz | Jetpack Compose y Material 3 |
| Arquitectura | MVVM con flujo unidireccional de datos |
| Estado | ViewModel, StateFlow y SavedStateHandle |
| Navegación | Navigation 3 con destinos serializables |
| Inyección de dependencias | Hilt |
| Persistencia | Room y Preferences DataStore |
| Pruebas | JUnit, kotlinx-coroutines-test, Compose UI Test y Robolectric |

Las versiones están centralizadas en [libs.versions.toml](gradle/libs.versions.toml).

## Arquitectura

La app tiene dos capas en un único módulo Gradle. La interfaz envía acciones a los ViewModels, que exponen el estado y acceden a los datos a través de repositorios.

```mermaid
flowchart LR
    UI[Pantallas Compose] -->|acciones| VM[ViewModels]
    VM -->|estado| UI
    VM --> Repo[Repositorios]
    Repo --> Room[(Room)]
    Repo --> DS[(DataStore)]
```

```text
app/src/main/java/com/example/cleannotes/
├── model/          # Modelos de notas, carpetas y recordatorios
├── data/           # Room, DataStore, recordatorios, adjuntos y exportación
├── di/             # Módulos de Hilt
└── presentation/   # Navegación, ViewModels y pantallas Compose
```

La decisión y las responsabilidades de cada pieza se explican en [Arquitectura](docs/arquitectura.md).

## Desarrollo

**Requisitos:** Android Studio compatible con Android Gradle Plugin 9.1.0, Android SDK 36 y JDK 21 para el daemon de Gradle.

```bash
git clone https://github.com/ppdev28/CleanMind.git
cd CleanMind
./gradlew :app:assembleDebug
```

En Windows utiliza `gradlew.bat`. El APK se genera en `app/build/outputs/apk/debug/`. La variante debug incluye unas [notas de ejemplo](docs/ciencia-breve.md); la versión publicada no instala ninguna.

### Verificación

```bash
./gradlew :app:lintDebug :app:testDebugUnitTest
```

Las pruebas locales cubren ViewModels, almacenamiento y migraciones, editor, recordatorios e interfaz. El detalle y sus límites están en [Pruebas](docs/pruebas.md).

La variante release usa R8 y no tiene la firma configurada en el repositorio: firma el APK antes de distribuirlo. Consulta [Desarrollo](docs/desarrollo.md).

## Documentación

| Documento | Contenido |
| --- | --- |
| [Guía de uso](docs/guia-de-uso.md) | Pantallas, notas, recordatorios, búsqueda, ajustes y errores. |
| [Desarrollo](docs/desarrollo.md) | Entorno, compilación, dependencias y artefactos. |
| [Arquitectura](docs/arquitectura.md) | Decisiones, responsabilidades, navegación y estado. |
| [Datos y migraciones](docs/datos-y-migraciones.md) | Modelo, Room, DataStore y compatibilidad. |
| [Pruebas](docs/pruebas.md) | Comandos, cobertura y validación pendiente. |
| [Mantenimiento](docs/mantenimiento.md) | Cómo ampliar la app y mantener la documentación. |
| [Índice completo](docs/README.md) | Historial de diseño y resto de documentos. |

El identificador de la aplicación sigue siendo `com.example.cleannotes`, para que las actualizaciones conserven los datos instalados.
