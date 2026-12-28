# Documentación de Clean Mind

Esta documentación describe la versión 1.11.0 del repositorio. Está escrita en español y distingue las funciones disponibles de las comprobaciones pendientes.

## Para usar la aplicación

Empieza por la [guía de uso](guia-de-uso.md). Explica las notas, los recordatorios, Espacios (Archivos, Proyectos, Cuentas y Estudio), la sincronización y las actualizaciones.

## Para desarrollar

1. Prepara el entorno con [Desarrollo](desarrollo.md).
2. Lee la separación de responsabilidades en [Arquitectura](arquitectura.md).
3. Consulta [Datos y migraciones](datos-y-migraciones.md) antes de modificar almacenamiento.
4. Ejecuta las comprobaciones de [Pruebas](pruebas.md).
5. Sigue [Mantenimiento](mantenimiento.md) al ampliar funcionalidades.

## Por temas

| Documento | Contenido |
| --- | --- |
| [Editor por bloques](editor.md) | Pantalla de edición, modelo, migración, recuperación y límites. |
| [Asistente de IA](ia.md) | Gemini: qué datos se envían, permisos y arquitectura. Léelo antes de cambiar `ai/`. |
| [Carpetas](carpetas.md) | Organización de notas y persistencia. |
| [Navegación, Inicio y selección](barras-y-editor.md) | Cabecera, barra inferior y selección múltiple. |
| [Superficies y color](glass-ui.md) | Paleta, contenedores y hojas inferiores. |
| [Movimiento y arranque](movimiento.md) | Transiciones y splash. |
| [Ciencia breve](ciencia-breve.md) | Notas de muestra de la variante debug. |

## Historial

[Historial de versiones](cambios-clean-mind.md) resume cada versión publicada. [UI de Figma](figma-ui.md) y [To Dos · 28 de noviembre](to-dos-28-noviembre.md) conservan decisiones de noviembre de 2026 y no describen la interfaz actual.

## Fuentes de verdad

| Información | Fuente |
| --- | --- |
| Versiones de librerías y plugins | [Catálogo de versiones](../gradle/libs.versions.toml). |
| SDK, identificador, versión y configuración del módulo | [Configuración de app](../app/build.gradle.kts). |
| JVM del daemon | [Criterios de JVM](../gradle/gradle-daemon-jvm.properties). |
| Comportamiento de pantalla | [Código de presentación](../app/src/main/java/com/example/cleannotes/presentation/). |
| Esquema actual | [Esquema Room 6](../app/schemas/com.example.cleannotes.data.source.NoteDatabase/6.json). |
| Reglas de transición entre esquemas | [NoteDatabase](../app/src/main/java/com/example/cleannotes/data/source/NoteDatabase.kt). |
| Comportamientos comprobados | [Pruebas locales](../app/src/test/java/com/example/cleannotes/). |

Los valores de versión son los configurados en este proyecto; no implican que cada dependencia sea la última publicada. Si cambian las fuentes, actualiza los documentos afectados.

[Volver al proyecto](../README.md).
