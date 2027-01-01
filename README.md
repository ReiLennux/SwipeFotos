# Swipe Fotos

![Android](https://img.shields.io/badge/Android-9%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![License](https://img.shields.io/badge/License-MIT-green)

App Android para revisar fotos, GIF y vídeos locales deslizando el dedo y borrar solo los marcados al final. Interfaz Material 3 Expressive en Compose. Sin nube, sin cuentas y sin anuncios.

## Descargar

[Descargar swipe-fotos.apk](https://github.com/ReiLennux/SwipeFotos/releases/latest/download/swipe-fotos.apk)

Requiere Android 9 o superior.

## Uso

1. Instala el APK y abre la app.
2. Pulsa **Elegir carpeta** y selecciona una carpeta local, por ejemplo `DCIM/Camera` o `Pictures`. También puedes pulsar **Descargas** para revisar la carpeta `Download`; en ese caso Android pedirá permiso de lectura de fotos y vídeos. La app recuerda la última carpeta para la próxima vez.
3. Desliza el archivo a la **izquierda** para marcarlo y eliminarlo al final, o a la **derecha** para conservarlo. También puedes usar los botones **Eliminar** y **Conservar**. Nada se borra durante el swipe. La siguiente foto se ve detrás de la actual. Los GIF se reproducen animados y los vídeos se muestran en bucle sin sonido.
4. La barra superior crece desde ambos lados: en rojo desde la izquierda los archivos marcados para eliminar y en verde desde la derecha los conservados.
5. Usa **Deshacer** para revertir el último swipe, tanto si marcaste como si conservaste.
6. Puedes pulsar **Terminar** en cualquier momento para ir a la vista previa con lo marcado hasta ese momento. Los archivos sin revisar no se tocan. Con **Seguir revisando** vuelves a donde te quedaste.
7. En la vista previa se muestran los archivos marcados, con miniatura del primer fotograma en los vídeos. Toca cualquiera para recuperarlo y quitarlo de la lista de borrado. Pulsa el botón grande **Eliminar** para borrarlos de forma definitiva, o **Volver a revisar** para deshacer la última decisión si ya revisaste todo.
8. Durante el borrado se muestra una barra de progreso con los archivos procesados.
9. El botón de carpeta en la cabecera permite cambiar entre otra carpeta y **Descargas** durante la revisión o la vista previa.
10. El progreso se guarda automáticamente. Si cierras la app y vuelves a abrirla, se restaura la carpeta y el avance.
11. Tras el borrado se muestra un resumen con los archivos eliminados, conservados, sin revisar y los posibles fallos. Puedes revisar de nuevo la misma carpeta o elegir otra.

La app recorre también las subcarpetas de la carpeta elegida.

## Comportamiento

- Los archivos se borran directamente de la carpeta elegida mediante el selector de carpetas de Android (Storage Access Framework) solo al pulsar el botón final de eliminar. No pasan por una papelera.
- En **Descargas** la app usa MediaStore y Android muestra su propio diálogo de confirmación antes de borrar (Android 11 o superior). Pide permiso de lectura de fotos y vídeos.
- Se piden permisos de escritura sobre la carpeta elegida. Si el proveedor no permite borrar, la app lo indica y cuenta el archivo como no eliminado.
- En Android 11 o superior el selector del sistema no permite elegir la raíz del almacenamiento interno ni `Download`; para esa carpeta usa el botón **Descargas**.
- La app no pide cámara, ubicación ni internet. No tiene permiso `INTERNET`.
- Los formatos de vídeo dependen del decodificador del dispositivo. Los GIF animados se muestran con el decodificador del sistema.

## Tecnologías

- Kotlin y Jetpack Compose con Material 3 Expressive.
- Media3 ExoPlayer para reproducir vídeos.
- Gradle Kotlin DSL con catálogo de versiones en `gradle/libs.versions.toml` y Gradle Wrapper.
- Java para el acceso a archivos y MediaStore.
- Sin dependencias de red ni servicios de Google Play.

## Estructura

- `app/src/main/java/org/reilennux/swipefotos/SwipeFotosApp.kt`: flujo de la app, pantallas y persistencia del progreso.
- `PhotoStore.java`: escaneo y borrado en SAF, MediaStore y Descargas.
- `PhotoLoader.kt` y `MediaContent.kt`: carga de imágenes, miniaturas de vídeo, GIF animados y reproductor.
- `SwipeCard.kt` y `Components.kt`: tarjeta con gesto de swipe y componentes de interfaz.
- `ProgressCodec.java`: codificación del progreso guardado, con pruebas unitarias en `app/src/test`.

Documentación detallada de pantallas, acceso a archivos, persistencia y permisos en [docs/arquitectura.md](docs/arquitectura.md).

## Pruebas

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
```

## Compilar

```bash
./gradlew :app:assembleDebug
```

El APK queda en `app/build/outputs/apk/debug/app-debug.apk`. El workflow de GitHub Actions ejecuta las pruebas unitarias, compila el APK y lo publica como release al crear un tag `v*`.

La build `release` está configurada con R8, reducción de recursos y reglas en `app/proguard-rules.pro`.
