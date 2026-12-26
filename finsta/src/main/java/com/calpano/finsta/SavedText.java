package com.calpano.finsta;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What {@link Fsm#save()} writes: a line with the path of the state, and for each state with data a line {@code path=data}.
 * Line breaks and backslashes are escaped with a backslash, and so is {@code =} in the paths before data.
 */
record SavedText(String state, Map<String, String> data) {

    static String write(String state, Map<String, String> data) {
        StringBuilder text = new StringBuilder(escape(state));
        data.forEach((path, kept) -> text.append('\n').append(escape(path).replace("=", "\\=")).append('=').append(escape(kept)));
        return text.toString();
    }

    static SavedText read(String text) {
        String state = null;
        Map<String, String> data = new LinkedHashMap<>();
        int start = 0;
        while (start <= text.length()) {
            int end = text.indexOf('\n', start);
            String line = text.substring(start, end < 0 ? text.length() : end);
            if (state == null) {
                state = unescape(line);
            } else {
                int separator = separator(line);
                data.put(unescape(line.substring(0, separator)), unescape(line.substring(separator + 1)));
            }
            start = end < 0 ? text.length() + 1 : end + 1;
        }
        return new SavedText(state, data);
    }

    private static int separator(String line) {
        for (int i = 0; i < line.length(); i++) {
            if (line.charAt(i) == '\\') {
                i++;
            } else if (line.charAt(i) == '=') {
                return i;
            }
        }
        throw new IllegalArgumentException("Saved line [" + line + "] has no data.");
    }

    private static String escape(String raw) {
        return raw.replace("\\", "\\\\").replace("\n", "\\n");
    }

    private static String unescape(String escaped) {
        StringBuilder raw = new StringBuilder();
        for (int i = 0; i < escaped.length(); i++) {
            char c = escaped.charAt(i);
            if (c == '\\' && i + 1 < escaped.length()) {
                i++;
                c = escaped.charAt(i) == 'n' ? '\n' : escaped.charAt(i);
            }
            raw.append(c);
        }
        return raw.toString();
    }

}
