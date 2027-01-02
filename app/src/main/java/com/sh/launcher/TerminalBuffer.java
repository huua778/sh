package com.sh.launcher;

import android.graphics.Color;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;

import java.util.ArrayList;
import java.util.Arrays;

final class TerminalBuffer {

    static final int MAX_ROWS = 2000;
    static final int DEFAULT_FG = Color.WHITE;
    static final int DEFAULT_BG = Color.TRANSPARENT;
    static final int WIDE_CONT = -1;

    private int cols = 42;

    static class ScreenState {
        ArrayList<Row> rows = new ArrayList<>();
        int cursorRow = 0;
        int cursorCol = 0;
        boolean pendingWrap = false;
    }

    static class Row {
        int[] cps = new int[0];
        int[] fgs = new int[0];
        int[] bgs = new int[0];
        int width = 0;

        void ensure(int col) {
            if (col < cps.length) return;
            int newLen = Math.max(col + 1, Math.max(16, cps.length * 2));
            int[] nc = new int[newLen];
            int[] nf = new int[newLen];
            int[] nb = new int[newLen];
            Arrays.fill(nf, DEFAULT_FG);
            Arrays.fill(nb, DEFAULT_BG);
            System.arraycopy(cps, 0, nc, 0, cps.length);
            System.arraycopy(fgs, 0, nf, 0, fgs.length);
            System.arraycopy(bgs, 0, nb, 0, bgs.length);
            cps = nc;
            fgs = nf;
            bgs = nb;
        }
    }

    private final ScreenState main = new ScreenState();
    private final ScreenState alt = new ScreenState();
    private ScreenState active = main;
    private boolean inAltScreen = false;

    private int currentFg = DEFAULT_FG;
    private int currentBg = DEFAULT_BG;
    private boolean bold = false;
    private boolean cursorVisible = true;
    private boolean wrapEnabled = true;

    private int savedRow = 0;
    private int savedCol = 0;

    private int state = 0;
    private final StringBuilder csi = new StringBuilder();
    private int pendingHighSurrogate = -1;

    void setCols(int newCols) {
        if (newCols < 20) newCols = 20;
        if (newCols > 160) newCols = 160;
        this.cols = newCols;
    }

    int getCols() {
        return cols;
    }

    void clear() {
        main.rows.clear();
        main.cursorRow = 0;
        main.cursorCol = 0;
        main.pendingWrap = false;

        alt.rows.clear();
        alt.cursorRow = 0;
        alt.cursorCol = 0;
        alt.pendingWrap = false;

        active = main;
        inAltScreen = false;

        currentFg = DEFAULT_FG;
        currentBg = DEFAULT_BG;
        bold = false;
        cursorVisible = true;
        wrapEnabled = true;

        savedRow = 0;
        savedCol = 0;
        state = 0;
        csi.setLength(0);
        pendingHighSurrogate = -1;
    }

    private Row ensureRow(int r) {
        if (r < 0) r = 0;
        if (r >= MAX_ROWS) {
            r = MAX_ROWS - 1;
            active.cursorRow = r;
        }
        ArrayList<Row> rows = active.rows;
        while (rows.size() <= r) rows.add(new Row());
        if (rows.size() > MAX_ROWS) {
            int excess = rows.size() - MAX_ROWS;
            rows.subList(0, excess).clear();
            active.cursorRow = Math.max(0, active.cursorRow - excess);
            if (active.cursorRow >= rows.size()) {
                active.cursorRow = Math.max(0, rows.size() - 1);
            }
        }
        return rows.get(Math.min(r, rows.size() - 1));
    }

    void feed(String s) {
        if (s == null || s.isEmpty()) return;

        int i = 0;
        int len = s.length();

        if (pendingHighSurrogate != -1) {
            char c0 = s.charAt(0);
            if (Character.isLowSurrogate(c0)) {
                int cp = Character.toCodePoint((char) pendingHighSurrogate, c0);
                pendingHighSurrogate = -1;
                handleCodePoint(cp);
                i = 1;
            } else {
                pendingHighSurrogate = -1;
            }
        }

        while (i < len) {
            char ch = s.charAt(i);
            if (Character.isHighSurrogate(ch) && i == len - 1) {
                pendingHighSurrogate = ch;
                break;
            }
            int cp = s.codePointAt(i);
            int charCount = Character.charCount(cp);
            handleCodePoint(cp);
            i += charCount;
        }
    }

