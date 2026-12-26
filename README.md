# Swipe Fotos

App Android para revisar fotos locales deslizando el dedo y borrar solo las marcadas al final. Interfaz Material 3 Expressive en Compose. Sin nube, sin cuentas y sin anuncios.

## Descargar

[Descargar swipe-fotos.apk](https://github.com/ReiLennux/SwipeFotos/releases/latest/download/swipe-fotos.apk)

Requiere Android 9 o superior.

## Uso

1. Instala el APK y abre la app.
2. Pulsa **Elegir carpeta** y selecciona una carpeta local, por ejemplo `DCIM/Camera` o `Pictures`. También puedes pulsar **Descargas** para revisar la carpeta `Download`; en ese caso Android pedirá permiso de lectura de imágenes. La app recuerda la última selección para la próxima vez.
3. Desliza la foto a la **izquierda** para marcarla y eliminarla al final, o a la **derecha** para conservarla. También puedes usar los botones **Eliminar** y **Conservar**. Nada se borra durante el swipe. La siguiente foto se ve detrás de la actual.
4. La barra superior crece desde ambos lados: en rojo desde la izquierda las fotos marcadas para eliminar y en verde desde la derecha las conservadas.
5. Usa **Deshacer** para revertir el último swipe, tanto si marcaste como si conservaste.
6. Puedes pulsar **Terminar** en cualquier momento para ir a la vista previa con lo marcado hasta ese momento. Las fotos sin revisar no se tocan. Con **Seguir revisando** vuelves a donde te quedaste.
7. En la vista previa se muestran las fotos marcadas. Toca cualquier foto para recuperarla y quitarla de la lista de borrado. Pulsa el botón grande **Eliminar** para borrarlas de forma definitiva, o **Volver a revisar** para deshacer la última decisión si ya revisaste todo.
8. Durante el borrado se muestra una barra de progreso con las fotos procesadas.
9. El botón de carpeta en la cabecera permite cambiar entre otra carpeta y **Descargas** durante la revisión o la vista previa.
10. El progreso se guarda automáticamente. Si cierras la app y vuelves a abrirla, se restaura la carpeta y el avance.
11. Tras el borrado se muestra un resumen con las fotos eliminadas, conservadas, sin revisar y los posibles fallos. Puedes revisar de nuevo la misma carpeta o elegir otra.

La app recorre también las subcarpetas de la carpeta elegida.

## Comportamiento

- Las fotos se borran directamente del almacenamiento mediante el selector de carpetas de Android (Storage Access Framework) solo al pulsar el botón final de eliminar. No pasan por una papelera.
- En **Descargas** la app usa MediaStore y Android muestra su propio diálogo de confirmación antes de borrar (Android 11 o superior). Solo se pide permiso de lectura de imágenes.
- Se piden permisos de escritura sobre la carpeta elegida. Si el proveedor no permite borrar, la app lo indica y cuenta la foto como no eliminada.
- La app no pide cámara, ubicación ni internet. No tiene permiso `INTERNET`.
- En Android 11 o superior el selector del sistema no permite elegir la raíz del almacenamiento interno ni `Download`; para esa carpeta usa el botón **Descargas**.

## Compilar

```bash
gradle :app:assembleDebug
```

El APK queda en `app/build/outputs/apk/debug/app-debug.apk`. El workflow de GitHub Actions lo compila y lo publica como release al crear un tag `v*`.
