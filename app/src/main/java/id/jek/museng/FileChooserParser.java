package id.jek.museng;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** Pure result parsing for the WebView file chooser (JVM-testable). */
public final class FileChooserParser {
    private FileChooserParser() { }

    /**
     * Merge ClipData URIs and the single data URI, preserving order,
     * dropping null/empty and duplicates. Empty result means cancel.
     */
    public static List<String> merge(List<String> clipUris, String dataUri) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (clipUris != null) {
            for (String u : clipUris) {
                if (u != null && !u.trim().isEmpty()) out.add(u);
            }
        }
        if (dataUri != null && !dataUri.trim().isEmpty()) out.add(dataUri);
        return new ArrayList<>(out);
    }
}