    private void handleCodePoint(int cp) {
        if (state == 0) {
            if (cp == 0x1b) {
                state = 1;
            } else {
                putCodePoint(cp);
            }
        } else if (state == 1) {
            if (cp == '[') {
                state = 2;
                csi.setLength(0);
            } else if (cp == ']') {
                state = 3;
                csi.setLength(0);
            } else if (isCharsetDesignator(cp)) {
                state = 4;
            } else {
                state = 0;
            }
        } else if (state == 2) {
            if (cp >= 0x40 && cp <= 0x7E) {
                handleCsi(csi.toString(), (char) cp);
                state = 0;
            } else if (cp != 0x1b) {
                csi.appendCodePoint(cp);
            }
        } else if (state == 3) {
            if (cp == 0x07) {
                state = 0;
            } else if (cp == 0x1b) {
                state = 5;
            }
        } else if (state == 4) {
            state = 0;
        } else if (state == 5) {
            state = 0;
        }
    }

    private static boolean isCharsetDesignator(int cp) {
        return cp == '(' || cp == ')' || cp == '*' || cp == '+' ||
                cp == '-' || cp == '.' || cp == '/' || cp == '#' ||
                cp == ' ' || cp == '%';
    }

    private void putCodePoint(int cp) {
        if (cp == '\r') {
            active.cursorCol = 0;
            active.pendingWrap = false;
            return;
        }
        if (cp == '\n') {
            active.cursorRow++;
            active.cursorCol = 0;
            active.pendingWrap = false;
            ensureRow(active.cursorRow);
            return;
        }
        if (cp == '\b') {
            if (active.pendingWrap) active.pendingWrap = false;
            else if (active.cursorCol > 0) active.cursorCol--;
            return;
        }
        if (cp == '\t') {
            int next = ((active.cursorCol / 8) + 1) * 8;
            active.cursorCol = Math.min(cols - 1, next);
            active.pendingWrap = false;
            return;
        }
        if (cp < 0x20 || cp == 0x7f) return;

        int w = codePointWidth(cp);
        if (w == 0) return;

        if (active.pendingWrap) {
            active.cursorRow++;
            active.cursorCol = 0;
            active.pendingWrap = false;
            ensureRow(active.cursorRow);
        }
        if (wrapEnabled && active.cursorCol + w > cols) {
            active.cursorRow++;
            active.cursorCol = 0;
            ensureRow(active.cursorRow);
        }

        ensureRow(active.cursorRow);
        putCell(active.cursorRow, active.cursorCol, cp, w, currentFg, currentBg);
        active.cursorCol += w;
        active.pendingWrap = wrapEnabled && active.cursorCol >= cols;
    }

    private void putCell(int r, int col, int cp, int cells, int fg, int bg) {
        ArrayList<Row> rows = active.rows;
        while (rows.size() <= r) rows.add(new Row());
        Row row = rows.get(r);
        row.ensure(col + cells);

        if (col > 0 && row.cps[col] == WIDE_CONT) {
            row.cps[col - 1] = 0;
            row.fgs[col - 1] = DEFAULT_FG;
            row.bgs[col - 1] = DEFAULT_BG;
        }
        if (col + 1 < row.cps.length && row.cps[col] > 0 && row.cps[col + 1] == WIDE_CONT) {
            row.cps[col + 1] = 0;
            row.fgs[col + 1] = DEFAULT_FG;
            row.bgs[col + 1] = DEFAULT_BG;
        }

        if (cells == 2) {
            if (col + 2 < row.cps.length && row.cps[col + 1] > 0 && row.cps[col + 2] == WIDE_CONT) {
                row.cps[col + 2] = 0;
                row.fgs[col + 2] = DEFAULT_FG;
                row.bgs[col + 2] = DEFAULT_BG;
            }
            row.cps[col] = cp;
            row.fgs[col] = fg;
            row.bgs[col] = bg;
            row.cps[col + 1] = WIDE_CONT;
            row.fgs[col + 1] = fg;
            row.bgs[col + 1] = bg;
            row.width = Math.max(row.width, col + 2);
        } else {
            row.cps[col] = cp;
            row.fgs[col] = fg;
            row.bgs[col] = bg;
            row.width = Math.max(row.width, col + 1);
        }
    }

    private void truncateRow(Row row, int fromCol) {
        if (fromCol < 0) fromCol = 0;
        int start = Math.min(fromCol, row.width);
        for (int i = start; i < row.width && i < row.cps.length; i++) {
            row.cps[i] = 0;
            row.fgs[i] = DEFAULT_FG;
            row.bgs[i] = DEFAULT_BG;
        }
        row.width = start;
        if (fromCol > 0 && fromCol < row.cps.length && row.cps[fromCol] == WIDE_CONT) {
            row.cps[fromCol - 1] = 0;
            row.fgs[fromCol - 1] = DEFAULT_FG;
            row.bgs[fromCol - 1] = DEFAULT_BG;
            row.width = Math.max(0, Math.min(row.width, fromCol - 1));
        }
    }

