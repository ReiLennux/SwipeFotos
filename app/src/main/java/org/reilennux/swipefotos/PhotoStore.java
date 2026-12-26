package org.reilennux.swipefotos;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class PhotoStore {

    static final class Photo {
        final Uri uri;
        final String name;
        final boolean mediaStore;

        Photo(Uri uri, String name) {
            this(uri, name, false);
        }

        Photo(Uri uri, String name, boolean mediaStore) {
            this.uri = uri;
            this.name = name;
            this.mediaStore = mediaStore;
        }
    }

    private static final int MAX_DEPTH = 8;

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
                } else if (isSupportedImage(mime, name)) {
                    Uri uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id);
                    photos.add(new Photo(uri, name != null ? name : "Imagen"));
                }
            }
        } catch (Exception ignored) {
            // Algunos proveedores bloquean subcarpetas concretas; se omiten.
        }
    }

    static List<Photo> scanDownloads(ContentResolver resolver) {
        List<Photo> photos = new ArrayList<>();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return photos;
        }
        Uri collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL);
        String[] projection = {
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.MIME_TYPE
        };
        String selection;
        String[] args;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            selection = MediaStore.Images.Media.RELATIVE_PATH + " LIKE ?";
            args = new String[]{Environment.DIRECTORY_DOWNLOADS + "/%"};
        } else {
            selection = MediaStore.Images.Media.DATA + " LIKE ?";
            args = new String[]{"%/" + Environment.DIRECTORY_DOWNLOADS + "/%"};
        }
        String sort = MediaStore.Images.Media.DISPLAY_NAME + " COLLATE NOCASE ASC";
        try (Cursor cursor = resolver.query(collection, projection, selection, args, sort)) {
            if (cursor == null) {
                return photos;
            }
            while (cursor.moveToNext()) {
                long id = cursor.getLong(0);
                String name = cursor.getString(1);
                String mime = cursor.getString(2);
                if (!isSupportedImage(mime, name)) {
                    continue;
                }
                Uri uri = ContentUris.withAppendedId(collection, id);
                photos.add(new Photo(uri, name != null ? name : "Imagen", true));
            }
        } catch (Exception ignored) {
            // Si el proveedor falla o no hay permiso, se devuelve lo encontrado.
        }
        return photos;
    }

    static boolean delete(ContentResolver resolver, Uri documentUri) {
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

    private static boolean isSupportedImage(String mime, String name) {
        if (mime != null) {
            String m = mime.toLowerCase(Locale.ROOT);
            if (m.equals("image/svg+xml")) {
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
