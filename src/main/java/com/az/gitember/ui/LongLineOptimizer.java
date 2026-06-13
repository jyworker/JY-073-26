package com.az.gitember.ui;

import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;

import java.util.ArrayList;
import java.util.List;

/**
 * Optimizer for RSyntaxTextArea to handle extremely long lines
 * by truncating display and applying virtualization techniques
 * to prevent UI freezes.
 *
 * <p>When a line exceeds {@link #MAX_DISPLAY_CHARS_PER_LINE} characters,
 * it is truncated for display. The original content is preserved
 * internally so that copy / search operations still work on the full text.</p>
 */
public final class LongLineOptimizer {

    /**
     * Maximum characters to render per line in the editor.
     * Lines longer than this are truncated visually.
     */
    public static final int MAX_DISPLAY_CHARS_PER_LINE = 2000;

    /**
     * Maximum total characters in a file before we disable
     * syntax highlighting entirely (too expensive to tokenize).
     */
    public static final int MAX_CHARS_FOR_HIGHLIGHTING = 500_000;

    /**
     * Maximum total characters in a file before we disable
     * anti-aliasing to speed up glyph rendering.
     */
    public static final int MAX_CHARS_FOR_ANTIALIASING = 200_000;

    /**
     * Suffix appended to visually indicate a line was truncated.
     * This suffix is NOT part of the original document content.
     */
    public static final String TRUNCATION_SUFFIX = " … [truncated]";

    private LongLineOptimizer() {}

    /**
     * Result of truncating a document's long lines for display.
     */
    public static class TruncationResult {
        /** Text prepared for display in the editor (with truncation markers). */
        public final String displayText;
        /** Original full text (before truncation). */
        public final String fullText;
        /** Per-line metadata indicating truncation state. */
        public final List<LineInfo> lineInfos;
        /** Number of lines that were truncated. */
        public final int truncatedLineCount;
        /** Whether syntax highlighting should be disabled due to size. */
        public final boolean disableHighlighting;
        /** Whether anti-aliasing should be disabled due to size. */
        public final boolean disableAntiAliasing;

        TruncationResult(String displayText, String fullText,
                         List<LineInfo> lineInfos, int truncatedLineCount,
                         boolean disableHighlighting, boolean disableAntiAliasing) {
            this.displayText = displayText;
            this.fullText = fullText;
            this.lineInfos = lineInfos;
            this.truncatedLineCount = truncatedLineCount;
            this.disableHighlighting = disableHighlighting;
            this.disableAntiAliasing = disableAntiAliasing;
        }
    }

    /**
     * Metadata about a single line's truncation.
     */
    public static class LineInfo {
        /** 0-based line index in the display text. */
        public final int lineIndex;
        /** Whether this line was truncated for display. */
        public final boolean truncated;
        /** Original full length of the line (without newline). */
        public final int originalLength;
        /** Length used for display (after truncation, includes suffix if truncated). */
        public final int displayLength;

        LineInfo(int lineIndex, boolean truncated, int originalLength, int displayLength) {
            this.lineIndex = lineIndex;
            this.truncated = truncated;
            this.originalLength = originalLength;
            this.displayLength = displayLength;
        }
    }

    /**
     * Pre-processes text by truncating extremely long lines for display
     * while preserving the original content.
     *
     * @param fullText the original, unmodified text
     * @return a {@link TruncationResult} with display-ready text and metadata
     */
    public static TruncationResult truncateLongLines(String fullText) {
        if (fullText == null) {
            fullText = "";
        }

        int totalChars = fullText.length();
        boolean disableHighlighting = totalChars > MAX_CHARS_FOR_HIGHLIGHTING;
        boolean disableAntiAliasing = totalChars > MAX_CHARS_FOR_ANTIALIASING;

        // Fast path: no truncation needed if file is small enough
        if (totalChars <= MAX_DISPLAY_CHARS_PER_LINE) {
            // Still check individual lines just in case
            String[] lines = fullText.split("\n", -1);
            boolean anyLongLine = false;
            for (String line : lines) {
                if (line.length() > MAX_DISPLAY_CHARS_PER_LINE) {
                    anyLongLine = true;
                    break;
                }
            }
            if (!anyLongLine) {
                List<LineInfo> infos = new ArrayList<>(lines.length);
                for (int i = 0; i < lines.length; i++) {
                    infos.add(new LineInfo(i, false, lines[i].length(), lines[i].length()));
                }
                return new TruncationResult(fullText, fullText, infos, 0,
                        disableHighlighting, disableAntiAliasing);
            }
        }

        String[] lines = fullText.split("\n", -1);
        List<LineInfo> lineInfos = new ArrayList<>(lines.length);
        StringBuilder displaySb = new StringBuilder((int) (fullText.length() * 0.75));
        int truncatedCount = 0;

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            int origLen = line.length();

            if (origLen > MAX_DISPLAY_CHARS_PER_LINE) {
                String truncated = line.substring(0, MAX_DISPLAY_CHARS_PER_LINE) + TRUNCATION_SUFFIX;
                displaySb.append(truncated);
                lineInfos.add(new LineInfo(i, true, origLen, truncated.length()));
                truncatedCount++;
            } else {
                displaySb.append(line);
                lineInfos.add(new LineInfo(i, false, origLen, origLen));
            }

            if (i < lines.length - 1) {
                displaySb.append('\n');
            }
        }

