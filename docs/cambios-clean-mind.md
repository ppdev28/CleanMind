# Historial de versiones

Resumen de las versiones publicadas. El detalle está en las [releases de GitHub](https://github.com/ppdev28/CleanMind/releases).

| Versión | Fecha | Cambios principales |
| --- | --- | --- |
| 1.13.1 | 31 dic 2026 | Modal de repetición y opciones de aviso rediseñado para mayor facilidad y accesibilidad: accesos directos de un toque (`No se repite`, `Todos los días`, `Cada semana`, `Cada mes`, `Personalizar…`), selector personalizado con botones táctiles de 48 dp, atajos numéricos, resumen vivo para TalkBack, posposición en un toque y filas completas para sonido/vibración/prioridad. |
| 1.13.0 | 31 dic 2026 | Nuevo diseño de la pantalla de Inicio con cabecera directa (sincronización, IA y ajustes), 8 notas recientes con punto en fijadas, botón `+ Añadir` en Tareas de hoy y barra flotante de búsqueda, captura rápida y dictado en Mind Unload; barra inferior fija unificada con iconos rellenos al seleccionar (`Inicio`, `Unload`, `Notas`, `Recordar`, `Espacios`) e iconos de IA/nube coherentes en toda la app; pantalla de Ajustes clásica sin cards; fondo negro AMOLED puro (`#000000`) en modo oscuro. |
| 1.12.0 | 30 dic 2026 | Integración del AI Orchestrator central (`/api/sync/ai/*`) con modos `AUTO`, `CENTRAL_ONLY` y `LOCAL_BYOK` y fallback BYOK controlado; migración de Mind Unload a Room v7 (`MIGRATION_6_7`) con respaldo verificado por SHA-256, cola offline persistente (`sync_outbox`), sincronización en segundo plano con `WorkManager` (`SyncWorker`) y token Bearer cifrado en Android Keystore (`SyncTokenStore`); paridad de contratos OpenAPI 3.1 verificada en las 8 *golden fixtures* compartidas con la web. |
| 1.11.0 | 28 dic 2026 | Mind Unload: captura rápida, inbox cronológico y propuestas de organización con IA sincronizadas con la web. |
| 1.10.0 | 26 dic 2026 | Documentos pasa a llamarse Archivos, con cuadrícula, miniaturas y selección múltiple. Carpeta visible en cada nota. La selección ya no mueve el contenido. Iconos redondeados en la barra inferior. |
| 1.9.0 | 26 dic 2026 | Guardar desde otras aplicaciones. Actualizaciones desde la propia app. Cabecera con lupa y un único menú. |
| 1.8.0 | 25 dic 2026 | Espacios: archivos de la web, proyectos y cuentas. Búsqueda en todo. Paleta igual que la de la web. |
| 1.7.0 | 19 dic 2026 | La misma fila inferior, con el **+**, en todas las pestañas. |
| 1.6.0 | 18 dic 2026 | Estudio con menos toques y mejor lectura con TalkBack. |
| 1.5.0 | 18 dic 2026 | Inicio reorganizado: fecha, tareas de hoy y notas recientes. |
| 1.4.1 | 17 dic 2026 | Dependencias y herramientas de compilación actualizadas. |
| 1.4.0 | 17 dic 2026 | Subir archivos a la web desde el teléfono. |
| 1.3.0 | 15 dic 2026 | Inicio con las tareas del día, paleta nueva y estado de sincronización. |
| 1.2.1 | 8 dic 2026 | Editor más despejado, visor de PDF integrado y plazo del bloqueo biométrico. |
| 1.2.0 | 6 dic 2026 | Estudio y vinculación por QR. |
| 1.1.1 | 4 dic 2026 | Ajustes de color en tarjetas y navegación. |
| 1.1.0 | 3 dic 2026 | Editor por bloques, asistente de Gemini, sincronización con Clean Mind Web y bloqueo biométrico. |
| 1.0.0 | 28 nov 2026 | Primera versión publicada. |

## Antes de la primera versión

Los apartados siguientes son históricos: describen revisiones de noviembre de 2026 y no la interfaz actual.

### Revisión del 24 de noviembre

Revisión del 24 de noviembre de 2026, rama `feat/figma-complete-ui`.

| Petición | Resultado |
| --- | --- |
| Nombre | Clean Mind en launcher, cabeceras, información, temas y documentación. Lectura compatible con documentos anteriores. |
| Agenda | Separadores con fecha completa y notas del mismo día debajo; sin círculos ni etiquetas laterales de día. |
| Formato | Código Kotlin, Gradle, XML y configuración formateados según CustomTopBar; estilo compartido y script reproducible. |
| Archivos sin versionar | Originales del logo y SVG históricos en `design/`, licencias, scripts y criterios portables de JVM incorporados. Cachés y estado local del IDE ignorados. |
| Iconos | Material Symbols Outlined, peso 500, grade 0, óptica 24 y sin relleno; vectores locales en toda la UI. |
| Crear | Hoja Material 3 con dos filas grandes, descripción, iconos y cierre. |
| Recordatorios | Formulario propio con tarea, fecha/hora y detalle; guardado explícito y confirmación al descartar. Lista de pendientes con casilla y posposición, separada de la agenda. |

### Compatibilidad

Se conserva `com.example.cleannotes` como identificador y namespace, además de la base y las rutas existentes. Renombrarlos instalaría otra app o exigiría trasladar datos. El prefijo histórico del documento permanece únicamente en el lector y su prueba de compatibilidad. En aquella revisión, la URL GitHub y las capturas de `screenshots/` eran históricas.

### Verificación

Compilación debug y release, lint de ambas variantes, 68 pruebas locales y dos instrumentadas sin fallos ni omisiones. El formateador de Android Studio valida 101 archivos. Las capturas de [ui-preview](ui-preview/) usan datos sintéticos de Robolectric.

En Xiaomi se probaron los flujos principales, una notificación con la app en segundo plano y la generación/compartición de texto y PDF. Se eliminaron los datos de prueba y se verificó que los registros originales permanecen idénticos. Consulta [Pruebas](pruebas.md) para los resultados y los casos aún pendientes.

### Mantener el estilo

Las instrucciones de formato están en [Desarrollo](desarrollo.md#formato-compartido). Los iconos proceden de la fuente oficial de Google; [design](../design/README.md) conserva procedencia, ejes, huella y generador. Las licencias de Inter y Material Symbols están en `app/src/main/assets/licenses/`.

Las ampliaciones posteriores de carpetas, arranque y transiciones se documentan en [Carpetas](carpetas.md) y [Movimiento](movimiento.md).

La revisión de cristal, cuadrícula y colección científica está en [Superficies y color](glass-ui.md) y [Ciencia breve](ciencia-breve.md). Tras recuperar ADB se verificó también la actualización en el realme, el cristal acelerado, las notas científicas, imágenes, avisos y exportación SAF; se corrigieron la accesibilidad del cuerpo nativo del editor y la lectura de los botones al ampliar el texto del sistema.

### Material 3 · 25 de noviembre

Se adopta la alternativa Material 3 solicitada para sustituir el cristal anterior. Fondo negro uniforme en oscuro, texto más contrastado, contenedores tonales, cabecera transparente con desplazamiento y protección del reloj, hojas inferiores continuas hasta el área de navegación y fecha de agenda de 16 sp en seminegrita. Haze deja de ser una dependencia. Compilación y lint de ambas variantes y 69 pruebas locales correctas; revisión visual en realme con tema claro y oscuro.


### 26 de noviembre · Nota «To Dos»

Los seis puntos se implementaron por orden numérico y con commits por funcionalidad: retirada de pantallas/recursos sin uso; navegación y creación mediante FAB; búsqueda enfocada al pulsar dos veces la lupa; fuente Markdown con vista previa y exportación compatible; herramientas de formato visibles y panel único; cuadrícula de Inicio con alternativa de agenda. Se conservan las fechas de creación, la privacidad de las tarjetas y el scroll de cabecera hasta el inicio. La revisión termina con 80 pruebas locales, compilaciones debug/release y lint correctos. No se actualizó el realme al perderse la conexión ADB después de leer la nota.


### Corrección posterior: editor y acciones flotantes

Se restaura el editor normal anterior, manteniendo lectura de notas guardadas en Markdown sin reescribirlas al abrir. El FAB despliega sus seis acciones encima del mismo botón, con cierre desde × o Volver. La cuadrícula de Home baja su celda mínima de 156 a 128 dp para mostrar dos columnas en el realme de 360 dp; conserva el modo agenda de una columna. Las pruebas locales quedan en 79 casos y pasan las compilaciones debug/release y lint de ambas variantes.


### Menú moderno, eliminación de casillas y FAB radial

El editor normal conserva de nuevo la barra visible y el panel único de formato, sin volver al editor de sintaxis. Cada casilla se puede eliminar desde su × y recuperar desde Deshacer. El FAB presenta sus seis acciones en dos arcos radiales concéntricos, con animación y controles sin solapamiento a 320 dp. Se mantienen la cuadrícula de Inicio y los cambios anteriores de compatibilidad de documentos.

[Índice de documentación](README.md).
