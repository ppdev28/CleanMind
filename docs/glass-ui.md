# Superficies y color

La app usa superficies opacas de Material 3, sin transparencias, desenfoque ni degradados decorativos: el contraste del texto no depende de lo que haya detrás. La paleta es la misma que la de Clean Mind Web.

## Paleta

`Color.kt` define los valores y `Theme.kt` los asigna a los roles.

| Uso | Rol | Oscuro | Claro |
| --- | --- | --- | --- |
| Fondo y cabecera | `surface` | `#121316` | `#EEF1F0` |
| Tarjetas y barra inferior | `surfaceContainerLowest` | `#1E2127` | `#F8F9F9` |
| Hojas inferiores | `surfaceContainerLow` | `#252830` | `#E8EBEA` |
| Bordes suaves | `surfaceVariant`, `outlineVariant` | `#2D3037` | `#C9CDCC` |
| Texto principal | `onSurface` | `#ECEEF2` | `#14121A` |
| Texto secundario | `onSurfaceVariant` | `#C6CBD3` | `#3D3A45` |
| Acento: destino activo y botón **+** | `tertiary` | `#6EA8FE` | `#14121A` |

Las etiquetas y contadores usan lila y verde mediante `labelTones()`, y los errores conservan su color semántico. No hay selector de paletas ni temas propios. `AppColorsTest` comprueba los contrastes. Los diálogos nativos de fecha y hora y la splash usan los mismos valores desde XML.

## Contenedores

- `DesignGroup` agrupa filas en un solo bloque con separadores; lo usan Inicio, Espacios y Estudio.
- `DesignNoteCard` es la tarjeta de Notas. Seleccionada, cambia de fondo y de borde sin mover su contenido.
- `AppSurfaces.kt` reúne `appSurface`, para bloques sueltos, y `AppBottomSheet`, por la que pasan todas las hojas inferiores. La hoja pinta su propio contenedor, incluida la separación de navegación del sistema, para que no quede una franja transparente.
- El contenido llega hasta el borde inferior y pasa por detrás de la barra flotante; las listas reservan al final su altura más 16 dp.

La disposición de cabecera y barra está en [Navegación, Inicio y selección](barras-y-editor.md).

Referencias oficiales: [roles de color](https://m3.material.io/styles/color/the-color-system), [barras y desplazamiento](https://developer.android.com/develop/ui/compose/components/app-bars) e [insets de Material 3](https://developer.android.com/develop/ui/compose/system/material-insets).

[Índice de documentación](README.md).
