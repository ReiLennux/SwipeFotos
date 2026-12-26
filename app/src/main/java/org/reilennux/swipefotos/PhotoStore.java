package org.reilennux.swipefotos;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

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

        Photo(Uri uri, String name) {
            this.uri = uri;
            this.name = name;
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

    static boolean delete(ContentResolver resolver, Uri documentUri) {
        try {
            return DocumentsContract.deleteDocument(resolver, documentUri);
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