    private void clearRange(Row row, int fromCol, int toCol) {
        if (fromCol < 0) fromCol = 0;
        if (toCol > row.width) toCol = row.width;
        for (int i = fromCol; i < toCol && i < row.cps.length; i++) {
            row.cps[i] = 0;
            row.fgs[i] = DEFAULT_FG;
            row.bgs[i] = DEFAULT_BG;
        }
        if (fromCol > 0 && fromCol < row.cps.length && row.cps[fromCol] == WIDE_CONT) {
            row.cps[fromCol - 1] = 0;
            row.fgs[fromCol - 1] = DEFAULT_FG;
            row.bgs[fromCol - 1] = DEFAULT_BG;
        }
    }

    private void setAltScreen(boolean enable) {
        if (enable == inAltScreen) return;
        if (enable) {
            alt.rows.clear();
            alt.cursorRow = 0;
            alt.cursorCol = 0;
            alt.pendingWrap = false;
            active = alt;
            inAltScreen = true;
        } else {
            active = main;
            inAltScreen = false;
        }
    }

    private void handleCsi(String params, char cmd) {
        if (params.startsWith("?")) {
            String p = params.substring(1);
            boolean enable = (cmd == 'h');
            if (cmd == 'h' || cmd == 'l') {
                for (String part : p.split(";")) {
                    int mode = parseIntSafe(part);
                    if (mode == 25) cursorVisible = enable;
                    else if (mode == 7) wrapEnabled = enable;
                    else if (mode == 1049 || mode == 47 || mode == 1047) setAltScreen(enable);
                }
            }
            return;
        }

        if (cmd == 'm') {
            applySgr(params);
            return;
        }

        if (cmd == 'J') {
            int mode = parseIntSafe(params);
            if (params.isEmpty() || mode == 2 || mode == 3) {
                active.rows.clear();
                active.cursorRow = 0;
                active.cursorCol = 0;
                active.pendingWrap = false;
                ensureRow(0);
            } else if (mode == 0) {
                Row r = ensureRow(active.cursorRow);
                truncateRow(r, active.cursorCol);
                while (active.rows.size() > active.cursorRow + 1) {
                    active.rows.remove(active.rows.size() - 1);
                }
            } else if (mode == 1) {
                for (int i = 0; i < active.cursorRow && i < active.rows.size(); i++) {
                    active.rows.set(i, new Row());
                }
                Row r = ensureRow(active.cursorRow);
                clearRange(r, 0, active.cursorCol + 1);
            }
            return;
        }

        if (cmd == 'K') {
            int mode = parseIntSafe(params);
            Row r = ensureRow(active.cursorRow);
            if (params.isEmpty() || mode == 0) truncateRow(r, active.cursorCol);
            else if (mode == 1) clearRange(r, 0, active.cursorCol + 1);
            else if (mode == 2) truncateRow(r, 0);
            return;
        }

        if (cmd == 'H' || cmd == 'f') {
            int r = 1, c = 1;
            if (!params.isEmpty()) {
                String[] parts = params.split(";");
                if (parts.length >= 1 && !parts[0].isEmpty()) r = parseIntSafe(parts[0]);
                if (parts.length >= 2 && !parts[1].isEmpty()) c = parseIntSafe(parts[1]);
            }
            active.cursorRow = Math.max(0, Math.min(r - 1, MAX_ROWS - 1));
            active.cursorCol = Math.max(0, Math.min(c - 1, cols - 1));
            active.pendingWrap = false;
            ensureRow(active.cursorRow);
            return;
        }

        if (cmd == 'A') {
            int n = Math.max(1, parseIntSafe(params));
            active.cursorRow = Math.max(0, active.cursorRow - n);
            active.pendingWrap = false;
        } else if (cmd == 'B') {
            int n = Math.max(1, parseIntSafe(params));
            active.cursorRow = Math.min(MAX_ROWS - 1, active.cursorRow + n);
            active.pendingWrap = false;
            ensureRow(active.cursorRow);
        } else if (cmd == 'C') {
            int n = Math.max(1, parseIntSafe(params));
            int maxCol = wrapEnabled ? cols - 1 : 1023;
            active.cursorCol = Math.min(maxCol, active.cursorCol + n);
            active.pendingWrap = false;
        } else if (cmd == 'D') {
            int n = Math.max(1, parseIntSafe(params));
            active.cursorCol = Math.max(0, active.cursorCol - n);
            active.pendingWrap = false;
        } else if (cmd == 'G') {
            int c = Math.max(1, parseIntSafe(params)) - 1;
            active.cursorCol = Math.max(0, Math.min(c, cols - 1));
            active.pendingWrap = false;
        } else if (cmd == 'd') {
            int r = Math.max(1, parseIntSafe(params)) - 1;
            active.cursorRow = Math.max(0, Math.min(r, MAX_ROWS - 1));
            active.pendingWrap = false;
            ensureRow(active.cursorRow);
        } else if (cmd == 's') {
            savedRow = active.cursorRow;
            savedCol = active.cursorCol;
        } else if (cmd == 'u') {
            active.cursorRow = Math.max(0, Math.min(savedRow, MAX_ROWS - 1));
            active.cursorCol = Math.max(0, Math.min(savedCol, cols - 1));
            active.pendingWrap = false;
            ensureRow(active.cursorRow);
        }
    }

