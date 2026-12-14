package com.akshit.kodpad;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.Spannable;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    private static final int REQ_OPEN = 1, REQ_CREATE = 2, REQ_GRANT = 3;
    private static final int MAX_BYTES = 10 * 1024 * 1024;

    private SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private LinearLayout root, topBar, tabBar, findBar, bottomBar, pageBar;
    private LinearLayout statusBar, quickBar, welcome;
    private FrameLayout mainArea;
    private MinimapView minimap;
    private String themeName = "dark";
    private int accentChoice;
    private TextView pageLabel;
    private TextView statusLnChip;
    private TextView fileLabel, subLabel, findCount;
    private static class Tab {
        Uri uri;
        String name = "untitled.txt";
        String text = "";
        boolean dirty;
        String encoding = "UTF-8";
        boolean hasBom;
        int cursor;
        int pageLine;
    }

    private final List<Tab> tabs = new ArrayList<>();
    private int activeTab = 0;
    private CodeEdit editor;
    private FrameLayout editorHolder;
    private ScrollView editorScroll;
    private Boolean containerWrap;
    private EditText findInput, replaceInput;
    private Button findCaseBtn, findRegexBtn;
    private final List<Button> plainButtons = new ArrayList<>();
    private final List<Button> mutedButtons = new ArrayList<>();
    private final List<ImageButton> iconButtons = new ArrayList<>();
    private final List<ImageButton> dimIconButtons = new ArrayList<>();
    private final List<View> dividerViews = new ArrayList<>();
    private final List<TextView> mutedLabels = new ArrayList<>();

    private boolean dark, wrap, lineNumbers, highlight, caseSensitive, regexFind;
    private boolean showMinimap;
    private String pendingIndent;
    private int pendingIndentPos;
    private float fontSize;

    private String currentName = "untitled.txt";
    private Uri currentUri;
    private boolean dirty, loading, hasBom, largeFile, linesDirty;
    private boolean paged;
    private String fullText = "";
    private int pageStart, pageEnd, pageStartLine, totalLines;
    private String encoding = "UTF-8";
    private String pendingSaveAsName;
    private boolean retrySaveAfterAccess;

    private final ArrayDeque<String> undoStack = new ArrayDeque<>();
    private final ArrayDeque<String> redoStack = new ArrayDeque<>();
    private String lastSnapshot = "";

    private int cBg, cEditorBg, cSurface, cAlt, cText, cMuted, cAccent, cGutter, cLineNo;
    private int cDivider, cCurrentLine;
    private int cKeyword, cString, cComment, cNumber, cTag;

    private static final Pattern P_KEYWORD = Pattern.compile(
            "\\b(public|private|protected|static|final|void|int|long|double|float|boolean|char|"
            + "class|interface|extends|implements|new|return|if|else|for|while|do|switch|case|"
            + "break|continue|try|catch|finally|throw|throws|import|package|function|var|let|const|"
            + "async|await|def|print|echo|foreach|as|in|of|from|include|require|namespace|use|"
            + "true|false|null|None|True|False|this|self|super|fn|mut|struct|enum|val|object|when)\\b");
    private static final Pattern P_NUMBER = Pattern.compile("\\b\\d+(\\.\\d+)?\\b");
    private static final Pattern P_TAG = Pattern.compile("</?[A-Za-z][^>\\n]*>");
    private static final Pattern P_STRING = Pattern.compile(
            "\"(\\\\.|[^\"\\\\\\n])*\"|'(\\\\.|[^'\\\\\\n])*'|`(\\\\.|[^`\\\\])*`");
    private static final Pattern P_COMMENT = Pattern.compile(
            "//[^\\n]*|/\\*[\\s\\S]*?\\*/|<!--[\\s\\S]*?-->");
    private static final Pattern P_HASH_COMMENT = Pattern.compile("(?m)^[ \\t]*#[^\\n]*");

    private int dp(float v) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("kodpad", MODE_PRIVATE);
        themeName = prefs.getString("theme", "dark");
        accentChoice = prefs.getInt("accent", 0);
        dark = !themeName.equals("light");
        wrap = prefs.getBoolean("wrap", true);
        lineNumbers = prefs.getBoolean("lineNumbers", true);
        showMinimap = prefs.getBoolean("minimap", false);
        highlight = prefs.getBoolean("highlight", true);
        fontSize = prefs.getFloat("fontSize", 15f);
        buildUi();
        applyTheme();
        applySettings();
        lastSnapshot = "";
        tabs.add(new Tab());
        rebuildTabBar();
        if (!handleIntent(getIntent(), true)) restoreDraft();
        updateLabels();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent, false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (retrySaveAfterAccess) {
            retrySaveAfterAccess = false;
            if (hasAllFilesAccess()) {
                save();
            } else {
                toast("All files access is still off");
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveDraft();
    }

    @Override
    public void onBackPressed() {
        if (findBar.getVisibility() == View.VISIBLE) {
            findBar.setVisibility(View.GONE);
        } else if (dirty) {
            new AlertDialog.Builder(this)
                    .setTitle("Unsaved changes")
                    .setMessage("Save before leaving?")
                    .setPositiveButton("Save", (d, w) -> { save(); })
                    .setNegativeButton("Discard", (d, w) -> { dirty = false; clearDraft(); finish(); })
                    .setNeutralButton("Cancel", null)
                    .show();
        } else {
            super.onBackPressed();
        }
    }

    private Button btn(String label, boolean muted, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(10), dp(6), dp(10), dp(6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(2), dp(2), dp(2), dp(2));
        b.setLayoutParams(lp);
        b.setOnClickListener(click);
        (muted ? mutedButtons : plainButtons).add(b);
        return b;
    }

    private ImageButton iconBtn(int iconRes, String desc, boolean dim,
                                View.OnClickListener click) {
        ImageButton b = new ImageButton(this);
        b.setImageResource(iconRes);
        b.setContentDescription(desc);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setPadding(dp(9), dp(9), dp(9), dp(9));
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(42)));
        b.setOnClickListener(click);
        (dim ? dimIconButtons : iconButtons).add(b);
        return b;
    }

    private TextView label(String text, float size, boolean bold, boolean muted) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        if (muted) mutedLabels.add(t);
        return t;
    }

    private void buildUi() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(16), dp(10), dp(6), dp(4));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        fileLabel = label(currentName, 17, true, false);
        fileLabel.setSingleLine(true);
        subLabel = label("", 12.5f, false, true);
        subLabel.setSingleLine(true);
        titles.addView(fileLabel);
        titles.addView(subLabel);
        topBar.addView(titles, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        topBar.addView(iconBtn(R.drawable.ic_undo, "Undo", true, v -> undo()));
        topBar.addView(iconBtn(R.drawable.ic_redo, "Redo", true, v -> redo()));
        topBar.addView(iconBtn(R.drawable.ic_search, "Find and replace", false, v -> {
            findBar.setVisibility(findBar.getVisibility() == View.VISIBLE
                    ? View.GONE : View.VISIBLE);
            if (findBar.getVisibility() == View.VISIBLE) {
                findInput.requestFocus();
                updateFindCount();
            }
        }));
        ImageButton saveBtn = iconBtn(R.drawable.ic_save, "Save", false, v -> save());
        saveBtn.setOnLongClickListener(v -> { saveAs(); return true; });
        topBar.addView(saveBtn);
        topBar.addView(iconBtn(R.drawable.ic_more, "More options", false, this::showMenu));
        root.addView(topBar);

        tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setGravity(Gravity.CENTER_VERTICAL);
        tabBar.setPadding(dp(10), dp(6), dp(10), dp(8));
        HorizontalScrollView tabScroll = new HorizontalScrollView(this);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabScroll.addView(tabBar);
        root.addView(tabScroll);
        View tabDivider = new View(this);
        tabDivider.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.6f))));
        dividerViews.add(tabDivider);
        root.addView(tabDivider);

        findBar = new LinearLayout(this);
        findBar.setOrientation(LinearLayout.VERTICAL);
        findBar.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams findLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        findLp.setMargins(dp(12), dp(8), dp(12), dp(4));
        findBar.setLayoutParams(findLp);
        findBar.setVisibility(View.GONE);
        LinearLayout row1 = new LinearLayout(this);
        row1.setGravity(Gravity.CENTER_VERTICAL);
        findInput = new EditText(this);
        findInput.setHint("Find");
        findInput.setSingleLine(true);
        findInput.setTextSize(14);
        row1.addView(findInput, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        findCount = label("", 12, false, true);
        findCount.setPadding(dp(6), 0, dp(2), 0);
        row1.addView(findCount);
        findCaseBtn = btn("Aa", false, v -> {
            caseSensitive = !caseSensitive;
            applyTheme();
            updateFindCount();
        });
        row1.addView(findCaseBtn);
        findRegexBtn = btn(".*", false, v -> {
            regexFind = !regexFind;
            applyTheme();
            updateFindCount();
            toast(regexFind ? "Regex find on" : "Regex find off");
        });
        row1.addView(findRegexBtn);
        row1.addView(btn("↑", false, v -> findStep(false)));
        row1.addView(btn("↓", false, v -> findStep(true)));
        row1.addView(btn("✕", false, v -> findBar.setVisibility(View.GONE)));
        findBar.addView(row1);
        LinearLayout row2 = new LinearLayout(this);
        row2.setGravity(Gravity.CENTER_VERTICAL);
        replaceInput = new EditText(this);
        replaceInput.setHint("Replace with");
        replaceInput.setSingleLine(true);
        replaceInput.setTextSize(14);
        row2.addView(replaceInput, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row2.addView(btn("Replace", false, v -> replaceOne()));
        row2.addView(btn("Replace all", false, v -> replaceAll()));
        findBar.addView(row2);
        root.addView(findBar);
        TextWatcher findWatcher = new SimpleWatcher(this::updateFindCount);
        findInput.addTextChangedListener(findWatcher);

        editor = new CodeEdit(this);
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setTypeface(Typeface.MONOSPACE);
        editor.setSingleLine(false);
        editor.setHint("Start typing");
        editor.setIncludeFontPadding(false);
        editor.setPadding(dp(12), dp(8), dp(12), dp(48));
        editor.onSelectionMoved = this::updateStatus;
        editorHolder = new FrameLayout(this);
        mainArea = new FrameLayout(this);
        mainArea.addView(editorHolder, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        minimap = new MinimapView(this);
        FrameLayout.LayoutParams minimapLp = new FrameLayout.LayoutParams(
                dp(26), ViewGroup.LayoutParams.MATCH_PARENT);
        minimapLp.gravity = Gravity.END;
        minimap.setLayoutParams(minimapLp);
        minimap.setVisibility(View.GONE);
        minimap.onScrub = () -> {
            if (editorScroll != null) {
                int range = Math.max(0, editor.getHeight()
                        - editorScroll.getHeight());
                editorScroll.scrollTo(0, (int) (range * minimap.scrubFraction));
            }
        };
        mainArea.addView(minimap);
        welcome = buildWelcome();
        mainArea.addView(welcome, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(mainArea, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        rebuildEditorContainer();
        editor.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                if (!loading && c == 1 && a < s.length() && s.charAt(a) == '\n') {
                    int lineStart = a;
                    while (lineStart > 0 && s.charAt(lineStart - 1) != '\n') {
                        lineStart--;
                    }
                    StringBuilder indent = new StringBuilder();
                    for (int i = lineStart; i < a; i++) {
                        char ch = s.charAt(i);
                        if (ch == ' ' || ch == '\t') indent.append(ch);
                        else break;
                    }
                    String prev = s.subSequence(lineStart, a).toString().trim();
                    if (prev.endsWith("{") || prev.endsWith("(")
                            || prev.endsWith("[") || prev.endsWith(":")) {
                        indent.append("    ");
                    }
                    pendingIndent = indent.toString();
                    pendingIndentPos = a + 1;
                }
                if (b > 0) linesDirty = true;
                for (int i = a; i < a + c && i < s.length(); i++) {
                    if (s.charAt(i) == '\n') { linesDirty = true; break; }
                }
            }
            @Override public void afterTextChanged(Editable s) {
                if (linesDirty || loading) {
                    editor.refreshLineStarts();
                    linesDirty = false;
                }
                if (loading) return;
                if (pendingIndent != null && !pendingIndent.isEmpty()) {
                    String insert = pendingIndent;
                    int at = Math.min(pendingIndentPos, s.length());
                    pendingIndent = null;
                    s.insert(at, insert);
                    editor.setSelection(at + insert.length());
                    return;
                }
                pendingIndent = null;
                dirty = true;
                updateLabels();
                handler.removeCallbacks(undoCommit);
                handler.postDelayed(undoCommit, 700);
                scheduleHighlight();
            }
        });

        pageBar = new LinearLayout(this);
        pageBar.setOrientation(LinearLayout.HORIZONTAL);
        pageBar.setGravity(Gravity.CENTER_VERTICAL);
        pageBar.setPadding(dp(6), dp(2), dp(6), dp(2));
        pageBar.setVisibility(View.GONE);
        pageBar.addView(btn("‹ Prev", false, v -> prevPage()));
        pageLabel = label("", 13, false, true);
        pageLabel.setGravity(Gravity.CENTER);
        pageLabel.setOnClickListener(v -> goToPage());
        pageBar.addView(pageLabel, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        pageBar.addView(btn("Next ›", false, v -> nextPage()));
        root.addView(pageBar);

        quickBar = new LinearLayout(this);
        quickBar.setOrientation(LinearLayout.HORIZONTAL);
        quickBar.setGravity(Gravity.CENTER_VERTICAL);
        quickBar.setPadding(dp(10), dp(4), dp(10), dp(4));
        quickBar.setVisibility(View.GONE);
        String[][] quickActions = {
                {"Comment", "comment"}, {"Indent", "indent"},
                {"Outdent", "outdent"}, {"Duplicate", "dup"},
                {"Select all", "all"}};
        for (String[] action : quickActions) {
            Button b = btn(action[0], false, v -> {
                switch (action[1]) {
                    case "comment": toggleComment(); break;
                    case "indent": indentSelection(false); break;
                    case "outdent": indentSelection(true); break;
                    case "dup": duplicateLine(); break;
                    case "all": editor.selectAll(); break;
                    default: break;
                }
            });
            b.setTextSize(13.5f);
            quickBar.addView(b);
        }
        HorizontalScrollView quickScroll = new HorizontalScrollView(this);
        quickScroll.setHorizontalScrollBarEnabled(false);
        quickScroll.addView(quickBar);
        root.addView(quickScroll);

        statusBar = new LinearLayout(this);
        statusBar.setOrientation(LinearLayout.HORIZONTAL);
        statusBar.setGravity(Gravity.CENTER_VERTICAL);
        statusBar.setPadding(dp(8), dp(4), dp(8), dp(4));
        HorizontalScrollView statusScroll = new HorizontalScrollView(this);
        statusScroll.setHorizontalScrollBarEnabled(false);
        statusScroll.addView(statusBar);
        root.addView(statusScroll);

        View bottomDivider = new View(this);
        bottomDivider.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.6f))));
        dividerViews.add(bottomDivider);
        root.addView(bottomDivider);
        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);
        bottomBar.setPadding(dp(6), dp(2), dp(6), dp(2));
        bottomBar.addView(iconBtn(R.drawable.ic_copy, "Copy all", false, v -> copyAll()));
        bottomBar.addView(iconBtn(R.drawable.ic_paste, "Paste", false, v -> paste()));
        View sep = new View(this);
        LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(
                Math.max(1, dp(0.6f)), dp(24));
        sepLp.setMargins(dp(6), 0, dp(6), 0);
        sep.setLayoutParams(sepLp);
        dividerViews.add(sep);
        bottomBar.addView(sep);
        HorizontalScrollView symbolsScroll = new HorizontalScrollView(this);
        symbolsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout symbols = new LinearLayout(this);
        symbols.setOrientation(LinearLayout.HORIZONTAL);
        symbols.setGravity(Gravity.CENTER_VERTICAL);
        String[] syms = {"⇥", "←", "→", "{", "}", "(", ")", "[", "]", ";", ":", "=",
                "<", ">", "\"", "'", "/", "\\", "$", "#", "@", "!", "&", "|",
                "_", "-", "+", "*", ".", ","};
        for (String s : syms) {
            Button b = btn(s, true, v -> insertSymbol(s));
            b.setTextSize(16);
            b.setPadding(dp(13), dp(8), dp(13), dp(8));
            symbols.addView(b);
        }
        symbolsScroll.addView(symbols);
        bottomBar.addView(symbolsScroll, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(bottomBar);

        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            android.graphics.Rect visible = new android.graphics.Rect();
            root.getWindowVisibleDisplayFrame(visible);
            int hidden = root.getRootView().getHeight() - visible.bottom;
            boolean keyboard = hidden > dp(160);
            quickBar.setVisibility(keyboard && welcome.getVisibility() != View.VISIBLE
                    ? View.VISIBLE : View.GONE);
            updateMinimap();
        });
        setContentView(root);
    }

    private GradientDrawable rounded(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(9));
        return g;
    }

    private void applyTheme() {
        switch (themeName) {
            case "amoled":
                cBg = 0xFF000000; cEditorBg = 0xFF000000; cSurface = 0xFF000000;
                cAlt = 0xFF1A1A1A; cText = 0xFFF2F2F2; cMuted = 0xFF9A9A9A;
                cAccent = 0xFF7DD3FC; cGutter = 0xFF000000; cLineNo = 0xFF666666;
                cDivider = 0xFF222222; cCurrentLine = 0xFF111111;
                cKeyword = 0xFFC084FC; cString = 0xFF86EFAC; cComment = 0xFF64748B;
                cNumber = 0xFFF472B6; cTag = 0xFF38BDF8;
                break;
            case "dracula":
                cBg = 0xFF282A36; cEditorBg = 0xFF282A36; cSurface = 0xFF282A36;
                cAlt = 0xFF3A3D4E; cText = 0xFFF8F8F2; cMuted = 0xFF9AA0B5;
                cAccent = 0xFFFF79C6; cGutter = 0xFF282A36; cLineNo = 0xFF6272A4;
                cDivider = 0xFF44475A; cCurrentLine = 0xFF343746;
                cKeyword = 0xFFFF79C6; cString = 0xFFF1FA8C; cComment = 0xFF6272A4;
                cNumber = 0xFFBD93F9; cTag = 0xFF8BE9FD;
                break;
            case "light":
                cBg = 0xFFFFFFFF; cEditorBg = 0xFFFFFFFF; cSurface = 0xFFFFFFFF;
                cAlt = 0xFFEEF0F3; cText = 0xFF17171C; cMuted = 0xFF6B7280;
                cAccent = 0xFF0D9488; cGutter = 0xFFFFFFFF; cLineNo = 0xFF9CA3AF;
                cDivider = 0xFFE5E7EB; cCurrentLine = 0xFFF3F4F6;
                cKeyword = 0xFF7C3AED; cString = 0xFF15803D; cComment = 0xFF94A3B8;
                cNumber = 0xFFDB2777; cTag = 0xFF0369A1;
                break;
            default:
                cBg = 0xFF0E0E12; cEditorBg = 0xFF0E0E12; cSurface = 0xFF0E0E12;
                cAlt = 0xFF23232C; cText = 0xFFE8E8EC; cMuted = 0xFF8A8A96;
                cAccent = 0xFF2DD4BF; cGutter = 0xFF0E0E12; cLineNo = 0xFF6E6E7A;
                cDivider = 0xFF26262F; cCurrentLine = 0xFF191922;
                cKeyword = 0xFFC084FC; cString = 0xFF86EFAC; cComment = 0xFF64748B;
                cNumber = 0xFFF472B6; cTag = 0xFF38BDF8;
                break;
        }
        int[] accents = {0, 0xFF38BDF8, 0xFFC084FC, 0xFFF472B6, 0xFFFBBF24};
        if (accentChoice > 0 && accentChoice < accents.length) {
            cAccent = accents[accentChoice];
        }
        dark = !themeName.equals("light");
        root.setBackgroundColor(cBg);
        topBar.setBackgroundColor(cSurface);
        tabBar.setBackgroundColor(cSurface);
        GradientDrawable findBg = new GradientDrawable();
        findBg.setColor(dark ? 0xFF17171F : 0xFFFFFFFF);
        if (themeName.equals("dracula")) findBg.setColor(0xFF343746);
        findBg.setCornerRadius(dp(18));
        findBg.setStroke(Math.max(1, dp(0.6f)), cDivider);
        findBar.setBackground(findBg);
        if (statusBar != null) statusBar.setBackgroundColor(cSurface);
        if (quickBar != null) quickBar.setBackgroundColor(cSurface);
        if (welcome != null) refreshWelcome();
        if (minimap != null) {
            minimap.viewColor = cAccent;
            minimap.barColor = cDivider;
            minimap.invalidate();
        }
        rebuildStatusBar();
        bottomBar.setBackgroundColor(cSurface);
        if (pageBar != null) pageBar.setBackgroundColor(cSurface);
        fileLabel.setTextColor(cText);
        for (TextView t : mutedLabels) t.setTextColor(cMuted);
        for (View v : dividerViews) v.setBackgroundColor(cDivider);
        for (ImageButton b : iconButtons) b.setColorFilter(cText);
        for (ImageButton b : dimIconButtons) b.setColorFilter(cMuted);
        for (Button b : plainButtons) {
            boolean active = (b == findCaseBtn && caseSensitive)
                    || (b == findRegexBtn && regexFind);
            b.setBackground(active ? rounded(cAlt) : null);
            b.setTextColor(active ? cAccent : cText);
        }
        for (Button b : mutedButtons) {
            b.setBackground(null);
            b.setTextColor(cMuted);
        }
        editor.setBackgroundColor(cEditorBg);
        editor.setTextColor(cText);
        editor.setHintTextColor(cMuted);
        editor.setHighlightColor((cAccent & 0x00FFFFFF) | 0x44000000);
        editor.gutterColor = cGutter;
        editor.lineNumberColor = cLineNo;
        editor.dividerColor = cDivider;
        editor.currentLineColor = cCurrentLine;
        editor.invalidate();
        for (EditText e : new EditText[]{findInput, replaceInput}) {
            e.setTextColor(cText);
            e.setHintTextColor(cMuted);
            e.setBackground(rounded(cAlt));
            e.setPadding(dp(10), dp(7), dp(10), dp(7));
        }
        getWindow().setStatusBarColor(cSurface);
        getWindow().setNavigationBarColor(cSurface);
        scheduleHighlight();
    }

    private void rebuildEditorContainer() {
        if (containerWrap != null && containerWrap == wrap) return;
        containerWrap = wrap;
        if (editor.getParent() != null) {
            ((ViewGroup) editor.getParent()).removeView(editor);
        }
        editorHolder.removeAllViews();
        editorScroll = null;
        if (wrap) {
            editorScroll = new ScrollView(this);
            editorScroll.setFillViewport(true);
            editorScroll.setVerticalScrollBarEnabled(true);
            editor.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            editorScroll.addView(editor);
            editorHolder.addView(editorScroll, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            editor.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            editorHolder.addView(editor);
        }
    }

    private void applySettings() {
        rebuildEditorContainer();
        editor.showLineNumbers = lineNumbers;
        editor.setHorizontallyScrolling(!wrap);
        editor.setHorizontalScrollBarEnabled(!wrap);
        editor.setVerticalScrollBarEnabled(true);
        editor.setTextSize(fontSize);
        editor.refreshLineStarts();
        editor.invalidate();
        prefs.edit()
                .putBoolean("dark", dark)
                .putString("theme", themeName)
                .putInt("accent", accentChoice)
                .putBoolean("wrap", wrap)
                .putBoolean("lineNumbers", lineNumbers)
                .putBoolean("minimap", showMinimap)
                .putBoolean("highlight", highlight)
                .putFloat("fontSize", fontSize)
                .apply();
    }

    private void updateLabels() {
        fileLabel.setText(currentName);
        rebuildTabBar();
        rebuildStatusBar();
        updateWelcome();
        updateMinimap();
        updateStatus();
    }

    private void syncActiveTab() {
        if (tabs.isEmpty()) return;
        Tab tab = tabs.get(activeTab);
        tab.uri = currentUri;
        tab.name = currentName;
        tab.text = currentFullText();
        tab.dirty = dirty;
        tab.encoding = encoding;
        tab.hasBom = hasBom;
        tab.cursor = Math.max(0, editor.getSelectionStart());
        tab.pageLine = paged ? pageStartLine : 0;
    }

    private void activateTab(int index) {
        if (index < 0 || index >= tabs.size()) return;
        syncActiveTab();
        activeTab = index;
        Tab tab = tabs.get(index);
        currentUri = tab.uri;
        currentName = tab.name;
        encoding = tab.encoding;
        hasBom = tab.hasBom;
        setEditorText(tab.text);
        dirty = tab.dirty;
        if (paged && tab.pageLine > 0) jumpToLine(tab.pageLine + 1);
        int at = Math.min(tab.cursor, editor.getText().length());
        editor.setSelection(at);
        updateLabels();
        editor.requestFocus();
    }

    private void closeTab(int index) {
        if (index < 0 || index >= tabs.size()) return;
        syncActiveTab();
        Tab tab = tabs.get(index);
        Runnable close = () -> {
            boolean wasActive = index == activeTab;
            tabs.remove(index);
            if (tabs.isEmpty()) {
                tabs.add(new Tab());
                activeTab = 0;
                Tab fresh = tabs.get(0);
                currentUri = null;
                currentName = fresh.name;
                encoding = "UTF-8";
                hasBom = false;
                setEditorText("");
                dirty = false;
                updateLabels();
                return;
            }
            if (wasActive) {
                activeTab = Math.min(index, tabs.size() - 1);
                Tab next = tabs.get(activeTab);
                currentUri = next.uri;
                currentName = next.name;
                encoding = next.encoding;
                hasBom = next.hasBom;
                setEditorText(next.text);
                dirty = next.dirty;
                if (paged && next.pageLine > 0) jumpToLine(next.pageLine + 1);
                updateLabels();
            } else {
                if (index < activeTab) activeTab--;
                rebuildTabBar();
            }
        };
        if (tab.dirty) {
            new AlertDialog.Builder(this)
                    .setTitle("Unsaved changes")
                    .setMessage("Close " + tab.name + " without saving?")
                    .setPositiveButton("Close", (d, w) -> close.run())
                    .setNegativeButton("Cancel", null)
                    .show();
        } else {
            close.run();
        }
    }

    private void rebuildTabBar() {
        if (tabBar == null) return;
        tabBar.removeAllViews();
        for (int i = 0; i < tabs.size(); i++) {
            final int index = i;
            Tab tab = tabs.get(i);
            boolean active = i == activeTab;
            String name = active ? currentName : tab.name;
            boolean tabDirty = active ? dirty : tab.dirty;
            LinearLayout chip = new LinearLayout(this);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(dp(12), dp(5), dp(4), dp(5));
            chip.setBackground(rounded(active ? cAlt : cBg));
            View dot = new View(this);
            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            dotBg.setColor(tabColor(name));
            dot.setBackground(dotBg);
            LinearLayout.LayoutParams dotLp =
                    new LinearLayout.LayoutParams(dp(8), dp(8));
            dotLp.setMargins(0, 0, dp(7), 0);
            dot.setLayoutParams(dotLp);
            chip.addView(dot);
            TextView label = new TextView(this);
            label.setText(name + (tabDirty ? "  •" : ""));
            label.setTextSize(13.5f);
            label.setSingleLine(true);
            label.setTextColor(active ? cText : cMuted);
            chip.addView(label);
            TextView close = new TextView(this);
            close.setText("×");
            close.setTextSize(16);
            close.setTextColor(cMuted);
            close.setPadding(dp(8), 0, dp(6), 0);
            close.setOnClickListener(v -> closeTab(index));
            chip.addView(close);
            chip.setOnClickListener(v -> {
                if (index != activeTab) activateTab(index);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, dp(6), 0);
            tabBar.addView(chip, lp);
        }
        TextView plus = new TextView(this);
        plus.setText("+");
        plus.setTextSize(20);
        plus.setTextColor(cMuted);
        plus.setPadding(dp(8), dp(2), dp(8), dp(2));
        plus.setOnClickListener(v -> showTemplates());
        tabBar.addView(plus);
    }

    private void updateStatus() {
        if (editor == null || subLabel == null) return;
        int sel = Math.max(0, editor.getSelectionStart());
        int[] starts = editor.lineStarts();
        int line = TextOps.lineOf(starts, sel);
        int col = sel - starts[line - 1] + 1;
        String where = "Ln " + (line + (paged ? pageStartLine : 0))
                + ", Col " + col;
        subLabel.setText(TextOps.languageOf(currentName) + "   " + where);
        if (statusLnChip != null) statusLnChip.setText(where);
        updateMinimap();
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private static class SimpleWatcher implements TextWatcher {
        private final Runnable r;
        SimpleWatcher(Runnable r) { this.r = r; }
        @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
        @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
        @Override public void afterTextChanged(Editable s) { r.run(); }
    }

    private int tabColor(String name) {
        switch (TextOps.extOf(name)) {
            case "php": return 0xFF818CF8;
            case "css": return 0xFF38BDF8;
            case "html": case "htm": return 0xFFF97316;
            case "js": case "ts": return 0xFFFACC15;
            case "json": return 0xFFFBBF24;
            case "py": return 0xFF4ADE80;
            case "java": case "kt": case "kts": return 0xFFF472B6;
            case "md": return 0xFF94A3B8;
            case "xml": case "yml": case "yaml": return 0xFF2DD4BF;
            default: return cAccent;
        }
    }

    private TextView statusChip(String text, boolean accent, Runnable action) {
        TextView chip = new TextView(this);
        chip.setText(text);
        chip.setTextSize(12);
        chip.setSingleLine(true);
        chip.setTextColor(accent ? cAccent : cText);
        chip.setBackground(rounded(cAlt));
        chip.setPadding(dp(10), dp(4), dp(10), dp(4));
        if (action != null) chip.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, dp(6), 0);
        chip.setLayoutParams(lp);
        return chip;
    }

    private void rebuildStatusBar() {
        if (statusBar == null) return;
        statusBar.removeAllViews();
        statusLnChip = statusChip("Ln 1, Col 1", false, this::goToLine);
        statusBar.addView(statusLnChip);
        statusBar.addView(statusChip(encoding + (hasBom ? " + BOM" : ""), false,
                this::showEncoding));
        statusBar.addView(statusChip(lineEndingName(currentFullText()), false,
                this::showEncoding));
        statusBar.addView(statusChip(wrap ? "Wrap on" : "Wrap off", wrap, () -> {
            wrap = !wrap;
            applySettings();
            rebuildStatusBar();
        }));
        statusBar.addView(statusChip(TextOps.languageOf(currentName), false, null));
        if (paged) {
            int page = pageStartLine / 300 + 1;
            int pages = Math.max(1, (totalLines + 299) / 300);
            statusBar.addView(statusChip("Page " + page + "/" + pages, true,
                    this::goToPage));
        }
    }

    private void updateMinimap() {
        if (minimap == null || editor == null) return;
        int[] starts = editor.lineStarts();
        boolean show = showMinimap && starts.length > 120
                && welcome.getVisibility() != View.VISIBLE;
        minimap.setVisibility(show ? View.VISIBLE : View.GONE);
        int pad = show ? dp(30) : 0;
        if (editorHolder.getPaddingRight() != pad) {
            editorHolder.setPadding(0, 0, pad, 0);
        }
        minimap.setBackgroundColor((cSurface & 0x00FFFFFF) | 0xCC000000);
        if (!show) return;
        int[] lengths = new int[starts.length];
        CharSequence text = editor.getText();
        for (int i = 0; i < starts.length; i++) {
            int end = i + 1 < starts.length ? starts[i + 1] : text.length();
            lengths[i] = Math.max(0, end - starts[i]);
        }
        minimap.lineLengths = lengths;
        if (editorScroll != null && editor.getHeight() > 0) {
            minimap.viewTop = (float) editorScroll.getScrollY()
                    / editor.getHeight();
            minimap.viewHeight = (float) editorScroll.getHeight()
                    / editor.getHeight();
        } else {
            minimap.viewTop = 0f;
            minimap.viewHeight = 1f;
        }
        minimap.invalidate();
    }

    private LinearLayout buildWelcome() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(36), dp(48), dp(36), dp(24));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_launcher_foreground);
        LinearLayout.LayoutParams logoLp =
                new LinearLayout.LayoutParams(dp(96), dp(96));
        logoLp.setMargins(0, 0, 0, dp(14));
        logo.setLayoutParams(logoLp);
        box.addView(logo);
        TextView title = new TextView(this);
        title.setText("KodPad");
        title.setTextSize(32);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        box.addView(title);
        TextView tagline = new TextView(this);
        tagline.setText("Small editor, big files");
        tagline.setTextSize(14);
        tagline.setGravity(Gravity.CENTER);
        tagline.setPadding(0, dp(4), 0, dp(28));
        box.addView(tagline);
        Button newBtn = new Button(this);
        newBtn.setText("New file");
        newBtn.setAllCaps(false);
        newBtn.setTextSize(16);
        newBtn.setOnClickListener(v -> showTemplates());
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        btnLp.setMargins(0, 0, 0, dp(12));
        newBtn.setLayoutParams(btnLp);
        box.addView(newBtn);
        Button openBtn = new Button(this);
        openBtn.setText("Open file");
        openBtn.setAllCaps(false);
        openBtn.setTextSize(16);
        openBtn.setOnClickListener(v -> pickOpenFile());
        openBtn.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        box.addView(openBtn);
        TextView recentHead = new TextView(this);
        recentHead.setText("RECENT");
        recentHead.setTextSize(11);
        recentHead.setTypeface(Typeface.DEFAULT_BOLD);
        recentHead.setLetterSpacing(0.12f);
        recentHead.setPadding(0, dp(26), 0, dp(8));
        box.addView(recentHead);
        LinearLayout recentBox = new LinearLayout(this);
        recentBox.setOrientation(LinearLayout.VERTICAL);
        recentBox.setTag("recentBox");
        box.addView(recentBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        box.setTag(new Object[]{title, tagline, newBtn, openBtn, recentHead});
        return box;
    }

    private void refreshWelcome() {
        if (welcome == null) return;
        welcome.setBackgroundColor(cBg);
        Object[] parts = (Object[]) welcome.getTag();
        ((TextView) parts[0]).setTextColor(cText);
        ((TextView) parts[1]).setTextColor(cMuted);
        Button newBtn = (Button) parts[2];
        newBtn.setBackground(rounded(cAccent));
        newBtn.setTextColor(0xFF0E0E12);
        Button openBtn = (Button) parts[3];
        openBtn.setBackground(rounded(cAlt));
        openBtn.setTextColor(cText);
        ((TextView) parts[4]).setTextColor(cAccent);
        LinearLayout recentBox = (LinearLayout) welcome.findViewWithTag("recentBox");
        recentBox.removeAllViews();
        List<String> entries = recentEntries();
        if (entries.isEmpty()) {
            TextView none = new TextView(this);
            none.setText("No recent files yet");
            none.setTextColor(cMuted);
            none.setTextSize(13.5f);
            recentBox.addView(none);
        }
        for (int i = 0; i < Math.min(4, entries.size()); i++) {
            String entry = entries.get(i);
            String name = entry.substring(0, entry.indexOf('\t'));
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(14), dp(12), dp(14), dp(12));
            GradientDrawable cardBg = new GradientDrawable();
            cardBg.setColor(dark ? 0xFF17171F : 0xFFF7F7F9);
            cardBg.setCornerRadius(dp(14));
            cardBg.setStroke(Math.max(1, dp(0.6f)), cDivider);
            card.setBackground(cardBg);
            View dot = new View(this);
            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            dotBg.setColor(tabColor(name));
            dot.setBackground(dotBg);
            LinearLayout.LayoutParams dotLp =
                    new LinearLayout.LayoutParams(dp(10), dp(10));
            dotLp.setMargins(0, 0, dp(12), 0);
            dot.setLayoutParams(dotLp);
            card.addView(dot);
            TextView label = new TextView(this);
            label.setText(name);
            label.setTextSize(15);
            label.setTextColor(cText);
            label.setSingleLine(true);
            card.addView(label);
            card.setOnClickListener(v -> openUri(
                    Uri.parse(entry.substring(entry.indexOf('\t') + 1))));
            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            cardLp.setMargins(0, 0, 0, dp(8));
            recentBox.addView(card, cardLp);
        }
    }

    private void updateWelcome() {
        if (welcome == null) return;
        boolean show = tabs.size() == 1 && currentUri == null && !dirty
                && editor.getText().length() == 0;
        welcome.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) refreshWelcome();
    }

    private void showThemes() {
        Dialog dialog = new Dialog(this);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(dark ? 0xFF17171F : 0xFFFFFFFF);
        bg.setCornerRadius(dp(18));
        bg.setStroke(Math.max(1, dp(0.6f)), cDivider);
        card.setBackground(bg);
        card.setPadding(dp(18), dp(16), dp(18), dp(18));
        TextView head = new TextView(this);
        head.setText("THEME");
        head.setTextSize(11);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setLetterSpacing(0.12f);
        head.setTextColor(cAccent);
        card.addView(head);
        String[][] themes = {
                {"dark", "KodPad Dark"}, {"amoled", "AMOLED"},
                {"dracula", "Dracula"}, {"light", "Light"}};
        int[] themeBg = {0xFF0E0E12, 0xFF000000, 0xFF282A36, 0xFFFFFFFF};
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(12), 0, dp(6));
        for (int i = 0; i < themes.length; i++) {
            final String name = themes[i][0];
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            View preview = new View(this);
            GradientDrawable previewBg = new GradientDrawable();
            previewBg.setColor(themeBg[i]);
            previewBg.setCornerRadius(dp(12));
            previewBg.setStroke(dp(2), themeName.equals(name)
                    ? cAccent : cDivider);
            preview.setBackground(previewBg);
            preview.setLayoutParams(new LinearLayout.LayoutParams(dp(58), dp(76)));
            cell.addView(preview);
            TextView label = new TextView(this);
            label.setText(themes[i][1]);
            label.setTextSize(11.5f);
            label.setTextColor(cText);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0, dp(6), 0, 0);
            cell.addView(label);
            cell.setOnClickListener(v -> {
                themeName = name;
                applyTheme();
                applySettings();
                dialog.dismiss();
                showThemes();
            });
            LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            row.addView(cell, cellLp);
        }
        card.addView(row);
        TextView accentHead = new TextView(this);
        accentHead.setText("ACCENT");
        accentHead.setTextSize(11);
        accentHead.setTypeface(Typeface.DEFAULT_BOLD);
        accentHead.setLetterSpacing(0.12f);
        accentHead.setTextColor(cAccent);
        accentHead.setPadding(0, dp(14), 0, dp(10));
        card.addView(accentHead);
        LinearLayout accentRow = new LinearLayout(this);
        accentRow.setOrientation(LinearLayout.HORIZONTAL);
        int[] accentColors = {0xFF2DD4BF, 0xFF38BDF8, 0xFFC084FC,
                0xFFF472B6, 0xFFFBBF24};
        for (int i = 0; i < accentColors.length; i++) {
            final int choice = i;
            View circle = new View(this);
            GradientDrawable circleBg = new GradientDrawable();
            circleBg.setShape(GradientDrawable.OVAL);
            circleBg.setColor(accentColors[i]);
            if (accentChoice == choice) {
                circleBg.setStroke(dp(3), cText);
            }
            circle.setBackground(circleBg);
            LinearLayout.LayoutParams circleLp =
                    new LinearLayout.LayoutParams(dp(36), dp(36));
            circleLp.setMargins(0, 0, dp(14), 0);
            circle.setLayoutParams(circleLp);
            circle.setOnClickListener(v -> {
                accentChoice = choice;
                applyTheme();
                applySettings();
                dialog.dismiss();
                showThemes();
            });
            accentRow.addView(circle);
        }
        card.addView(accentRow);
        dialog.setContentView(card);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(0x00000000));
            dialog.getWindow().setLayout(
                    (int) (getResources().getDisplayMetrics().widthPixels * 0.9f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dialog.show();
    }

    private interface SheetAction { void run(int index); }

    private void showSheet(String title, String[] labels, boolean[] checked,
                           SheetAction action) {
        Dialog dialog = new Dialog(this);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(dark ? 0xFF17171F : 0xFFFFFFFF);
        bg.setCornerRadius(dp(14));
        card.setBackground(bg);
        card.setPadding(dp(6), dp(6), dp(6), dp(6));
        if (title != null) {
            TextView head = new TextView(this);
            head.setText(title);
            head.setTextSize(13);
            head.setTextColor(cMuted);
            head.setPadding(dp(12), dp(4), dp(12), dp(6));
            card.addView(head);
        }
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(9), dp(12), dp(9));
            TextView text = new TextView(this);
            text.setText(labels[i]);
            text.setTextSize(14.5f);
            text.setTextColor(cText);
            row.addView(text, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (checked != null && checked[i]) {
                TextView tick = new TextView(this);
                tick.setText("✓");
                tick.setTextSize(16);
                tick.setTextColor(cAccent);
                row.addView(tick);
            }
            row.setOnClickListener(v -> {
                dialog.dismiss();
                action.run(index);
            });
            list.addView(row);
            if (i < labels.length - 1) {
                View line = new View(this);
                line.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.6f))));
                line.setBackgroundColor(cDivider);
                list.addView(line);
            }
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        int maxHeight = (int) (getResources().getDisplayMetrics().heightPixels
                * 0.62f);
        card.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                labels.length > 10 ? maxHeight
                        : ViewGroup.LayoutParams.WRAP_CONTENT));
        dialog.setContentView(card);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(0x00000000));
            int width = Math.min(dp(300),
                    (int) (getResources().getDisplayMetrics().widthPixels * 0.86f));
            dialog.getWindow().setLayout(width,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            dialog.getWindow().setGravity(
                    Gravity.TOP | Gravity.END);
            android.view.WindowManager.LayoutParams params =
                    dialog.getWindow().getAttributes();
            params.x = dp(8);
            params.y = dp(52);
            dialog.getWindow().setAttributes(params);
        }
        dialog.show();
    }

    private View menuIcon(int res) {
        ImageView icon = new ImageView(this);
        icon.setImageResource(res);
        icon.setColorFilter(cAccent);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(20), dp(20));
        lp.setMargins(0, 0, dp(14), 0);
        icon.setLayoutParams(lp);
        return icon;
    }

    private LinearLayout menuRow(int iconRes, String label) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(10), dp(14), dp(10));
        row.addView(menuIcon(iconRes));
        TextView text = new TextView(this);
        text.setText(label);
        text.setTextSize(15);
        text.setTextColor(cText);
        row.addView(text, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    private void styleToggle(FrameLayout toggle, View knob, boolean on) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(on ? cAccent : cAlt);
        bg.setCornerRadius(dp(12));
        toggle.setBackground(bg);
        GradientDrawable knobBg = new GradientDrawable();
        knobBg.setShape(GradientDrawable.OVAL);
        knobBg.setColor(on ? 0xFF0E0E12 : cMuted);
        knob.setBackground(knobBg);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(18), dp(18));
        lp.gravity = Gravity.CENTER_VERTICAL
                | (on ? Gravity.END : Gravity.START);
        lp.setMargins(dp(3), 0, dp(3), 0);
        knob.setLayoutParams(lp);
    }

    private void addToggleRow(LinearLayout list, int iconRes, String label,
                              boolean initial, java.util.function.Consumer<Boolean> onChange) {
        LinearLayout row = menuRow(iconRes, label);
        FrameLayout toggle = new FrameLayout(this);
        toggle.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(24)));
        View knob = new View(this);
        toggle.addView(knob);
        boolean[] state = {initial};
        styleToggle(toggle, knob, state[0]);
        row.addView(toggle);
        row.setOnClickListener(v -> {
            state[0] = !state[0];
            styleToggle(toggle, knob, state[0]);
            onChange.accept(state[0]);
        });
        list.addView(row);
    }

    private void addActionRow(LinearLayout list, Dialog dialog, int iconRes,
                              String label, Runnable action) {
        LinearLayout row = menuRow(iconRes, label);
        row.setOnClickListener(v -> {
            dialog.dismiss();
            action.run();
        });
        list.addView(row);
    }

    private void addSection(LinearLayout list, String title, boolean first) {
        if (!first) {
            View line = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.6f)));
            lp.setMargins(dp(14), dp(6), dp(14), dp(2));
            line.setLayoutParams(lp);
            line.setBackgroundColor(cDivider);
            list.addView(line);
        }
        TextView head = new TextView(this);
        head.setText(title);
        head.setTextSize(11);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setLetterSpacing(0.12f);
        head.setTextColor(cAccent);
        head.setPadding(dp(14), dp(10), dp(14), dp(4));
        list.addView(head);
    }

    private void showMenu(View anchor) {
        Dialog dialog = new Dialog(this);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(dark ? 0xFF17171F : 0xFFFFFFFF);
        bg.setCornerRadius(dp(18));
        bg.setStroke(Math.max(1, dp(0.6f)), cDivider);
        card.setBackground(bg);
        card.setPadding(dp(4), dp(6), dp(4), dp(8));

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        addSection(list, "FILE", true);
        addActionRow(list, dialog, R.drawable.ic_new, "New file",
                this::showTemplates);
        addActionRow(list, dialog, R.drawable.ic_open, "Open file",
                this::pickOpenFile);
        addActionRow(list, dialog, R.drawable.ic_save, "Save as…", this::saveAs);
        addActionRow(list, dialog, R.drawable.ic_rename, "Rename file", this::rename);
        addActionRow(list, dialog, R.drawable.ic_recent, "Recent files", this::showRecent);

        addSection(list, "EDIT", false);
        addActionRow(list, dialog, R.drawable.ic_search, "Find & replace", () -> {
            findBar.setVisibility(View.VISIBLE);
            findInput.requestFocus();
            updateFindCount();
        });
        addActionRow(list, dialog, R.drawable.ic_goto, "Go to line", this::goToLine);
        addActionRow(list, dialog, R.drawable.ic_dup, "Duplicate line", this::duplicateLine);
        addActionRow(list, dialog, R.drawable.ic_delete, "Delete line", this::deleteLine);
        addActionRow(list, dialog, R.drawable.ic_select, "Select all",
                () -> editor.selectAll());
        addActionRow(list, dialog, R.drawable.ic_json, "Format JSON", this::formatJson);
        addActionRow(list, dialog, R.drawable.ic_preview, "Preview HTML", this::previewHtml);
        addActionRow(list, dialog, R.drawable.ic_share, "Share text", this::shareText);
        addActionRow(list, dialog, R.drawable.ic_comment, "Comment toggle",
                this::toggleComment);
        addActionRow(list, dialog, R.drawable.ic_indent, "Indent",
                () -> indentSelection(false));
        addActionRow(list, dialog, R.drawable.ic_outdent, "Outdent",
                () -> indentSelection(true));

        addSection(list, "VIEW", false);
        addToggleRow(list, R.drawable.ic_moon, "Dark mode", dark, on -> {
            themeName = on ? "dark" : "light";
            dark = on;
            applyTheme();
            applySettings();
            dialog.dismiss();
            showMenu(anchor);
        });
        addToggleRow(list, R.drawable.ic_wrap, "Word wrap", wrap, on -> {
            wrap = on;
            applySettings();
        });
        addToggleRow(list, R.drawable.ic_hash, "Line numbers", lineNumbers, on -> {
            lineNumbers = on;
            applySettings();
        });
        addToggleRow(list, R.drawable.ic_lines, "Minimap", showMinimap, on -> {
            showMinimap = on;
            applySettings();
            updateMinimap();
        });
        addToggleRow(list, R.drawable.ic_highlight, "Syntax highlighting", highlight,
                on -> {
                    highlight = on;
                    applySettings();
                    scheduleHighlight();
                });
        LinearLayout fontRow = menuRow(R.drawable.ic_font, "Font size");
        TextView smaller = new TextView(this);
        smaller.setText("A−");
        smaller.setTextSize(15);
        smaller.setTextColor(cMuted);
        smaller.setPadding(dp(10), dp(4), dp(10), dp(4));
        smaller.setOnClickListener(v -> {
            fontSize = Math.max(10f, fontSize - 1f);
            applySettings();
        });
        TextView bigger = new TextView(this);
        bigger.setText("A+");
        bigger.setTextSize(15);
        bigger.setTextColor(cText);
        bigger.setPadding(dp(10), dp(4), dp(6), dp(4));
        bigger.setOnClickListener(v -> {
            fontSize = Math.min(26f, fontSize + 1f);
            applySettings();
        });
        fontRow.addView(smaller);
        fontRow.addView(bigger);
        list.addView(fontRow);

        addActionRow(list, dialog, R.drawable.ic_moon, "Theme & accent",
                this::showThemes);

        addSection(list, "MORE", false);
        addActionRow(list, dialog, R.drawable.ic_info, "File info", this::fileInfo);
        addActionRow(list, dialog, R.drawable.ic_encoding,
                "Encoding & line endings", this::showEncoding);
        addActionRow(list, dialog, R.drawable.ic_access,
                "All files access: " + (hasAllFilesAccess() ? "On" : "Off"),
                () -> requestAllFilesAccess(false));
        addActionRow(list, dialog, R.drawable.ic_info, "About KodPad", this::about);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        int maxHeight = (int) (getResources().getDisplayMetrics().heightPixels
                * 0.72f);
        card.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, maxHeight));
        dialog.setContentView(card);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(0x00000000));
            int width = Math.min(dp(310),
                    (int) (getResources().getDisplayMetrics().widthPixels * 0.88f));
            dialog.getWindow().setLayout(width,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            dialog.getWindow().setGravity(Gravity.TOP | Gravity.END);
            android.view.WindowManager.LayoutParams params =
                    dialog.getWindow().getAttributes();
            params.x = dp(8);
            params.y = dp(52);
            dialog.getWindow().setAttributes(params);
        }
        dialog.show();
    }

    private void fileInfo() {
        String text = currentFullText();
        new AlertDialog.Builder(this)
                .setTitle(currentName)
                .setMessage("Type: " + TextOps.languageOf(currentName)
                        + "\nLines: " + (paged ? totalLines
                                : editor.lineStarts().length)
                        + "\nCharacters: " + text.length()
                        + "\nWords: " + TextOps.wordCount(text)
                        + "\nEncoding: " + encoding + (hasBom ? " with BOM" : "")
                        + "\nLine endings: " + lineEndingName(text)
                        + "\nState: " + (dirty ? "Unsaved changes" : "Saved"))
                .setPositiveButton("OK", null)
                .show();
    }

    private void about() {
        new AlertDialog.Builder(this)
                .setTitle("KodPad 1.2")
                .setMessage("A tiny code & text editor.\n\n"
                        + "Edits any text/code file: .txt .md .html .css .js .json .php "
                        + ".java .kt .py .c .cpp .sh .xml .yml .toml .ini .log .csv .sql "
                        + "and any other extension. Binary files like .key, .dat, "
                        + ".msd and .jks also open as text, with a warning.\n\n"
                        + "No internet, no background service — zero battery use "
                        + "when closed. With All files access on, files save in "
                        + "the same place they were opened from.\n\n"
                        + "Tips: long-press the save icon for Save As. Copy all and Paste are at "
                        + "the bottom left. The symbol strip inserts brackets in pairs.")
                .setPositiveButton("OK", null)
                .show();
    }

    private static final String[][] TEMPLATES = {
            {"Blank text (.txt)", "untitled.txt", ""},
            {"Markdown (.md)", "untitled.md", "# Title\n\n"},
            {"HTML page (.html)", "index.html",
                    "<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n<meta charset=\"UTF-8\">\n"
                    + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n"
                    + "<title>Page</title>\n</head>\n<body>\n\n</body>\n</html>\n"},
            {"CSS (.css)", "style.css", "body {\n    margin: 0;\n    font-family: sans-serif;\n}\n"},
            {"JavaScript (.js)", "script.js", "// JavaScript\n\n"},
            {"JSON (.json)", "data.json", "{\n    \"key\": \"value\"\n}\n"},
            {"PHP (.php)", "index.php", "<?php\n\n?>\n"},
            {"Python (.py)", "main.py", "# Python\n\n"},
            {"Java (.java)", "Main.java",
                    "public class Main {\n    public static void main(String[] args) {\n\n    }\n}\n"},
            {"Shell script (.sh)", "script.sh", "#!/bin/sh\n\n"},
            {"XML (.xml)", "data.xml", "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<root>\n\n</root>\n"},
            {"YAML (.yml)", "config.yml", "key: value\n"},
    };

    private void showTemplates() {
        String[] names = new String[TEMPLATES.length];
        for (int i = 0; i < TEMPLATES.length; i++) names[i] = TEMPLATES[i][0];
        showSheet("New file", names, null, which -> {
            syncActiveTab();
            Tab tab = new Tab();
            tab.name = TEMPLATES[which][1];
            tab.text = TEMPLATES[which][2];
            tab.dirty = !TEMPLATES[which][2].isEmpty();
            boolean reuseBlank = tabs.size() == 1 && !dirty && currentUri == null
                    && editor.getText().length() == 0;
            if (reuseBlank) {
                tabs.set(0, tab);
                activeTab = 0;
            } else {
                tabs.add(tab);
                activeTab = tabs.size() - 1;
            }
            currentUri = null;
            currentName = tab.name;
            hasBom = false;
            encoding = "UTF-8";
            setEditorText(tab.text);
            dirty = tab.dirty;
            updateLabels();
            editor.requestFocus();
        });
    }

    private void setEditorText(String text) {
        largeFile = text.length() > 100000;
        paged = largeFile;
        undoStack.clear();
        redoStack.clear();
        if (paged) {
            fullText = text;
            totalLines = countLines(text);
            showPage(0, 0, 0);
            pageBar.setVisibility(View.VISIBLE);
        } else {
            fullText = "";
            pageStart = pageEnd = pageStartLine = 0;
            editor.lineOffset = 0;
            pageBar.setVisibility(View.GONE);
            loading = true;
            editor.setText(text);
            editor.setSelection(0);
            loading = false;
            lastSnapshot = text;
            editor.refreshLineStarts();
        }
        applySettings();
        scheduleHighlight();
        updateStatus();
    }

    private int countLines(String text) {
        int lines = 1;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') lines++;
        }
        return lines;
    }

    private int pageEndFor(int start) {
        int lines = 0;
        int i = start;
        int limit = Math.min(fullText.length(), start + 12000);
        while (i < limit) {
            if (fullText.charAt(i) == '\n') {
                lines++;
                if (lines >= 300) return i + 1;
            }
            i++;
        }
        if (i >= fullText.length()) return fullText.length();
        int nl = fullText.indexOf('\n', i);
        return nl < 0 ? fullText.length() : nl + 1;
    }

    private void showPage(int start, int startLine, int cursor) {
        pageStart = start;
        pageStartLine = startLine;
        pageEnd = pageEndFor(start);
        String page = fullText.substring(pageStart, pageEnd);
        loading = true;
        editor.setText(page);
        editor.setSelection(Math.max(0, Math.min(cursor, page.length())));
        loading = false;
        undoStack.clear();
        redoStack.clear();
        lastSnapshot = page;
        editor.lineOffset = startLine;
        editor.refreshLineStarts();
        if (editorScroll != null) {
            editorScroll.post(() -> editorScroll.scrollTo(0, 0));
        }
        updatePageLabel();
        updateStatus();
    }

    private void syncPage() {
        if (!paged) return;
        String page = editor.getText().toString();
        fullText = fullText.substring(0, pageStart) + page
                + fullText.substring(pageEnd);
        pageEnd = pageStart + page.length();
    }

    private String currentFullText() {
        if (!paged) return editor.getText().toString();
        syncPage();
        return fullText;
    }

    private void updatePageLabel() {
        if (!paged) return;
        int page = pageStartLine / 300 + 1;
        int pages = Math.max(1, (totalLines + 299) / 300);
        int shown = countLines(editor.getText().toString());
        if (editor.getText().length() > 0
                && editor.getText().charAt(editor.getText().length() - 1) == '\n') {
            shown--;
        }
        pageLabel.setText("Page " + page + " / " + pages
                + "   ·   Lines " + (pageStartLine + 1) + "–"
                + Math.min(totalLines, pageStartLine + Math.max(1, shown))
                + " of " + totalLines);
    }

    private void nextPage() {
        if (!paged) return;
        syncPage();
        if (pageEnd >= fullText.length()) { toast("Last page"); return; }
        int lines = countLines(editor.getText().toString());
        if (editor.getText().length() > 0
                && editor.getText().charAt(editor.getText().length() - 1) == '\n') {
            lines--;
        }
        showPage(pageEnd, pageStartLine + Math.max(1, lines), 0);
        editor.requestFocus();
    }

    private void prevPage() {
        if (!paged) return;
        syncPage();
        if (pageStart <= 0) { toast("First page"); return; }
        int start = pageStart;
        int lines = 0;
        int i = start - 1;
        if (i >= 0 && fullText.charAt(i) == '\n') i--;
        while (i >= 0 && lines < 300 && start - i <= 12000) {
            if (fullText.charAt(i) == '\n') {
                lines++;
                if (lines >= 300) break;
            }
            i--;
        }
        int newStart = i < 0 ? 0 : i + 1;
        int skipped = 0;
        for (int j = newStart; j < pageStart; j++) {
            if (fullText.charAt(j) == '\n') skipped++;
        }
        showPage(newStart, Math.max(0, pageStartLine - skipped), 0);
        editor.requestFocus();
    }

    private void goToPage() {
        if (!paged) return;
        int pages = Math.max(1, (totalLines + 299) / 300);
        promptText("Go to page", "Page number (1–" + pages + ")", "",
                InputType.TYPE_CLASS_NUMBER, value -> {
                    try {
                        int page = Integer.parseInt(value.trim());
                        page = Math.max(1, Math.min(page, pages));
                        jumpToLine((page - 1) * 300 + 1);
                    } catch (NumberFormatException ex) {
                        toast("Enter a page number");
                    }
                });
    }

    private void jumpToLine(int line) {
        syncPage();
        int target = Math.max(1, Math.min(line, totalLines));
        int offset = 0;
        int current = 1;
        while (current < target) {
            int nl = fullText.indexOf('\n', offset);
            if (nl < 0) break;
            offset = nl + 1;
            current++;
        }
        int pageLine = ((target - 1) / 300) * 300;
        int start = offset;
        int back = target - 1 - pageLine;
        while (back > 0 && start > 0) {
            int nl = fullText.lastIndexOf('\n', start - 2);
            start = nl < 0 ? 0 : nl + 1;
            back--;
        }
        showPage(start, pageLine, offset - start);
        editor.requestFocus();
    }

    private void jumpToOffset(int offset, int selectLength) {
        syncPage();
        int line = 1;
        for (int i = 0; i < offset && i < fullText.length(); i++) {
            if (fullText.charAt(i) == '\n') line++;
        }
        jumpToLine(line);
        int at = offset - pageStart;
        if (at >= 0 && at + selectLength <= editor.getText().length()) {
            editor.setSelection(at, at + selectLength);
            editor.post(() -> editor.bringPointIntoView(at));
        }
        updateStatus();
    }

    private Pattern findPattern() {
        String needle = findInput.getText().toString();
        if (needle.isEmpty()) return null;
        int flags = caseSensitive ? 0
                : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
        try {
            return Pattern.compile(regexFind ? needle : Pattern.quote(needle), flags);
        } catch (Exception ex) {
            return null;
        }
    }

    private void clearFindHighlights() {
        Editable text = editor.getText();
        for (BackgroundColorSpan span
                : text.getSpans(0, text.length(), BackgroundColorSpan.class)) {
            text.removeSpan(span);
        }
    }

    private void highlightMatches(Pattern pattern) {
        clearFindHighlights();
        if (pattern == null || findBar.getVisibility() != View.VISIBLE) return;
        Editable text = editor.getText();
        Matcher matcher = pattern.matcher(text);
        int budget = 500;
        int color = (cAccent & 0x00FFFFFF) | 0x55000000;
        while (budget > 0 && matcher.find()) {
            if (matcher.end() > matcher.start()) {
                text.setSpan(new BackgroundColorSpan(color),
                        matcher.start(), matcher.end(),
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                budget--;
            }
        }
    }

    private void updateFindCount() {
        String needle = findInput.getText().toString();
        if (needle.isEmpty()) {
            findCount.setText("");
            clearFindHighlights();
            return;
        }
        Pattern pattern = findPattern();
        if (pattern == null) {
            findCount.setText("Bad regex");
            clearFindHighlights();
            return;
        }
        Matcher matcher = pattern.matcher(currentFullText());
        int n = 0;
        while (matcher.find()) n++;
        findCount.setText(n + (n == 1 ? " match" : " matches"));
        highlightMatches(pattern);
    }

    private void findStep(boolean forward) {
        Pattern pattern = findPattern();
        if (pattern == null) {
            if (!findInput.getText().toString().isEmpty()) toast("Bad regex");
            return;
        }
        String full = currentFullText();
        int from = (paged ? pageStart : 0) + (forward
                ? editor.getSelectionEnd() : editor.getSelectionStart());
        int foundAt = -1;
        int foundEnd = -1;
        Matcher matcher = pattern.matcher(full);
        if (forward) {
            if (matcher.find(from)) {
                foundAt = matcher.start();
                foundEnd = matcher.end();
            } else if (matcher.find(0)) {
                foundAt = matcher.start();
                foundEnd = matcher.end();
            }
        } else {
            int lastAt = -1;
            int lastEnd = -1;
            while (matcher.find()) {
                if (matcher.start() < from) {
                    foundAt = matcher.start();
                    foundEnd = matcher.end();
                }
                lastAt = matcher.start();
                lastEnd = matcher.end();
            }
            if (foundAt < 0) {
                foundAt = lastAt;
                foundEnd = lastEnd;
            }
        }
        if (foundAt < 0) { toast("Not found"); return; }
        editor.requestFocus();
        if (paged) {
            jumpToOffset(foundAt, Math.max(0, foundEnd - foundAt));
        } else {
            editor.setSelection(foundAt, foundEnd);
            final int target = foundAt;
            editor.post(() -> editor.bringPointIntoView(target));
            updateStatus();
        }
    }

    private String replacementText() {
        String replacement = replaceInput.getText().toString();
        return regexFind ? replacement
                : Matcher.quoteReplacement(replacement);
    }

    private void replaceOne() {
        Pattern pattern = findPattern();
        if (pattern == null) return;
        int s = editor.getSelectionStart(), e = editor.getSelectionEnd();
        String selected = editor.getText().subSequence(s, e).toString();
        if (!pattern.matcher(selected).matches()) {
            findStep(true);
            return;
        }
        pushUndoNow();
        String replaced;
        try {
            replaced = pattern.matcher(selected)
                    .replaceFirst(replacementText());
        } catch (Exception ex) {
            toast("Bad replacement");
            return;
        }
        editor.getText().replace(s, e, replaced);
        lastSnapshot = editor.getText().toString();
        editor.setSelection(s + replaced.length());
        findStep(true);
        updateFindCount();
    }

    private void replaceAll() {
        Pattern pattern = findPattern();
        if (pattern == null) return;
        String full = currentFullText();
        Matcher counter = pattern.matcher(full);
        int count = 0;
        while (counter.find()) count++;
        if (count == 0) { toast("Not found"); return; }
        String result;
        try {
            result = pattern.matcher(full).replaceAll(replacementText());
        } catch (Exception ex) {
            toast("Bad replacement");
            return;
        }
        if (paged) {
            fullText = result;
            totalLines = countLines(fullText);
            dirty = true;
            showPage(Math.min(pageStart, fullText.length()), pageStartLine, 0);
        } else {
            pushUndoNow();
            int cursor = Math.min(editor.getSelectionStart(), result.length());
            loading = true;
            editor.setText(result);
            loading = false;
            editor.setSelection(cursor);
            dirty = true;
            lastSnapshot = result;
            editor.refreshLineStarts();
            scheduleHighlight();
        }
        updateLabels();
        updateFindCount();
        toast("Replaced " + count + (count == 1 ? " match" : " matches"));
    }

    private int[] selectionLines() {
        int s = Math.min(editor.getSelectionStart(), editor.getSelectionEnd());
        int e = Math.max(editor.getSelectionStart(), editor.getSelectionEnd());
        int[] starts = editor.lineStarts();
        int first = TextOps.lineOf(starts, s);
        int last = TextOps.lineOf(starts, Math.max(s, e - 1));
        return new int[]{first, last};
    }

    private void indentSelection(boolean outdent) {
        pushUndoNow();
        Editable text = editor.getText();
        int[] range = selectionLines();
        int[] starts = editor.lineStarts();
        int shift = 0;
        for (int line = range[1]; line >= range[0]; line--) {
            int at = starts[line - 1];
            if (outdent) {
                int remove = 0;
                while (remove < 4 && at + remove < text.length()
                        && text.charAt(at + remove) == ' ') {
                    remove++;
                }
                if (remove == 0 && at < text.length() && text.charAt(at) == '\t') {
                    remove = 1;
                }
                if (remove > 0) {
                    text.delete(at, at + remove);
                    shift -= remove;
                }
            } else {
                text.insert(at, "    ");
                shift += 4;
            }
        }
        dirty = true;
        lastSnapshot = text.toString();
        editor.refreshLineStarts();
        int s = Math.max(0, Math.min(editor.getSelectionStart() + shift,
                text.length()));
        editor.setSelection(s);
        updateLabels();
    }

    private String commentPrefix() {
        switch (TextOps.extOf(currentName)) {
            case "py": case "sh": case "bash": case "yml": case "yaml":
            case "toml": case "ini": case "cfg": case "conf": case "rb":
            case "pl": case "properties":
                return "#";
            case "sql": case "lua":
                return "--";
            case "html": case "htm": case "xml": case "svg":
                return "<!--";
            case "css":
                return "/*";
            default:
                return "//";
        }
    }

    private void toggleComment() {
        pushUndoNow();
        Editable text = editor.getText();
        int[] range = selectionLines();
        int[] starts = editor.lineStarts();
        String prefix = commentPrefix();
        String suffix = prefix.equals("<!--") ? " -->"
                : prefix.equals("/*") ? " */" : "";
        boolean allCommented = true;
        for (int line = range[0]; line <= range[1]; line++) {
            int at = starts[line - 1];
            int end = line < starts.length ? starts[line] : text.length();
            String content = text.subSequence(at, end).toString().trim();
            if (!content.isEmpty() && !content.startsWith(prefix)) {
                allCommented = false;
                break;
            }
        }
        for (int line = range[1]; line >= range[0]; line--) {
            int at = starts[line - 1];
            int end = line < starts.length ? starts[line] : text.length();
            String content = text.subSequence(at, end).toString();
            if (content.trim().isEmpty()) continue;
            int indent = 0;
            while (indent < content.length()
                    && (content.charAt(indent) == ' '
                    || content.charAt(indent) == '\t')) {
                indent++;
            }
            if (allCommented) {
                int remove = prefix.length();
                if (at + indent + remove < text.length()
                        && text.charAt(at + indent + remove) == ' ') {
                    remove++;
                }
                text.delete(at + indent, at + indent + remove);
                if (!suffix.isEmpty()) {
                    String now = text.subSequence(at,
                            line < starts.length
                                    ? Math.min(starts[line], text.length())
                                    : text.length()).toString();
                    int suffixAt = now.lastIndexOf(suffix.trim());
                    if (suffixAt >= 0) {
                        int from = at + suffixAt;
                        if (from > at && text.charAt(from - 1) == ' ') from--;
                        text.delete(from, at + suffixAt + suffix.trim().length());
                    }
                }
            } else {
                text.insert(at + indent, prefix + " ");
                if (!suffix.isEmpty()) {
                    int lineEnd = end + prefix.length() + 1;
                    if (lineEnd > 0 && text.charAt(lineEnd - 1) == '\n') {
                        lineEnd--;
                    }
                    text.insert(Math.min(lineEnd, text.length()), suffix);
                }
            }
        }
        dirty = true;
        lastSnapshot = text.toString();
        editor.refreshLineStarts();
        updateLabels();
    }

    private String lineEndingName(String text) {
        boolean crlf = text.contains("\r\n");
        boolean lf = text.replace("\r\n", "").contains("\n");
        if (crlf && lf) return "Mixed";
        return crlf ? "CRLF" : "LF";
    }

    private void showEncoding() {
        String text = currentFullText();
        String[] labels = {
                "UTF-8", "UTF-8 with BOM", "ISO-8859-1",
                "Line endings: LF", "Line endings: CRLF"};
        boolean[] checked = new boolean[labels.length];
        checked[0] = encoding.equals("UTF-8") && !hasBom;
        checked[1] = encoding.equals("UTF-8") && hasBom;
        checked[2] = encoding.equals("ISO-8859-1");
        checked[3] = lineEndingName(text).equals("LF");
        checked[4] = lineEndingName(text).equals("CRLF");
        showSheet("Encoding: " + encoding + (hasBom ? " + BOM" : "")
                + " · " + lineEndingName(text), labels, checked, index -> {
            switch (index) {
                case 0: encoding = "UTF-8"; hasBom = false; break;
                case 1: encoding = "UTF-8"; hasBom = true; break;
                case 2:
                    if (!Charset.forName("ISO-8859-1").newEncoder()
                            .canEncode(currentFullText())) {
                        toast("Some characters cannot fit in ISO-8859-1");
                        return;
                    }
                    encoding = "ISO-8859-1";
                    hasBom = false;
                    break;
                case 3: convertLineEndings(false); return;
                case 4: convertLineEndings(true); return;
                default: return;
            }
            dirty = true;
            syncActiveTab();
            updateLabels();
            toast("Encoding set to " + encoding + (hasBom ? " with BOM" : "")
                    + ". Save to apply.");
        });
    }

    private void convertLineEndings(boolean crlf) {
        String text = currentFullText().replace("\r\n", "\n");
        if (crlf) text = text.replace("\n", "\r\n");
        int cursor = editor.getSelectionStart();
        int pageLine = paged ? pageStartLine : 0;
        setEditorText(text);
        dirty = true;
        if (paged && pageLine > 0) jumpToLine(pageLine + 1);
        editor.setSelection(Math.min(cursor, editor.getText().length()));
        syncActiveTab();
        updateLabels();
        toast("Line endings set to " + (crlf ? "CRLF" : "LF")
                + ". Save to apply.");
    }

    private void goToLine() {
        int maxLine = paged ? totalLines : editor.lineStarts().length;
        promptText("Go to line", "Line number (1–" + maxLine + ")",
                "", InputType.TYPE_CLASS_NUMBER, value -> {
                    try {
                        int line = Integer.parseInt(value.trim());
                        if (paged) { jumpToLine(line); return; }
                        int[] starts = editor.lineStarts();
                        line = Math.max(1, Math.min(line, starts.length));
                        editor.requestFocus();
                        editor.setSelection(starts[line - 1]);
                        updateStatus();
                    } catch (NumberFormatException ex) {
                        toast("Enter a line number");
                    }
                });
    }

    private final Runnable undoCommit = () -> {
        String now = editor.getText().toString();
        if (!now.equals(lastSnapshot)) {
            if (lastSnapshot.length() <= 500000) {
                undoStack.push(lastSnapshot);
                while (undoStack.size() > 50) undoStack.removeLast();
            }
            redoStack.clear();
            lastSnapshot = now;
        }
    };

    private void pushUndoNow() {
        handler.removeCallbacks(undoCommit);
        String now = editor.getText().toString();
        if (undoStack.isEmpty() || !undoStack.peek().equals(now)) {
            undoStack.push(now);
            while (undoStack.size() > 50) undoStack.removeLast();
        }
        redoStack.clear();
        lastSnapshot = now;
    }

    private void undo() {
        handler.removeCallbacks(undoCommit);
        undoCommit.run();
        if (undoStack.isEmpty()) { toast("Nothing to undo"); return; }
        redoStack.push(editor.getText().toString());
        applySnapshot(undoStack.pop());
    }

    private void redo() {
        if (redoStack.isEmpty()) { toast("Nothing to redo"); return; }
        undoStack.push(editor.getText().toString());
        applySnapshot(redoStack.pop());
    }

    private void applySnapshot(String text) {
        int cursor = Math.min(editor.getSelectionStart(), text.length());
        loading = true;
        editor.setText(text);
        loading = false;
        editor.setSelection(cursor);
        dirty = true;
        lastSnapshot = text;
        editor.refreshLineStarts();
        scheduleHighlight();
        updateLabels();
    }

    private void copyAll() {
        String text = currentFullText();
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText(currentName, text));
        toast("Copied all (" + text.length() + " chars)");
    }

    private void paste() {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (!cm.hasPrimaryClip() || cm.getPrimaryClip().getItemCount() == 0) {
            toast("Clipboard is empty");
            return;
        }
        CharSequence clip = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
        if (clip == null || clip.length() == 0) { toast("Clipboard is empty"); return; }
        int s = editor.getSelectionStart(), e = editor.getSelectionEnd();
        editor.getText().replace(Math.min(s, e), Math.max(s, e), clip);
        editor.setSelection(Math.min(s, e) + clip.length());
        editor.requestFocus();
    }

    private void insertSymbol(String symbol) {
        int s = editor.getSelectionStart(), e = editor.getSelectionEnd();
        int from = Math.min(s, e), to = Math.max(s, e);
        if (symbol.equals("←") || symbol.equals("→")) {
            int target = symbol.equals("←")
                    ? Math.max(0, from - 1)
                    : Math.min(editor.getText().length(), to + 1);
            editor.setSelection(target);
            editor.requestFocus();
            return;
        }
        String insert;
        int cursorOffset;
        switch (symbol) {
            case "⇥": insert = "\t"; cursorOffset = 1; break;
            case "{": insert = "{}"; cursorOffset = 1; break;
            case "(": insert = "()"; cursorOffset = 1; break;
            case "[": insert = "[]"; cursorOffset = 1; break;
            case "<": insert = "<>"; cursorOffset = 1; break;
            case "\"": insert = "\"\""; cursorOffset = 1; break;
            case "'": insert = "''"; cursorOffset = 1; break;
            default: insert = symbol; cursorOffset = symbol.length();
        }

        if (from == to && insert.length() == 1
                && "}])>".contains(insert)
                && from < editor.getText().length()
                && editor.getText().charAt(from) == insert.charAt(0)) {
            editor.setSelection(from + 1);
            editor.requestFocus();
            return;
        }

        if (to > from && insert.length() == 2 && cursorOffset == 1) {
            String selected = editor.getText().subSequence(from, to).toString();
            editor.getText().replace(from, to,
                    insert.charAt(0) + selected + insert.charAt(1));
            editor.setSelection(from + 1, to + 1);
        } else {
            editor.getText().replace(from, to, insert);
            editor.setSelection(from + cursorOffset);
        }
        editor.requestFocus();
    }

    private void duplicateLine() {
        int sel = editor.getSelectionStart();
        int[] starts = editor.lineStarts();
        int line = TextOps.lineOf(starts, sel);
        int from = starts[line - 1];
        int to = line < starts.length ? starts[line] : editor.getText().length();
        String text = editor.getText().subSequence(from, to).toString();
        if (!text.endsWith("\n")) text += "\n";
        editor.getText().insert(from, text);
        editor.setSelection(sel + text.length());
    }

    private void deleteLine() {
        int sel = editor.getSelectionStart();
        int[] starts = editor.lineStarts();
        int line = TextOps.lineOf(starts, sel);
        int from = starts[line - 1];
        int to = line < starts.length ? starts[line] : editor.getText().length();
        if (from == to) return;
        editor.getText().delete(from, to);
        editor.setSelection(Math.min(from, editor.getText().length()));
    }

    private void formatJson() {
        String text = currentFullText().trim();
        try {
            String pretty = text.startsWith("[")
                    ? new JSONArray(text).toString(2)
                    : new JSONObject(text).toString(2);
            if (paged) {
                setEditorText(pretty + "\n");
                dirty = true;
                updateLabels();
            } else {
                pushUndoNow();
                applySnapshot(pretty + "\n");
            }
            toast("JSON formatted");
        } catch (Exception ex) {
            toast("Not valid JSON");
        }
    }

    private void previewHtml() {
        String text = currentFullText();
        String ext = TextOps.extOf(currentName);
        String html = (ext.equals("html") || ext.equals("htm"))
                ? text
                : "<html><body style=\"font-family:sans-serif;padding:12px\">"
                + "<pre style=\"white-space:pre-wrap\">"
                + text.replace("&", "&amp;").replace("<", "&lt;")
                + "</pre></body></html>";
        WebView web = new WebView(this);
        web.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null);
        new AlertDialog.Builder(this)
                .setTitle("Preview — " + currentName)
                .setView(web)
                .setPositiveButton("Close", null)
                .show();
    }

    private void shareText() {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, currentName);
        send.putExtra(Intent.EXTRA_TEXT, currentFullText());
        startActivity(Intent.createChooser(send, "Share " + currentName));
    }

    private final Runnable highlightRun = this::applyHighlight;

    private void scheduleHighlight() {
        if (editor == null) return;
        handler.removeCallbacks(highlightRun);
        handler.postDelayed(highlightRun, 300);
    }

    private void applyHighlight() {
        Editable text = editor.getText();
        for (ForegroundColorSpan span
                : text.getSpans(0, text.length(), ForegroundColorSpan.class)) {
            text.removeSpan(span);
        }
        for (StyleSpan span : text.getSpans(0, text.length(), StyleSpan.class)) {
            text.removeSpan(span);
        }
        if (!highlight || largeFile || text.length() == 0
                || text.length() > 60000) return;
        String ext = TextOps.extOf(currentName);
        if (!isCodeExt(ext)) return;
        String s = text.toString();
        boolean markup = ext.equals("html") || ext.equals("htm") || ext.equals("xml")
                || ext.equals("svg") || ext.equals("php") || ext.equals("md");
        boolean hashComments = ext.equals("py") || ext.equals("sh") || ext.equals("bash")
                || ext.equals("yml") || ext.equals("yaml") || ext.equals("toml")
                || ext.equals("ini") || ext.equals("rb") || ext.equals("pl");
        int budget = 1500;
        budget = paint(text, s, P_KEYWORD, cKeyword, budget);
        budget = paint(text, s, P_NUMBER, cNumber, budget);
        if (markup) budget = paint(text, s, P_TAG, cTag, budget);
        budget = paint(text, s, P_STRING, cString, budget);
        if (hashComments) budget = paint(text, s, P_HASH_COMMENT, cComment, budget);
        paint(text, s, P_COMMENT, cComment, budget);
    }

    private boolean isCodeExt(String ext) {
        switch (ext) {
            case "html": case "htm": case "css": case "js": case "ts":
            case "json": case "php": case "java": case "kt": case "kts":
            case "py": case "c": case "h": case "cpp": case "cc": case "hpp":
            case "cs": case "go": case "rs": case "rb": case "sh": case "bash":
            case "xml": case "svg": case "yml": case "yaml": case "toml":
            case "ini": case "cfg": case "conf": case "properties":
            case "sql": case "gradle":
                return true;
            default:
                return false;
        }
    }

    private int paint(Editable text, String s, Pattern pattern, int color, int budget) {
        Matcher m = pattern.matcher(s);
        while (budget > 0 && m.find()) {
            if (m.end() > m.start()) {
                text.setSpan(new ForegroundColorSpan(color), m.start(), m.end(),
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                budget--;
            }
        }
        return budget;
    }

    private interface NameCallback { void onName(String name); }

    private void promptText(String title, String hint, String initial,
                            int inputType, NameCallback callback) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setText(initial);
        input.setSingleLine(true);
        input.setInputType(inputType);
        input.setSelection(input.getText().length());
        FrameLayout frame = new FrameLayout(this);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(20), dp(8), dp(20), 0);
        frame.addView(input, lp);
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(frame)
                .setPositiveButton("OK", (d, w) -> callback.onName(input.getText().toString()))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void pickOpenFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, REQ_OPEN);
    }

    private void save() {
        if (currentUri != null) {
            writeTo(currentUri, currentName);
        } else {
            saveAs();
        }
    }

    private void saveAs() {
        promptText("Save as", "File name (with extension)", currentName,
                InputType.TYPE_CLASS_TEXT, name -> {
                    pendingSaveAsName = TextOps.cleanFileName(name);
                    Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType(TextOps.mimeFor(pendingSaveAsName));
                    intent.putExtra(Intent.EXTRA_TITLE, pendingSaveAsName);
                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                    startActivityForResult(intent, REQ_CREATE);
                });
    }

    private void rename() {
        promptText("Rename file", "New file name", currentName,
                InputType.TYPE_CLASS_TEXT, name -> {
                    String newName = TextOps.cleanFileName(name);
                    if (currentUri == null) {
                        currentName = newName;
                        updateLabels();
                        return;
                    }
                    Uri uri = currentUri;
                    new Thread(() -> {
                        try {
                            Uri renamed = DocumentsContract.renameDocument(
                                    getContentResolver(), uri, newName);
                            runOnUiThread(() -> {
                                if (renamed != null) currentUri = renamed;
                                currentName = newName;
                                updateLabels();
                                toast("Renamed to " + newName);
                            });
                        } catch (Exception ex) {
                            runOnUiThread(() -> toast(
                                    "This location does not allow rename — use Save As"));
                        }
                    }).start();
                });
    }

    private void writeTo(Uri uri, String name) {
        String snapshot = currentFullText();
        new Thread(() -> {
            File direct = realFile(uri);
            if (direct != null && direct.isFile()
                    && (hasAllFilesAccess() || direct.canWrite())) {
                try {
                    writeFileBytes(direct, snapshot);
                    runOnUiThread(() -> {
                        afterSave(snapshot);
                        toast("Saved " + name);
                    });
                    return;
                } catch (Exception ignored) {}
            }
            if (!canWrite(uri)) {
                runOnUiThread(this::readOnlyDialog);
                return;
            }
            try {
                writeBytes(uri, snapshot);
                runOnUiThread(() -> {
                    afterSave(snapshot);
                    toast("Saved " + name);
                });
            } catch (Exception ex) {
                runOnUiThread(this::readOnlyDialog);
            }
        }).start();
    }

    private void writeFileBytes(File file, String text) throws Exception {
        try (OutputStream out = new FileOutputStream(file, false)) {
            if (hasBom) out.write(new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});
            out.write(text.getBytes(Charset.forName(encoding)));
        }
    }

    private File realFile(Uri uri) {
        try {
            if ("file".equals(uri.getScheme())) {
                return new File(uri.getPath());
            }
            if (DocumentsContract.isDocumentUri(this, uri)) {
                String docId = DocumentsContract.getDocumentId(uri);
                if (docId.startsWith("raw:")) {
                    return new File(docId.substring(4));
                }
                int split = docId.indexOf(':');
                if (split > 0) {
                    String volume = docId.substring(0, split);
                    String path = docId.substring(split + 1);
                    if ("primary".equals(volume)) {
                        return new File(Environment.getExternalStorageDirectory(), path);
                    }
                    return new File("/storage/" + volume + "/" + path);
                }
            }
            try (android.database.Cursor cursor = getContentResolver().query(uri,
                    new String[]{"_data"}, null, null, null)) {
                if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) {
                    return new File(cursor.getString(0));
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    private boolean hasAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            return Environment.isExternalStorageManager();
        }
        return checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestAllFilesAccess(boolean retrySave) {
        retrySaveAfterAccess = retrySave;
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                Intent intent = new Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + getPackageName()));
                startActivity(intent);
                toast("Turn on Allow access to manage all files");
                return;
            } catch (Exception ignored) {}
            try {
                startActivity(new Intent(
                        Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                return;
            } catch (Exception ignored) {}
            retrySaveAfterAccess = false;
            toast("Open Settings and allow All files access for KodPad");
        } else {
            requestPermissions(new String[]{
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    Manifest.permission.READ_EXTERNAL_STORAGE}, REQ_GRANT);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_GRANT && retrySaveAfterAccess) {
            retrySaveAfterAccess = false;
            if (hasAllFilesAccess()) save();
            else toast("Storage permission was not given");
        }
    }

    private boolean canWrite(Uri uri) {
        try (android.database.Cursor cursor = getContentResolver().query(uri,
                new String[]{DocumentsContract.Document.COLUMN_FLAGS},
                null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) {
                int flags = cursor.getInt(0);
                return (flags & DocumentsContract.Document.FLAG_SUPPORTS_WRITE) != 0;
            }
        } catch (Exception ignored) {}
        return true;
    }

    private void readOnlyDialog() {
        if (!hasAllFilesAccess()) {
            new AlertDialog.Builder(this)
                    .setTitle("All files access")
                    .setMessage("Allow KodPad to manage all files once. After "
                            + "that, every file will save in the same place "
                            + "it was opened from, with no picking again.")
                    .setPositiveButton("Allow access",
                            (d, w) -> requestAllFilesAccess(true))
                    .setNeutralButton("Save as", (d, w) -> saveAs())
                    .setNegativeButton("Cancel", null)
                    .show();
        } else {
            new AlertDialog.Builder(this)
                    .setTitle("Read-only file")
                    .setMessage("This file still cannot be written. Pick the "
                            + "same file once to grant write access.")
                    .setPositiveButton("Grant access", (d, w) -> pickWriteAccess())
                    .setNeutralButton("Save as", (d, w) -> saveAs())
                    .setNegativeButton("Cancel", null)
                    .show();
        }
    }

    private void pickWriteAccess() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        if (currentUri != null) {
            intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, currentUri);
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        toast("Pick the same file: " + currentName);
        startActivityForResult(intent, REQ_GRANT);
    }

    private void afterSave(String snapshot) {
        if (currentFullText().equals(snapshot)) {
            dirty = false;
            clearDraft();
        }
        if (currentUri != null) addRecent(currentUri, currentName);
        syncActiveTab();
        rebuildTabBar();
        updateLabels();
    }

    private void writeBytes(Uri uri, String text) throws Exception {
        try (OutputStream out = openForWrite(uri)) {
            if (hasBom) out.write(new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});
            out.write(text.getBytes(Charset.forName(encoding)));
        }
    }

    private OutputStream openForWrite(Uri uri) throws Exception {
        String[] modes = {"wt", "w", null};
        Exception last = null;
        for (String mode : modes) {
            try {
                OutputStream out = mode == null
                        ? getContentResolver().openOutputStream(uri)
                        : getContentResolver().openOutputStream(uri, mode);
                if (out != null) return out;
            } catch (Exception ex) {
                last = ex;
            }
        }
        throw last != null ? last : new IllegalStateException("no stream");
    }

    private String queryName(Uri uri, String fallback) {
        try (android.database.Cursor cursor = getContentResolver().query(
                uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                String name = cursor.getString(0);
                if (name != null && !name.isEmpty()) return name;
            }
        } catch (Exception ignored) {}
        String segment = uri.getLastPathSegment();
        if (segment != null && segment.contains("/")) {
            return segment.substring(segment.lastIndexOf('/') + 1);
        }
        return segment != null && !segment.isEmpty() ? segment : fallback;
    }

    private void takePersistable(Uri uri) {
        try {
            getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (SecurityException ignored) {
            try {
                getContentResolver().takePersistableUriPermission(uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignoredAgain) {}
        }
    }

    private void openUri(Uri uri) {
        new Thread(() -> {
            try {
                String name = queryName(uri, "untitled.txt");
                byte[] bytes;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in == null) throw new IllegalStateException("no stream");
                    ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                    byte[] chunk = new byte[16384];
                    int read;
                    while ((read = in.read(chunk)) > 0) {
                        buffer.write(chunk, 0, read);
                        if (buffer.size() > MAX_BYTES) {
                            runOnUiThread(() -> toast("File is larger than 10 MB"));
                            return;
                        }
                    }
                    bytes = buffer.toByteArray();
                }
                boolean binary = TextOps.looksBinary(bytes, bytes.length)
                        || TextOps.isBinaryExt(name);
                boolean bom = bytes.length >= 3
                        && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB
                        && (bytes[2] & 0xFF) == 0xBF;
                int offset = bom ? 3 : 0;
                String text;
                String enc = "UTF-8";
                try {
                    text = StandardCharsets.UTF_8.newDecoder()
                            .onMalformedInput(CodingErrorAction.REPORT)
                            .decode(ByteBuffer.wrap(bytes, offset,
                                    bytes.length - offset))
                            .toString();
                } catch (Exception ex) {
                    enc = "ISO-8859-1";
                    text = new String(bytes, offset, bytes.length - offset,
                            Charset.forName(enc));
                }
                final String decoded = text;
                final String encodingName = enc;
                runOnUiThread(() -> {
                    loadDecoded(uri, name, decoded, encodingName, bom);
                    if (binary) {
                        toast("Binary file opened as text. Saving changes can damage it.");
                    } else if (largeFile) {
                        toast("Large file opened in pages for speed");
                    }
                });
            } catch (Exception ex) {
                runOnUiThread(() -> toast("Could not open this file"));
            }
        }).start();
    }

    private void loadDecoded(Uri uri, String name, String text,
                             String enc, boolean bom) {
        takePersistable(uri);
        for (int i = 0; i < tabs.size(); i++) {
            Uri existing = i == activeTab ? currentUri : tabs.get(i).uri;
            if (uri.equals(existing)) {
                if (i != activeTab) activateTab(i);
                toast("Already open: " + name);
                return;
            }
        }
        syncActiveTab();
        Tab tab = new Tab();
        tab.uri = uri;
        tab.name = name;
        tab.text = text;
        tab.encoding = enc;
        tab.hasBom = bom;
        boolean reuseBlank = tabs.size() == 1 && !dirty && currentUri == null
                && editor.getText().length() == 0;
        if (reuseBlank) {
            tabs.set(0, tab);
            activeTab = 0;
        } else {
            tabs.add(tab);
            activeTab = tabs.size() - 1;
        }
        currentUri = uri;
        currentName = name;
        hasBom = bom;
        encoding = enc;
        setEditorText(text);
        dirty = false;
        clearDraft();
        addRecent(uri, name);
        updateLabels();
        toast("Opened " + name);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        if (requestCode == REQ_OPEN) {
            openUri(uri);
        } else if (requestCode == REQ_CREATE) {
            currentUri = uri;
            currentName = queryName(uri,
                    pendingSaveAsName != null ? pendingSaveAsName : currentName);
            pendingSaveAsName = null;
            takePersistable(uri);
            writeTo(uri, currentName);
            updateLabels();
        } else if (requestCode == REQ_GRANT) {
            String pickedName = queryName(uri, currentName);
            takePersistable(uri);
            if (pickedName.equals(currentName)) {
                currentUri = uri;
                writeTo(uri, currentName);
            } else {
                new AlertDialog.Builder(this)
                        .setTitle("Different file")
                        .setMessage("You picked " + pickedName + " but the open "
                                + "file is " + currentName + ". Save this text "
                                + "into " + pickedName + "?")
                        .setPositiveButton("Save", (d, w) -> {
                            currentUri = uri;
                            currentName = pickedName;
                            writeTo(uri, pickedName);
                            updateLabels();
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            }
        }
    }

    private boolean handleIntent(Intent intent, boolean initial) {
        if (intent == null) return false;
        String action = intent.getAction();
        if ((Intent.ACTION_VIEW.equals(action) || Intent.ACTION_EDIT.equals(action))
                && intent.getData() != null) {
            openUri(intent.getData());
            return true;
        }
        if (Intent.ACTION_SEND.equals(action)) {
            String shared = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (shared != null) {
                currentUri = null;
                currentName = "shared.txt";
                setEditorText(shared);
                dirty = true;
                updateLabels();
                return true;
            }
        }
        return false;
    }

    private void addRecent(Uri uri, String name) {
        List<String> entries = recentEntries();
        String entry = name + "\t" + uri.toString();
        entries.removeIf(e -> e.endsWith("\t" + uri.toString()));
        entries.add(0, entry);
        while (entries.size() > 8) entries.remove(entries.size() - 1);
        StringBuilder sb = new StringBuilder();
        for (String e : entries) sb.append(e).append('\n');
        prefs.edit().putString("recent", sb.toString()).apply();
    }

    private List<String> recentEntries() {
        List<String> out = new ArrayList<>();
        String raw = prefs.getString("recent", "");
        for (String line : raw.split("\n")) {
            if (line.contains("\t")) out.add(line);
        }
        return out;
    }

    private void showRecent() {
        List<String> entries = recentEntries();
        if (entries.isEmpty()) { toast("No recent files yet"); return; }
        String[] names = new String[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            names[i] = entries.get(i).substring(0, entries.get(i).indexOf('\t'));
        }
        showSheet("Recent files", names, null, which -> {
            String entry = entries.get(which);
            openUri(Uri.parse(entry.substring(entry.indexOf('\t') + 1)));
        });
    }

    private void saveDraft() {
        if (!dirty || paged) return;
        String text = editor.getText().toString();
        if (text.length() > 1000000) return;
        try (FileOutputStream out = openFileOutput("draft.txt", MODE_PRIVATE)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            prefs.edit()
                    .putString("draft_name", currentName)
                    .putString("draft_uri", currentUri != null ? currentUri.toString() : null)
                    .apply();
        } catch (Exception ignored) {}
    }

    private void clearDraft() {
        new File(getFilesDir(), "draft.txt").delete();
        prefs.edit().remove("draft_name").remove("draft_uri").apply();
    }

    private void restoreDraft() {
        File draft = new File(getFilesDir(), "draft.txt");
        if (!draft.exists() || draft.length() == 0) return;
        try (FileInputStream in = new FileInputStream(draft);
             ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
            byte[] chunk = new byte[16384];
            int read;
            while ((read = in.read(chunk)) > 0) buffer.write(chunk, 0, read);
            currentName = prefs.getString("draft_name", "untitled.txt");
            String uri = prefs.getString("draft_uri", null);
            currentUri = uri != null ? Uri.parse(uri) : null;
            setEditorText(new String(buffer.toByteArray(), StandardCharsets.UTF_8));
            dirty = true;
            toast("Unsaved draft restored");
        } catch (Exception ignored) {}
    }
}
