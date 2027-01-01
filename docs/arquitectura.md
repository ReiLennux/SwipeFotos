# 🏗️ Arquitectura de Swipe Fotos

<div align="center">

[![Android](https://img.shields.io/badge/Android-9%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack_Compose-Material_3-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Media3](https://img.shields.io/badge/Media3-ExoPlayer-3DDC84?style=flat-square)](https://developer.android.com/media/media3/exoplayer)

</div>

Swipe Fotos es una aplicación Android de una sola actividad que revisa archivos multimedia locales con gestos de deslizamiento. Solo elimina los archivos marcados cuando el usuario confirma en la vista previa. No usa red, cuentas ni servicios en la nube.

## 🧭 Pantallas y flujo

La máquina de estados vive en `SwipeFotosApp.kt` mediante el enum `Screen`:

```mermaid
stateDiagram-v2
    [*] --> SETUP
    SETUP --> LOADING: elegir carpeta o Descargas
    LOADING --> SWIPE: archivos encontrados
    LOADING --> EMPTY: sin archivos compatibles
    SWIPE --> SWIPE: deslizar izquierda/derecha
    SWIPE --> PREVIEW: Terminar
    PREVIEW --> SWIPE: Volver a revisar
    PREVIEW --> DELETING: Eliminar
    DELETING --> DONE
    DONE --> SETUP: revisar otra carpeta
```

| Estado | Descripción |
| --- | --- |
| `SETUP` | Elegir carpeta con Storage Access Framework o abrir la carpeta Descargas |
| `LOADING` | Escanear archivos y restaurar el progreso guardado |
| `SWIPE` | Mostrar una tarjeta por archivo; izquierda marca para eliminar, derecha conserva |
| `PREVIEW` | Lista de archivos marcados con posibilidad de recuperar cualquiera antes de borrar |
| `DELETING` | Barra de progreso mientras se eliminan los archivos confirmados |
| `DONE` | Resumen con eliminados, conservados, fallidos y sin revisar |
| `EMPTY` | Carpeta sin archivos compatibles |

El estado de UI se concentra en `AppState`: carpeta actual, lista de fotos, decisiones, estado de finalización, progreso de borrado y resultado.

## 📂 Acceso a archivos

`PhotoStore.java` encapsula el escaneo y el borrado:

| Origen | Escaneo | Borrado | Observaciones |
| --- | --- | --- | --- |
| Storage Access Framework | `scan()` recorre el árbol con `DocumentsContract` hasta 14 niveles | `deleteDocument()` con `DocumentsContract` | El usuario elige la carpeta y concede lectura/escritura |
| Descargas (`Download`/`Downloads`) | `scanDownloads()` consulta `MediaStore` en todos los volúmenes externos | `deleteMedia()` con `ContentResolver.delete()` | Desde Android 11 el sistema muestra su propio diálogo de confirmación |

- **Clasificación**: separa imágenes, GIF y vídeos por MIME y extensión; ignora archivos no soportados.
- **Etiqueta de carpeta**: `folderLabel()` obtiene un nombre legible para la cabecera.

Los archivos no se tocan durante el swipe. El borrado definitivo solo se ejecuta en la pantalla de vista previa tras confirmar.

## 🎨 Carga y reproducción

- `PhotoLoader.kt`: carga miniaturas e imágenes con `ContentResolver`, genera miniaturas de vídeo y decodifica GIF animados.
- `MediaContent.kt`: reproduce vídeos en bucle sin sonido con Media3 ExoPlayer y muestra el contenido según el tipo.
- `SwipeCard.kt`: tarjeta con gesto de arrastre, animación de salida y siguiente archivo visible detrás.
- `Components.kt`: botones, cabecera, barra de progreso, resumen y demás piezas de la interfaz.
- `Theme.kt`: tema Material 3 Expressive.

## 💾 Persistencia del progreso

Se usa `SharedPreferences` con el archivo `swipe_fotos`:

| Clave | Contenido |
| --- | --- |
| `tree_uri` | URI de la carpeta elegida |
| `downloads` | Indica si la sesión actual usa Descargas |
| `decisions` | Decisiones serializadas por `ProgressCodec` |
| `finished` | Indica si el usuario marcó la revisión como terminada |

`ProgressCodec` guarda una línea por archivo con el formato `<0|1>\t<uri>`, donde `1` significa eliminar y `0` conservar. Al reabrir la app, las decisiones se restauran solo si los URI siguen coincidiendo en orden con el escaneo actual; si la carpeta cambió o se vació, se limpia el progreso.

## 🔐 Permisos

- La app no declara `INTERNET` ni permisos de cámara, ubicación o contactos.
- Para SAF solicita permiso de lectura/escritura sobre el árbol de documentos elegido.
- Para Descargas solicita permiso de lectura de imágenes y vídeos según la versión de Android: `READ_EXTERNAL_STORAGE` hasta Android 12; `READ_MEDIA_IMAGES`/`READ_MEDIA_VIDEO` desde Android 13; permisos parciales desde Android 14.
- En Android 11 o superior, el borrado de MediaStore usa el diálogo de confirmación del sistema.

## 📂 Estructura del código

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

## 🧪 Pruebas y compilación

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
./gradlew :app:assembleDebugAndroidTest
```

- `app/src/test/java/org/reilennux/swipefotos/ProgressCodecTest.java`: codificación y decodificación del progreso.
- No hay pruebas instrumentadas propias; `assembleDebugAndroidTest` compila la configuración de pruebas de AndroidX.

La build release usa R8, reducción de recursos y reglas en `app/proguard-rules.pro`. El workflow `.github/workflows/build.yml` ejecuta las pruebas unitarias, compila el APK de depuración y lo publica como release al crear un tag `v*`.

Requisitos de compilación: JDK 17, Android SDK `platforms;android-37.2` y `build-tools;36.0.0`.

## 📌 Decisiones y límites

- No hay papelera ni copia de seguridad: los archivos confirmados se eliminan directamente.
- El orden de los archivos es por nombre, sin agrupar por fecha ni carpeta.
- Los formatos de vídeo dependen del decodificador del dispositivo.
- No hay persistencia en base de datos ni sincronización entre dispositivos.
