package com.akshit.kodpad;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class TextOps {
    private TextOps() {}

    static String extOf(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || dot == name.length() - 1) return "";
        return name.substring(dot + 1).toLowerCase(Locale.US);
    }

    static String mimeFor(String name) {
        switch (extOf(name)) {
            case "txt": case "log": case "text": return "text/plain";
            case "md": case "markdown": return "text/markdown";
            case "html": case "htm": return "text/html";
            case "css": return "text/css";
            case "csv": return "text/csv";
            case "json": return "application/json";
            case "xml": case "svg": return "application/xml";
            case "js": case "mjs": return "application/javascript";
            default: return "application/octet-stream";
        }
    }

    static String languageOf(String name) {
        switch (extOf(name)) {
            case "txt": case "log": case "text": return "Plain text";
            case "md": case "markdown": return "Markdown";
            case "html": case "htm": return "HTML";
            case "css": return "CSS";
            case "js": case "mjs": return "JavaScript";
            case "ts": return "TypeScript";
            case "json": return "JSON";
            case "php": return "PHP";
            case "java": return "Java";
            case "kt": case "kts": return "Kotlin";
            case "py": return "Python";
            case "c": case "h": return "C";
            case "cpp": case "cc": case "hpp": return "C++";
            case "cs": return "C#";
            case "go": return "Go";
            case "rs": return "Rust";
            case "rb": return "Ruby";
            case "sh": case "bash": return "Shell";
            case "xml": case "svg": return "XML";
            case "yml": case "yaml": return "YAML";
            case "toml": return "TOML";
            case "ini": case "cfg": case "conf": case "properties": return "Config";
            case "sql": return "SQL";
            case "csv": return "CSV";
            case "gradle": return "Gradle";
            case "jks": case "keystore": return "Keystore (binary)";
            default:
                String e = extOf(name);
                return e.isEmpty() ? "Plain text" : e.toUpperCase(Locale.US);
        }
    }

    static boolean isBinaryExt(String name) {
        switch (extOf(name)) {
            case "jks": case "keystore": case "apk": case "dex": case "class":
            case "png": case "jpg": case "jpeg": case "gif": case "webp":
            case "zip": case "jar": case "pdf": case "so": case "exe":
            case "mp3": case "mp4": case "bin": case "dat": case "msd":
                return true;
            default: return false;
        }
    }

    static boolean looksBinary(byte[] b, int len) {
        int n = Math.min(len, 8192);
        for (int i = 0; i < n; i++) if (b[i] == 0) return true;
        return false;
    }

    static int[] lineStarts(CharSequence s) {
        List<Integer> out = new ArrayList<>();
        out.add(0);
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == '\n' && i + 1 <= s.length()) out.add(i + 1);
        }
        int[] a = new int[out.size()];
        for (int i = 0; i < a.length; i++) a[i] = out.get(i);
        return a;
    }

    static int lineOf(int[] starts, int offset) {
        int lo = 0, hi = starts.length - 1, ans = 0;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (starts[mid] <= offset) { ans = mid; lo = mid + 1; }
            else hi = mid - 1;
        }
        return ans + 1;
    }

    static int wordCount(CharSequence s) {
        int words = 0;
        boolean in = false;
        for (int i = 0; i < s.length(); i++) {
            boolean ws = Character.isWhitespace(s.charAt(i));
            if (!ws && !in) words++;
            in = !ws;
        }
        return words;
    }

    private static String fold(String s, boolean caseSensitive) {
        return caseSensitive ? s : s.toLowerCase(Locale.US);
    }





    static String cleanFileName(String name) {
        if (name == null) return "untitled.txt";
        String s = name.trim().replaceAll("[/\\\\:*?\"<>|\\p{Cntrl}]", "_");
        return s.isEmpty() ? "untitled.txt" : s;
    }
}