    private void applySgr(String params) {
        if (params == null || params.isEmpty()) params = "0";
        String[] parts = params.split(";", -1);
        int i = 0;
        while (i < parts.length) {
            int code = parseIntSafe(parts[i]);
            if (code == 0) {
                currentFg = DEFAULT_FG;
                currentBg = DEFAULT_BG;
                bold = false;
                i++;
            } else if (code == 1) {
                bold = true;
                i++;
            } else if (code == 22) {
                bold = false;
                i++;
            } else if (code == 39) {
                currentFg = DEFAULT_FG;
                i++;
            } else if (code == 49) {
                currentBg = DEFAULT_BG;
                i++;
            } else if (code >= 30 && code <= 37) {
                currentFg = ansi16(code - 30, bold);
                i++;
            } else if (code >= 90 && code <= 97) {
                currentFg = ansi16(code - 90 + 8, false);
                i++;
            } else if (code >= 40 && code <= 47) {
                currentBg = ansi16(code - 40, false);
                i++;
            } else if (code >= 100 && code <= 107) {
                currentBg = ansi16(code - 100 + 8, false);
                i++;
            } else if (code == 38) {
                if (i + 1 < parts.length) {
                    int mode = parseIntSafe(parts[i + 1]);
                    if (mode == 5 && i + 2 < parts.length) {
                        currentFg = xterm256(parseIntSafe(parts[i + 2]));
                        i += 3;
                    } else if (mode == 2 && i + 4 < parts.length) {
                        currentFg = Color.rgb(
                                clamp255(parseIntSafe(parts[i + 2])),
                                clamp255(parseIntSafe(parts[i + 3])),
                                clamp255(parseIntSafe(parts[i + 4])));
                        i += 5;
                    } else i += 2;
                } else i++;
            } else if (code == 48) {
                if (i + 1 < parts.length) {
                    int mode = parseIntSafe(parts[i + 1]);
                    if (mode == 5 && i + 2 < parts.length) {
                        currentBg = xterm256(parseIntSafe(parts[i + 2]));
                        i += 3;
                    } else if (mode == 2 && i + 4 < parts.length) {
                        currentBg = Color.rgb(
                                clamp255(parseIntSafe(parts[i + 2])),
                                clamp255(parseIntSafe(parts[i + 3])),
                                clamp255(parseIntSafe(parts[i + 4])));
                        i += 5;
                    } else i += 2;
                } else i++;
            } else {
                i++;
            }
        }
    }

