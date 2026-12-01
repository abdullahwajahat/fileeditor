package io.github.abdullahwajahat.fileeditor.session;

import io.github.abdullahwajahat.fileeditor.ui.FontWidth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Turns file lines into Book and Quill pages and back. */
public final class BookPages {
    public static final int MAX_PAGE_CHARS = 1024;
    public static final int MAX_PAGES = 100;
    private static final int PAGE_WIDTH = 114;
    private static final int PAGE_ROWS = 13;

    /** @param lineCount how many of the given lines made it into pages */
    public record Packed(List<String> pages, int lineCount) {
    }

    private BookPages() {
    }

    public static Packed pack(List<String> lines, int maxLines) {
        List<String> pages = new ArrayList<>();
        StringBuilder page = new StringBuilder();
        boolean pageHasLine = false;
        int rows = 0;
        int used = 0;
        for (String line : lines) {
            if (used >= maxLines || line.length() > MAX_PAGE_CHARS || line.indexOf('\r') >= 0) {
                break;
            }
            int lineRows = Math.max(1, (FontWidth.width(line) + PAGE_WIDTH - 1) / PAGE_WIDTH);
            if (pageHasLine && (rows + lineRows > PAGE_ROWS || page.length() + 1 + line.length() > MAX_PAGE_CHARS)) {
                pages.add(page.toString());
                page.setLength(0);
                pageHasLine = false;
                rows = 0;
                if (pages.size() >= MAX_PAGES) {
                    break;
                }
            }
            if (pageHasLine) {
                page.append('\n');
            }
            page.append(line);
            pageHasLine = true;
            rows += lineRows;
            used++;
        }
        if (pageHasLine) {
            pages.add(page.toString());
        }
        return new Packed(pages, used);
    }

    /** Each page's lines, in order. */
    public static List<String> unpack(List<String> pages) {
        List<String> lines = new ArrayList<>();
        for (String page : pages) {
            String text = page.replace("\r\n", "\n").replace('\r', '\n');
            lines.addAll(Arrays.asList(text.split("\n", -1)));
        }
        return lines;
    }
}
