package com.akshit.kodpad;

import java.nio.charset.StandardCharsets;

public class TextOpsTest {
    private static int passed = 0;

    private static void eq(Object actual, Object expected, String what) {
        if (actual == null ? expected != null : !actual.equals(expected)) {
            throw new AssertionError(what + ": expected <" + expected + "> got <" + actual + ">");
        }
        passed++;
    }

    public static void main(String[] args) {
        eq(TextOps.extOf("index.PHP"), "php", "ext php");
        eq(TextOps.extOf(".gitignore"), "", "ext dotfile");
        eq(TextOps.extOf("noext"), "", "ext none");
        eq(TextOps.mimeFor("a.html"), "text/html", "mime html");
        eq(TextOps.mimeFor("a.php"), "application/octet-stream", "mime php keeps name");
        eq(TextOps.mimeFor("a.json"), "application/json", "mime json");
        eq(TextOps.languageOf("Main.java"), "Java", "lang java");
        eq(TextOps.languageOf("x.jks"), "Keystore (binary)", "lang jks");
        eq(TextOps.isBinaryExt("key.jks"), true, "jks binary");
        eq(TextOps.isBinaryExt("a.md"), false, "md text");
        eq(TextOps.looksBinary(new byte[]{65, 0, 66}, 3), true, "NUL binary");
        eq(TextOps.looksBinary("hello".getBytes(StandardCharsets.UTF_8), 5), false, "text ok");

        int[] starts = TextOps.lineStarts("ab\ncd\n\nef");
        eq(starts.length, 4, "line count");
        eq(TextOps.lineOf(starts, 0), 1, "line of 0");
        eq(TextOps.lineOf(starts, 4), 2, "line of 4");
        eq(TextOps.lineOf(starts, 7), 4, "line of 7");
        eq(TextOps.wordCount("  one two\nthree  "), 3, "words");
        eq(TextOps.wordCount(""), 0, "words empty");



        eq(TextOps.cleanFileName(" a/b:c.txt "), "a_b_c.txt", "clean name");
        eq(TextOps.cleanFileName("   "), "untitled.txt", "clean empty");

        System.out.println("TextOpsTest: " + passed + " checks passed");
    }
}
