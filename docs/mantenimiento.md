# Mantenimiento y ampliación

## Orientación

Conserva la separación entre estado, representación y almacenamiento. Antes de añadir una abstracción o dependencia, identifica el problema que resuelve en esta aplicación.

Los cambios de comportamiento deben quedar reflejados en las pruebas pertinentes y en la documentación. Los archivos generados por Gradle y KSP no se editan manualmente.

## Añadir una funcionalidad

| Cambio | Lugares a revisar |
| --- | --- |
| Un dato nuevo en una nota | `model/Note`, `NoteEntity`, mapeos, Room, migración, repositorio, UI y pruebas de almacenamiento. |
| Una regla de edición | `EditNoteUiState`, `EditNoteViewModel`, eventos, pantalla y pruebas del editor. |
| Una nueva preferencia | Contrato y repositorio de preferencias, modelo, `SettingsViewModel`, UI y prueba de persistencia. |
| Un destino independiente | `Destination`, enlaces de `NotesApp`, pantalla y prueba de serialización. |
| Una pestaña o sección de Espacios | `NotesTab`, `NotebookScreen`, `NotebookBottomBar`, `Space` y las opciones de `NoteCreationSheet`. |
| Un dato de proyectos, hojas o archivos | `workspace/`, su intercambio con la web y `WorkspaceTest`. |
| Colores o tipografía | `presentation/ui/theme/` y revisión de contraste y tamaños. |
| Texto visible | `strings.xml` o la propia pantalla, según dónde esté, y la guía de uso si afecta al recorrido. |

## Pantallas y estado

Las pantallas reciben `UiState` y callbacks; no deben construir bases de datos ni consultar preferencias directamente. Coloca la obtención de ViewModels y la conexión de navegación en el nivel de rutas.

Mantén en Compose el estado puramente visual y pequeño, como un menú abierto. Conserva en un ViewModel las decisiones que dependen de datos o deben probarse de forma independiente. Usa `SavedStateHandle` para los datos de restauración adecuados y Room o DataStore para persistencia permanente.

No pases contenido completo de notas por navegación ni guardes callbacks de Activity o pantalla en ViewModels. Conserva la representación de la finalización del editor como estado observable.

## Cambios de almacenamiento

Sigue el procedimiento de [Datos y migraciones](datos-y-migraciones.md). Conserva identificadores al editar y mantén las migraciones ya soportadas.

Si sincronizas un dato nuevo, define antes las reglas de identidad, conflictos, borrado y funcionamiento sin conexión, y comprueba qué ocurre con un servidor antiguo. Si amplías la exportación, decide qué datos incluye y cómo se valida una importación. Estos flujos pueden justificar casos de uso de dominio cuando su lógica sea compleja o compartida.

## Actualizar dependencias

1. Modifica el catálogo de versiones.
2. Revisa la compatibilidad entre Kotlin, AGP, Gradle, Compose, KSP y Hilt para el cambio concreto.
3. Sincroniza y ejecuta las comprobaciones locales de [Pruebas](pruebas.md).
4. Revisa las migraciones y los esquemas si cambia Room o el modelo persistido.
5. Actualiza [Desarrollo](desarrollo.md) si cambian SDK, JVM o tareas.

Los avisos de nuevas versiones no implican por sí solos que la app tenga un fallo. Evalúa la actualización de acuerdo con los cambios necesarios y su compatibilidad.

## Mantener la documentación

| Si cambia… | Actualiza… |
| --- | --- |
| Función disponible o límite de producto | [README principal](../README.md) y [Guía de uso](guia-de-uso.md). |
| Preparación o distribución | [Desarrollo](desarrollo.md). |
| Capas, navegación o ámbito de estado | [Arquitectura](arquitectura.md). |
| Modelo, esquema o preferencias | [Datos y migraciones](datos-y-migraciones.md). |
| Casos de prueba o informes | [Pruebas](pruebas.md). |
| Versión publicada | [Historial de versiones](cambios-clean-mind.md). |

Los enlaces del repositorio deben ser relativos. No incluyas rutas personales del SDK, credenciales ni instrucciones que dependan del equipo de una persona. No declares verificada una función en dispositivo si solo se ha comprobado con pruebas JVM o lectura de código.

Las pruebas de interfaz generan capturas con datos inventados en `/tmp/cleanmind-ui-*.png`; una selección se guarda en `docs/ui-preview/`. Las de `screenshots/` son de versiones anteriores. No incluyas notas personales en ninguna.

## Publicar una versión

1. Comprueba pruebas y lint, y prueba en un teléfono lo que dependa de él.
2. Sube `versionCode` y `versionName` en una rama `release/X.Y.Z`.
3. Lanza [android-build-manual.yml](../.github/workflows/android-build-manual.yml) sobre esa rama con la variante release y descarga el APK sin firmar.
4. Alinéalo con `zipalign -P 16 4` y fírmalo con `apksigner`, siempre con la clave de las versiones anteriores. La clave y su contraseña no están en el repositorio.
5. Comprueba el certificado, el `versionCode` y el SHA-256.
6. Fusiona en `master` y `develop`, etiqueta `vX.Y.Z` y crea la release en GitHub con el APK firmado y su `.sha256`.

Las instalaciones desde la 1.9.0 se actualizan solas a partir de esa release. Para que la encuentren tiene que ser la última, con etiqueta `vX.Y.Z`, `versionCode` mayor y el `.apk` adjunto. Consulta [Arquitectura](arquitectura.md#contenido-compartido-y-actualizaciones).

Las tareas `connected…AndroidTest` de Gradle desinstalan la app al terminar y borran sus notas: ejecútalas solo en un emulador. Para probar en un teléfono con la app instalada, usa temporalmente otro `applicationIdSuffix`.

No hay un archivo `LICENSE` en el repositorio; la documentación no asigna una licencia.

La colección de ciencia está en `design/content/science-notes.json`. Solo debug la incorpora una vez; release usa un inicializador vacío. Mantén la importación aditiva y sus pruebas de idempotencia antes de cambiar los ejemplos. Consulta [Ciencia breve](ciencia-breve.md).

[Índice de documentación](README.md).
