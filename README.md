# KodPad

A small code and text editor for Android. I wrote it in plain Java with
no libraries and no Gradle, so the APK stays under 100 KB and the app
does nothing in the background.

Turn on All files access once from the menu and every file saves in the
same place it was opened from. Big files open in pages, so even a
several MB log or data file opens at once and scrolls smoothly.

## Features

- Tabs for editing many files at the same time
- Edits any text or code file: .txt, .md, .html, .css, .js, .json,
  .php, .java, .kt, .py, .c, .cpp, .sh, .xml, .yml, .toml, .ini,
  .log, .csv, .sql and any other extension. Binary files like .key,
  .dat, .msd and .jks also open as text, with a warning.
- Word wrap, line numbers, syntax highlighting
- Four themes (dark, AMOLED, Dracula, light) and accent colours
- Welcome screen with recent files, status bar chips, file-type tab
  colours, optional minimap for long files (off by default, toggle
  in the menu), quick actions above the keyboard
- Find and replace, with regex support and match highlighting
- Auto-indent, indent/outdent, comment toggle
- Undo and redo, go to line, duplicate and delete line
- Encoding (UTF-8, UTF-8 with BOM, ISO-8859-1) and line ending
  (LF/CRLF) conversion
- Recent files, unsaved draft recovery, templates for new files
- Copy all, paste, symbol bar, HTML preview, JSON formatting
- No internet, no ads, no background service

## Build

You need `aapt2`, `d8`, `apksigner`, `zipalign` and a JDK on PATH.
On Termux:

    pkg install aapt aapt2 apksigner d8 openjdk-17 zip unzip

Then:

    bash build.sh

The script downloads a compile-only android.jar into `libs/` the first
time if you do not have an Android SDK. It also creates a signing key
in `keys/release.keystore` if there is none. Keep that key safe and
do not commit it — you need the same key to update the app later.

## Tests

    javac -encoding UTF-8 -d tests/build \
        src/com/akshit/kodpad/TextOps.java tests/TextOpsTest.java
    java -cp tests/build com.akshit.kodpad.TextOpsTest

## License

MIT — see [LICENSE](LICENSE).
