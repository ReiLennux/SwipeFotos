# Arquitectura de Swipe Fotos

Swipe Fotos es una aplicación Android de una sola actividad que revisa archivos multimedia locales con gestos de deslizamiento. Solo elimina los archivos marcados cuando el usuario confirma en la vista previa. No usa red, cuentas ni servicios en la nube.

## Pantallas y flujo

La máquina de estados vive en `SwipeFotosApp.kt` mediante el enum `Screen`:

```text
SETUP → LOADING → SWIPE → PREVIEW → DELETING → DONE
                      │         │
                      └─────────┴──► SWIPE (deshacer)
                      │
                      └──► EMPTY (sin archivos)
```

- `SETUP`: elegir carpeta con Storage Access Framework o abrir la carpeta Descargas.
- `LOADING`: escanear archivos y restaurar el progreso guardado.
- `SWIPE`: mostrar una tarjeta por archivo; izquierda marca para eliminar, derecha conserva.
- `PREVIEW`: lista de archivos marcados con posibilidad de recuperar cualquiera antes de borrar.
- `DELETING`: barra de progreso mientras se eliminan los archivos confirmados.
- `DONE`: resumen con eliminados, conservados, fallidos y sin revisar.
- `EMPTY`: carpeta sin archivos compatibles.

El estado de UI se concentra en `AppState`: carpeta actual, lista de fotos, decisiones, estado de finalización, progreso de borrado y resultado.

## Acceso a archivos

`PhotoStore.java` encapsula el escaneo y el borrado:

- **Storage Access Framework**: `scan()` recorre el árbol de documentos con `DocumentsContract`, hasta 14 niveles de profundidad, y obtiene URI, nombre y MIME. `deleteDocument()` elimina con `DocumentsContract.deleteDocument()`.
- **Descargas**: `scanDownloads()` consulta `MediaStore` en todos los volúmenes externos, filtrando rutas de `Download` y `Downloads`. `deleteMedia()` usa `ContentResolver.delete()`.
- **Clasificación**: separa imágenes, GIF y vídeos por MIME y extensión; ignora archivos no soportados.
- **Etiqueta de carpeta**: `folderLabel()` obtiene un nombre legible para la cabecera.

Los archivos no se tocan durante el swipe. El borrado definitivo solo se ejecuta en la pantalla de vista previa tras confirmar.

## Carga y reproducción

- `PhotoLoader.kt`: carga miniaturas e imágenes con `ContentResolver`, genera miniaturas de vídeo y decodifica GIF animados.
- `MediaContent.kt`: reproduce vídeos en bucle sin sonido con Media3 ExoPlayer y muestra el contenido según el tipo.
- `SwipeCard.kt`: tarjeta con gesto de arrastre, animación de salida y siguiente archivo visible detrás.
- `Components.kt`: botones, cabecera, barra de progreso, resumen y demás piezas de la interfaz.
- `Theme.kt`: tema Material 3 Expressive.

## Persistencia del progreso

Se usa `SharedPreferences` con el archivo `swipe_fotos`:

- `tree_uri`: URI de la carpeta elegida.
- `downloads`: indica si la sesión actual usa Descargas.
- `decisions`: decisiones serializadas por `ProgressCodec`.
- `finished`: indica si el usuario marcó la revisión como terminada.

`ProgressCodec` guarda una línea por archivo con el formato `<0|1>\t<uri>`, donde `1` significa eliminar y `0` conservar. Al reabrir la app, las decisiones se restauran solo si los URI siguen coincidiendo en orden con el escaneo actual; si la carpeta cambió o se vació, se limpia el progreso.

## Permisos

- La app no declara `INTERNET` ni permisos de cámara, ubicación o contactos.
- Para SAF solicita permiso de lectura/escritura sobre el árbol de documentos elegido.
- Para Descargas solicita permiso de lectura de imágenes y vídeos según la versión de Android (`READ_EXTERNAL_STORAGE` hasta Android 12; `READ_MEDIA_IMAGES`/`READ_MEDIA_VIDEO` desde Android 13; permisos parciales desde Android 14).
- En Android 11 o superior, el borrado de MediaStore usa el diálogo de confirmación del sistema.

## Estructura del código

```text
app/src/main/java/org/reilennux/swipefotos/
├── MainActivity.kt      # Actividad y punto de entrada Compose
├── SwipeFotosApp.kt     # Flujo, pantallas y estado
├── PhotoStore.java      # Escaneo y borrado SAF/MediaStore
├── PhotoLoader.kt       # Carga de miniaturas y medios
├── MediaContent.kt      # Reproductor de vídeo y GIF
├── SwipeCard.kt         # Tarjeta con gesto de swipe
├── Components.kt        # Componentes de interfaz
├── ProgressCodec.java   # Serialización del progreso
└── Theme.kt             # Tema Material 3
```

Pruebas:

- `app/src/test/java/org/reilennux/swipefotos/ProgressCodecTest.java`: codificación y decodificación del progreso.
- `app/src/androidTest/java/org/reilennux/swipefotos/AppContextTest.java`: prueba instrumentada básica del contexto.

## Compilación y pruebas

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
./gradlew :app:assembleDebugAndroidTest
```

La build release usa R8, reducción de recursos y reglas en `app/proguard-rules.pro`. El workflow de GitHub Actions ejecuta pruebas, compila el APK y lo publica como release al crear un tag `v*`.

## Decisiones y límites

- No hay papelera ni copia de seguridad: los archivos confirmados se eliminan directamente.
- El orden de los archivos es por nombre, sin agrupar por fecha ni carpeta.
- Los formatos de vídeo dependen del decodificador del dispositivo.
- No hay persistencia en base de datos ni sincronización entre dispositivos.
