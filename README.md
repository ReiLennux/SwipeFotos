# Swipe Fotos

App Android para revisar fotos, GIF y vídeos locales deslizando el dedo y borrar solo los marcados al final. Interfaz Material 3 Expressive en Compose. Sin nube, sin cuentas y sin anuncios.

## Descargar

[Descargar swipe-fotos.apk](https://github.com/ReiLennux/SwipeFotos/releases/latest/download/swipe-fotos.apk)

Requiere Android 9 o superior.

## Uso

1. Instala el APK y abre la app.
2. Pulsa **Almacenamiento interno** y concede el permiso de acceso a todos los archivos, como hacen los gestores de archivos. La app revisa fotos, GIF y vídeos de todo el almacenamiento interno. También puedes usar **Carpeta** (selector SAF) o **Descargas** si prefieres permisos más limitados. La app recuerda el último origen para la próxima vez.
3. Desliza el archivo a la **izquierda** para marcarlo y eliminarlo al final, o a la **derecha** para conservarlo. También puedes usar los botones **Eliminar** y **Conservar**. Nada se borra durante el swipe. La siguiente foto se ve detrás de la actual. Los GIF se reproducen animados y los vídeos se muestran en bucle sin sonido.
4. La barra superior crece desde ambos lados: en rojo desde la izquierda los archivos marcados para eliminar y en verde desde la derecha los conservados.
5. Usa **Deshacer** para revertir el último swipe, tanto si marcaste como si conservaste.
6. Puedes pulsar **Terminar** en cualquier momento para ir a la vista previa con lo marcado hasta ese momento. Los archivos sin revisar no se tocan. Con **Seguir revisando** vuelves a donde te quedaste.
7. En la vista previa se muestran los archivos marcados, con miniatura del primer fotograma en los vídeos. Toca cualquiera para recuperarlo y quitarlo de la lista de borrado. Pulsa el botón grande **Eliminar** para borrarlos de forma definitiva, o **Volver a revisar** para deshacer la última decisión si ya revisaste todo.
8. Durante el borrado se muestra una barra de progreso con los archivos procesados.
9. El botón de carpeta en la cabecera permite cambiar entre **Almacenamiento interno**, otra carpeta y **Descargas** durante la revisión o la vista previa.
10. El progreso se guarda automáticamente. Si cierras la app y vuelves a abrirla, se restaura el origen y el avance.
11. Tras el borrado se muestra un resumen con los archivos eliminados, conservados, sin revisar y los posibles fallos. Puedes revisar de nuevo el mismo origen o elegir otro.

La app recorre también las subcarpetas de la carpeta elegida o del almacenamiento interno, y omite las carpetas ocultas y `Android/data` y `Android/obb`.

## Comportamiento

- En **Almacenamiento interno** se usa el permiso `MANAGE_EXTERNAL_STORAGE` en Android 11 o superior y `READ/WRITE_EXTERNAL_STORAGE` en Android 9 y 10. Permite leer y borrar archivos de todo el almacenamiento compartido como un gestor de archivos. Los archivos se borran con `File.delete()` solo al confirmar al final y no pasan por papelera.
- Ese permiso está restringido en Google Play para apps que no son gestores de archivos; esta app se distribuye como APK desde GitHub Releases.
- Con **Carpeta** se usa el selector SAF y permisos de escritura solo sobre esa carpeta. En **Descargas** se usa MediaStore con el diálogo de confirmación del sistema en Android 11 o superior.
- Si un archivo no se puede borrar, la app lo indica y lo cuenta como no eliminado.
- La app no pide cámara, ubicación ni internet. No tiene permiso `INTERNET`.
- Los formatos de vídeo dependen del decodificador del dispositivo. Los GIF animados se muestran con el decodificador del sistema.

## Compilar

```bash
gradle :app:assembleDebug
```

El APK queda en `app/build/outputs/apk/debug/app-debug.apk`. El workflow de GitHub Actions lo compila y lo publica como release al crear un tag `v*`.
