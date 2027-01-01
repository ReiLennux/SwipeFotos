package org.reilennux.swipefotos;

import java.util.ArrayList;
import java.util.List;

final class ProgressCodec {

    static final class Entry {
        final String uri;
        final boolean delete;

        Entry(String uri, boolean delete) {
            this.uri = uri;
            this.delete = delete;
        }
    }

    private ProgressCodec() {
    }

    static String encode(@NonNull List<Entry> entries) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            if (i > 0) {
                builder.append('\n');
            }
            builder.append(entry.delete ? '1' : '0');
            builder.append('\t');
            builder.append(entry.uri);
        }
        return builder.toString();
    }

    static List<Entry> decode(@Nullable String raw) {
        List<Entry> entries = new ArrayList<>();
        if (raw == null || raw.trim().isEmpty()) {
            return entries;
        }
        String[] lines = raw.split("\n", -1);
        for (String line : lines) {
            int tab = line.indexOf('\t');
            if (tab <= 0 || tab >= line.length() - 1) {
                continue;
            }
            String uri = line.substring(tab + 1);
            if (!uri.isEmpty()) {
                entries.add(new Entry(uri, line.substring(0, tab).equals("1")));
            }
        }
        return entries;
    }
}