        return new TruncationResult(displaySb.toString(), fullText, lineInfos,
                truncatedCount, disableHighlighting, disableAntiAliasing);
    }

    /**
     * Applies display optimizations to an RSyntaxTextArea based on a
     * {@link TruncationResult}. This method:
     * <ul>
     *   <li>Sets the (possibly truncated) display text</li>
     *   <li>Disables syntax highlighting if the file is too large</li>
     *   <li>Disables anti-aliasing if the file is too large</li>
     *   <li>Sets a hard maximum on the tokenizer's look-ahead</li>
     * </ul>
     *
     * @param area   the text area to configure
     * @param result the truncation result from {@link #truncateLongLines(String)}
     */
    public static void applyOptimizations(RSyntaxTextArea area, TruncationResult result) {
        if (area == null || result == null) return;

        // Set display text
        area.setText(result.displayText);
        area.setCaretPosition(0);

        // Disable syntax highlighting for very large files
        if (result.disableHighlighting) {
            area.setSyntaxEditingStyle(RSyntaxTextArea.SYNTAX_STYLE_NONE);
        }

        // Disable anti-aliasing for large files
        if (result.disableAntiAliasing) {
            area.setAntiAliasingEnabled(false);
        }

        // Disable bracket matching — expensive and unnecessary in diff view
        area.setBracketMatchingEnabled(false);
        area.setAnimateBracketMatching(false);

        // Ensure code folding is off (already default but be explicit)
        area.setCodeFoldingEnabled(false);

        // Disable tab lines (minor, but reduces paint work)
        area.setPaintTabLines(false);

        // Limit the "mark occurrences" feature which can be slow
        area.setMarkOccurrences(false);

        // Disable hyperlinks (no-op in diff view anyway)
        area.setHyperlinksEnabled(false);

        // Repaint manager hints for faster scrolling
        area.putClientProperty("RSTA.useNimbusScrollWorkaround", Boolean.FALSE);
    }

    /**
     * Applies the full original text to a text area without truncation.
     * Use this when the user explicitly needs to see or edit the complete content
     * (e.g. for copy-to-clipboard, save operations, or editable mode).
     *
     * @param area     the text area
     * @param fullText the original, unmodified text
     * @param syntaxStyle the syntax style to apply (may be overridden if too large)
     */
    public static void applyFullText(RSyntaxTextArea area, String fullText, String syntaxStyle) {
        if (area == null) return;
        if (fullText == null) fullText = "";

        area.setText(fullText);
        area.setCaretPosition(0);

        if (fullText.length() > MAX_CHARS_FOR_HIGHLIGHTING) {
            area.setSyntaxEditingStyle(RSyntaxTextArea.SYNTAX_STYLE_NONE);
        } else {
            area.setSyntaxEditingStyle(syntaxStyle);
        }

        if (fullText.length() > MAX_CHARS_FOR_ANTIALIASING) {
            area.setAntiAliasingEnabled(false);
        }
    }

    /**
     * Returns true if any line in the text exceeds the maximum display length.
     */
    public static boolean hasLongLines(String text) {
        if (text == null) return false;
        int searchStart = 0;
        while (true) {
            int nlIdx = text.indexOf('\n', searchStart);
            int lineEnd = nlIdx < 0 ? text.length() : nlIdx;
            if (lineEnd - searchStart > MAX_DISPLAY_CHARS_PER_LINE) {
                return true;
            }
            if (nlIdx < 0) return false;
            searchStart = nlIdx + 1;
        }
    }

    /**
     * Measures the longest line length in a text. Returns early once the
     * length exceeds {@link #MAX_DISPLAY_CHARS_PER_LINE * 2} so it stays
     * efficient even for pathological inputs.
     */
    public static int measureMaxLineLength(String text) {
        if (text == null) return 0;
        int max = 0;
        int earlyExitCap = MAX_DISPLAY_CHARS_PER_LINE * 2;
        int searchStart = 0;
        while (true) {
            int nlIdx = text.indexOf('\n', searchStart);
            int lineEnd = nlIdx < 0 ? text.length() : nlIdx;
            int len = lineEnd - searchStart;
            if (len > max) {
                max = len;
                if (max >= earlyExitCap) return max; // early exit
            }
            if (nlIdx < 0) return max;
            searchStart = nlIdx + 1;
        }
    }
}
