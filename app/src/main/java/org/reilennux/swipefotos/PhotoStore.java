package org.reilennux.swipefotos;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class PhotoStore {

    static final class Photo {
        final Uri uri;
        final String name;
        final boolean mediaStore;
        final boolean video;
        final boolean gif;
        final File file;

        Photo(Uri uri, String name, String mime, boolean mediaStore, File file) {
            this.uri = uri;
            this.name = name;
            this.mediaStore = mediaStore;
            this.file = file;
            this.video = isVideo(mime, name);
            this.gif = isGif(mime, name);
        }
    }

    private static final int MAX_DEPTH = 14;

    private PhotoStore() {
    }

    static List<Photo> scan(ContentResolver resolver, Uri treeUri) {
        List<Photo> photos = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        String rootId;
        try {
            rootId = DocumentsContract.getTreeDocumentId(treeUri);
        } catch (Exception e) {
            return photos;
        }
        walk(resolver, treeUri, rootId, 0, photos, visited);
        Collections.sort(photos, (a, b) -> a.name.compareToIgnoreCase(b.name));
        return photos;
    }

    private static void walk(ContentResolver resolver, Uri treeUri, String documentId, int depth,
                             List<Photo> photos, Set<String> visited) {
        if (documentId == null || depth > MAX_DEPTH || !visited.add(documentId)) {
            return;
        }

        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId);
        String[] projection = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
        };

        try (Cursor cursor = resolver.query(childrenUri, projection, null, null, null)) {
            if (cursor == null) {
                return;
            }
            while (cursor.moveToNext()) {
                String id = cursor.getString(0);
                String name = cursor.getString(1);
                String mime = cursor.getString(2);
                if (id == null) {
                    continue;
                }
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    walk(resolver, treeUri, id, depth + 1, photos, visited);
                } else if (isSupportedMedia(mime, name)) {
                    Uri uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id);
                    photos.add(new Photo(uri, name != null ? name : "Archivo", mime, false, null));
                }
            }
        } catch (Exception ignored) {
            // Algunos proveedores bloquean subcarpetas concretas; se omiten.
        }
    }

    static List<Photo> scanDownloads(Context context) {
        boolean canDirect = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                ? Environment.isExternalStorageManager()
                : context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        == android.content.pm.PackageManager.PERMISSION_GRANTED;
        List<Photo> photos = canDirect ? scanDownloadDirs(context) : new ArrayList<>();
        if (photos.isEmpty()) {
            ContentResolver resolver = context.getContentResolver();
            String selection;
            String[] args;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                selection = MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ? OR "
                        + MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ?";
                args = new String[]{
                        Environment.DIRECTORY_DOWNLOADS + "/%",
                        "Downloads/%"
                };
            } else {
                selection = MediaStore.MediaColumns.DATA + " LIKE ? OR "
                        + MediaStore.MediaColumns.DATA + " LIKE ?";
                args = new String[]{
                        "%/" + Environment.DIRECTORY_DOWNLOADS + "/%",
                        "%/Downloads/%"
                };
            }
            Set<String> volumes;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                volumes = MediaStore.getExternalVolumeNames(context);
            } else {
                volumes = Collections.singleton(MediaStore.VOLUME_EXTERNAL);
            }
            for (String volume : volumes) {
                try {
                    queryMedia(resolver, MediaStore.Images.Media.getContentUri(volume),
                            selection, args, photos);
                    queryMedia(resolver, MediaStore.Video.Media.getContentUri(volume),
                            selection, args, photos);
                } catch (Exception ignored) {
                    // Algunos volúmenes pueden no estar disponibles.
                }
            }
        }
        Collections.sort(photos, (a, b) -> a.name.compareToIgnoreCase(b.name));
        return photos;
    }

    private static List<Photo> scanDownloadDirs(Context context) {
        List<Photo> photos = new ArrayList<>();
        Set<String> roots = new LinkedHashSet<>();
        try {
            File primary = Environment.getExternalStorageDirectory();
            if (primary != null) {
                roots.add(primary.getAbsolutePath());
            }
        } catch (Exception ignored) {
        }
        try {
            File[] dirs = context.getExternalFilesDirs(null);
            if (dirs != null) {
                for (File dir : dirs) {
                    if (dir == null) {
                        continue;
                    }
                    String path = dir.getAbsolutePath();
                    int cut = path.indexOf("/Android/data/");
                    if (cut > 0) {
                        roots.add(path.substring(0, cut));
                    }
                }
            }
        } catch (Exception ignored) {
        }
        Set<String> visited = new HashSet<>();
        for (String rootPath : roots) {
            File root = new File(rootPath);
            for (String name : new String[]{"Download", "Downloads"}) {
                File dir = new File(root, name);
                if (dir.isDirectory()) {
                    walkDownload(dir, 0, photos, visited);
                }
            }
        }
        return photos;
    }

    private static void walkDownload(File dir, int depth, List<Photo> photos, Set<String> visited) {
        if (depth > MAX_DEPTH) {
            return;
        }
        String canonical;
        try {
            canonical = dir.getCanonicalPath();
        } catch (Exception e) {
            canonical = dir.getAbsolutePath();
        }
        if (!visited.add(canonical)) {
            return;
        }
        File[] entries;
        try {
            entries = dir.listFiles();
        } catch (Exception e) {
            return;
        }
        if (entries == null) {
            return;
        }
        for (File entry : entries) {
            String name = entry.getName();
            if (name == null || name.startsWith(".")) {
                continue;
            }
            if (entry.isDirectory()) {
                walkDownload(entry, depth + 1, photos, visited);
            } else if (entry.isFile() && isSupportedMedia(null, name)) {
                photos.add(new Photo(Uri.fromFile(entry), name, null, false, entry));
            }
        }
    }

    private static void queryMedia(ContentResolver resolver, Uri collection, String selection,
                                   String[] args, List<Photo> photos) {
        String[] projection = {
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.MIME_TYPE
        };
        String sort = MediaStore.MediaColumns.DISPLAY_NAME + " COLLATE NOCASE ASC";
        try (Cursor cursor = resolver.query(collection, projection, selection, args, sort)) {
            if (cursor == null) {
                return;
            }
            while (cursor.moveToNext()) {
                long id = cursor.getLong(0);
                String name = cursor.getString(1);
                String mime = cursor.getString(2);
                if (!isSupportedMedia(mime, name)) {
                    continue;
                }
                Uri uri = ContentUris.withAppendedId(collection, id);
                photos.add(new Photo(uri, name != null ? name : "Archivo", mime, true, null));
            }
        } catch (Exception ignored) {
            // Si el proveedor falla o no hay permiso, se devuelve lo encontrado.
        }
    }

    static List<Photo> scanInternal() {
        List<Photo> photos = new ArrayList<>();
        File root;
        try {
            root = Environment.getExternalStorageDirectory();
        } catch (Exception e) {
            return photos;
        }
        if (root == null || !root.exists()) {
            return photos;
        }
        Set<String> visited = new HashSet<>();
        walkFiles(root, root, 0, photos, visited);
        Collections.sort(photos, (a, b) -> a.name.compareToIgnoreCase(b.name));
        return photos;
    }

    private static void walkFiles(File root, File dir, int depth, List<Photo> photos,
                                  Set<String> visited) {
        if (depth > MAX_DEPTH) {
            return;
        }
        String canonicalDir;
        try {
            canonicalDir = dir.getCanonicalPath();
        } catch (Exception e) {
            canonicalDir = dir.getAbsolutePath();
        }
        if (!visited.add(canonicalDir)) {
            return;
        }
        File[] entries;
        try {
            entries = dir.listFiles();
        } catch (Exception e) {
            return;
        }
        if (entries == null) {
            return;
        }
        String rootPath = root.getAbsolutePath();
        for (File entry : entries) {
            String name = entry.getName();
            if (name == null || name.startsWith(".")) {
                continue;
            }
            if (entry.isDirectory()) {
                String path = entry.getAbsolutePath();
                if (path.equals(rootPath + "/Android/data")
                        || path.equals(rootPath + "/Android/obb")) {
                    continue;
                }
                walkFiles(root, entry, depth + 1, photos, visited);
            } else if (entry.isFile() && isSupportedMedia(null, name)) {
                photos.add(new Photo(Uri.fromFile(entry), name, null, false, entry));
            }
        }
    }

    static boolean deletePhoto(ContentResolver resolver, Photo photo) {
        if (photo.file != null) {
            try {
                return photo.file.exists() && photo.file.delete();
            } catch (Exception e) {
                return false;
            }
        }
        if (photo.mediaStore) {
            return deleteMedia(resolver, photo.uri);
        }
        return deleteDocument(resolver, photo.uri);
    }

    static boolean deleteDocument(ContentResolver resolver, Uri documentUri) {
        try {
            return DocumentsContract.deleteDocument(resolver, documentUri);
        } catch (Exception e) {
            return false;
        }
    }

    static boolean deleteMedia(ContentResolver resolver, Uri mediaUri) {
        try {
            return resolver.delete(mediaUri, null, null) > 0;
        } catch (Exception e) {
            return false;
        }
    }

    static String folderLabel(Uri treeUri) {
        try {
            String id = DocumentsContract.getTreeDocumentId(treeUri);
            if (id != null) {
                int cut = Math.max(id.lastIndexOf('/'), id.lastIndexOf(':'));
                String name = cut >= 0 ? id.substring(cut + 1) : id;
                if (!name.isEmpty()) {
                    return name;
                }
            }
        } catch (Exception ignored) {
            // Se usa la etiqueta genérica.
        }
        return "Carpeta";
    }

    private static boolean isGif(String mime, String name) {
        if (mime != null && mime.toLowerCase(Locale.ROOT).equals("image/gif")) {
            return true;
        }
        return name != null && name.toLowerCase(Locale.ROOT).endsWith(".gif");
    }

    private static boolean isVideo(String mime, String name) {
        if (mime != null && mime.toLowerCase(Locale.ROOT).startsWith("video/")) {
            return true;
        }
        if (name == null) {
            return false;
        }
        String n = name.toLowerCase(Locale.ROOT);
        return n.endsWith(".mp4") || n.endsWith(".m4v") || n.endsWith(".mkv")
                || n.endsWith(".webm") || n.endsWith(".mov") || n.endsWith(".3gp")
                || n.endsWith(".3g2") || n.endsWith(".avi") || n.endsWith(".wmv")
                || n.endsWith(".flv") || n.endsWith(".mpg") || n.endsWith(".mpeg")
                || n.endsWith(".ts") || n.endsWith(".mts") || n.endsWith(".m2ts");
    }

    private static boolean isSupportedMedia(String mime, String name) {
        return isSupportedImage(mime, name) || isVideo(mime, name);
    }

    private static boolean isSupportedImage(String mime, String name) {
        if (mime != null) {
            String m = mime.toLowerCase(Locale.ROOT);
            if (m.equals("image/svg+xml") || m.startsWith("video/")) {
                return false;
            }
            if (m.startsWith("image/")) {
                return true;
            }
        }
        if (name == null) {
            return false;
        }
        String n = name.toLowerCase(Locale.ROOT);
        return n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png")
                || n.endsWith(".webp") || n.endsWith(".gif") || n.endsWith(".bmp")
                || n.endsWith(".heic") || n.endsWith(".heif") || n.endsWith(".avif");
    }
}