    SpannableStringBuilder toSpannable() {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        ArrayList<Row> rows = active.rows;
        int renderRowCount = Math.max(rows.size(), active.cursorRow + 1);
        if (renderRowCount > MAX_ROWS) renderRowCount = MAX_ROWS;

        for (int r = 0; r < renderRowCount; r++) {
            Row row = r < rows.size() ? rows.get(r) : null;
            int renderCols = row != null ? row.width : 0;

            if (cursorVisible && r == active.cursorRow && active.cursorCol >= renderCols) {
                renderCols = active.cursorCol + 1;
            }
            if (wrapEnabled && renderCols > cols) renderCols = cols;

            while (renderCols > 0) {
                int c = renderCols - 1;
                boolean isCur = cursorVisible && r == active.cursorRow && c == active.cursorCol;
                if (isCur) break;
                int cp = (row != null && c < row.cps.length) ? row.cps[c] : 0;
                if (cp != 0) break;
                renderCols--;
            }

            int segStart = sb.length();
            int segFg = -1;
            int segBg = -2;

            for (int c = 0; c < renderCols; c++) {
                int cp = (row != null && c < row.cps.length) ? row.cps[c] : 0;
                int fg = (row != null && c < row.fgs.length) ? row.fgs[c] : DEFAULT_FG;
                int bg = (row != null && c < row.bgs.length) ? row.bgs[c] : DEFAULT_BG;

                boolean isCur = cursorVisible && r == active.cursorRow && c == active.cursorCol;
                if (isCur) {
                    if (cp == WIDE_CONT) continue;
                    fg = Color.BLACK;
                    bg = Color.WHITE;
                    if (cp <= 0) cp = ' ';
                }

                if (cp == WIDE_CONT) continue;
                if (cp == 0) cp = ' ';

                if (fg != segFg || bg != segBg) {
                    flushSegment(sb, segStart, sb.length(), segFg, segBg);
                    segStart = sb.length();
                    segFg = fg;
                    segBg = bg;
                }
                sb.append(new String(Character.toChars(cp)));
            }
            flushSegment(sb, segStart, sb.length(), segFg, segBg);
            sb.append('\n');
        }
        return sb;
    }

    private void flushSegment(SpannableStringBuilder sb, int start, int end, int fg, int bg) {
        if (end <= start) return;
        if (fg != -1 && fg != DEFAULT_FG) {
            sb.setSpan(new ForegroundColorSpan(fg), start, end,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (bg != -2 && bg != DEFAULT_BG && (bg >>> 24) != 0) {
            sb.setSpan(new BackgroundColorSpan(bg), start, end,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    private static int codePointWidth(int cp) {
        if (cp == 0) return 0;
        if (cp < 0x20 || (cp >= 0x7f && cp < 0xa0)) return 0;
        if ((cp >= 0x0300 && cp <= 0x036F)
                || (cp >= 0x1AB0 && cp <= 0x1AFF)
                || (cp >= 0x1DC0 && cp <= 0x1DFF)
                || (cp >= 0x20D0 && cp <= 0x20FF)
                || (cp >= 0xFE20 && cp <= 0xFE2F)
                || (cp >= 0xFE00 && cp <= 0xFE0F)) return 0;
        if ((cp >= 0x1100 && cp <= 0x115F)
                || (cp >= 0x2E80 && cp <= 0xA4CF && cp != 0x303F)
                || (cp >= 0xAC00 && cp <= 0xD7A3)
                || (cp >= 0xF900 && cp <= 0xFAFF)
                || (cp >= 0xFE10 && cp <= 0xFE19)
                || (cp >= 0xFE30 && cp <= 0xFE6F)
                || (cp >= 0xFF00 && cp <= 0xFF60)
                || (cp >= 0xFFE0 && cp <= 0xFFE6)
                || (cp >= 0x1F300 && cp <= 0x1FAFF)
                || (cp >= 0x20000 && cp <= 0x3FFFD)) return 2;
        return 1;
    }

    private static int parseIntSafe(String s) {
        if (s == null || s.isEmpty()) return 0;
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private static int clamp255(int v) {
        return Math.max(0, Math.min(255, v));
    }

    private static int ansi16(int idx, boolean brighten) {
        int[] base = {
                0xFF000000, 0xFFCD3131, 0xFF0DBC79, 0xFFE5E510,
                0xFF2472C8, 0xFFBC3FBC, 0xFF11A8CD, 0xFFE5E5E5
        };
        int[] bright = {
                0xFF666666, 0xFFF14C4C, 0xFF23D18B, 0xFFF5F543,
                0xFF3B8EEA, 0xFFD670D6, 0xFF29B8DB, 0xFFFFFFFF
        };
        if (brighten && idx >= 0 && idx < 8) return bright[idx];
        if (idx >= 0 && idx < 8) return base[idx];
        if (idx >= 8 && idx < 16) return bright[idx - 8];
        return DEFAULT_FG;
    }

    private static int xterm256(int n) {
        if (n < 0) n = 0;
        if (n < 16) return ansi16(n, false);
        if (n < 232) {
            int v = n - 16;
            int r = v / 36;
            int g = (v % 36) / 6;
            int b = v % 6;
            return Color.rgb(level6(r), level6(g), level6(b));
        }
        int gray = 8 + (Math.min(n, 255) - 232) * 10;
        return Color.rgb(gray, gray, gray);
    }

    private static int level6(int level) {
        if (level <= 0) return 0;
        return 55 + level * 40;
    }
}
