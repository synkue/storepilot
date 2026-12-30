package com.storepilot.common.util;

import java.util.ArrayList;
import java.util.List;

public final class CsvUtil {

    private CsvUtil() {}

    public static String escape(String s) {
        if (s == null) return "";
        // 防 CSV 公式注入：对以 = + - @ 开头的文本前置单引号（纯数字负数除外）
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0 && !s.matches("^-?\\d+(\\.\\d+)?$")) {
            s = "'" + s;
        }
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    public static String line(Object... cells) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(escape(cells[i] == null ? "" : String.valueOf(cells[i])));
        }
        return sb.append("\r\n").toString();
    }

    /** 解析一行 CSV（支持双引号包裹与转义） */
    public static List<String> parseLine(String line) {
        List<String> out = new ArrayList<>();
        if (line == null) return out;
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        cur.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    cur.append(c);
                }
            } else if (c == '"') {
                inQuotes = true;
            } else if (c == ',') {
                out.add(cur.toString());
                cur.setLength(0);
            } else if (c == '\r') {
                // skip
            } else {
                cur.append(c);
            }
        }
        out.add(cur.toString());
        return out;
    }
}
