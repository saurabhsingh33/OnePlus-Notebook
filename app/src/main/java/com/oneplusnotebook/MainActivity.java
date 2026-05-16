package com.oneplusnotebook;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.AnimatorSet;
import android.animation.PropertyValuesHolder;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.Window;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.Toast;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Space;
import android.widget.Spinner;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

// Recognition is delegated to InkRecognizerManager (moved to its own file).

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import android.util.Log;
import java.lang.reflect.Method;
// ModelDownloader not used: rely on ML Kit to manage model downloads internally.

public class MainActivity extends Activity {
    private static final String STATE_FILE = "notebooks.json";
    private static final int SETTINGS_VERSION = 2;
    private static final long SAVE_DELAY_MS = 2500L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable saveRunnable = this::saveNow;
    private final ArrayList<Book> books = new ArrayList<>();
    private final int[] penColors = {
            Color.rgb(17, 24, 39),
            Color.rgb(239, 68, 68),
            Color.rgb(245, 158, 11),
            Color.rgb(16, 185, 129),
            Color.rgb(37, 99, 235),
            Color.rgb(124, 58, 237),
            Color.rgb(236, 72, 153),
            Color.WHITE
    };

    private Vibrator vibrator;
    private LinearLayout root;
    private TextView titleView;
    private TextView statusView;
    private TextView stylusEventView;
    private DrawingPageView drawingView;
    private String activeBookId;
    // Shelf selection state for deleting books from the main screen
    private boolean shelfSelectionMode = false;
    private final Set<String> shelfSelectedBookIds = new HashSet<>();
    private Button deleteBookButton;
    private int activeTool = Stroke.TOOL_PEN;
    private int activeColor = penColors[0];
    private float penSize = 5f;
    private float eraserSize = 30f;
    private boolean darkMode = false;
    private boolean pressureEnabled = true;
    private boolean palmRejectionEnabled = true;
    private boolean barrelEraserEnabled = false;
    private String doubleTapAction = "eraser";
    private int hapticMs = 18;
    private boolean handwritingRecognitionEnabled = false;
    private float recognizedTextSizeDp = 18f;
    private boolean groupRecognizedWords = true;
    private static final float RECOGNITION_CONFIDENCE_THRESHOLD = 0.25f;
    // ML Kit recognizer manager (handles model download + recognition)
    private InkRecognizerManager inkManager = null;
    // Debug: automatically trigger a synthetic recognition run at startup
    private static final boolean AUTO_RUN_TEST_RECO = true;
    private boolean testRecoTriggered = false;
    private long lastStylusHardwareGestureTime = 0L;
    private String lastStylusEvent = "No stylus hardware key/button event received yet";

    private int bg;
    private int surface;
    private int surfaceStrong;
    private int ink;
    private int muted;
    private int line;
    private int accent;
    private int pageColor;
    private int toolBg;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        loadState();
        applyPalette();
        showShelf();
        inkManager = new InkRecognizerManager(this);
        if (AUTO_RUN_TEST_RECO) {
            handler.postDelayed(() -> {
                if (!testRecoTriggered) {
                    testRecoTriggered = true;
                    // run synthetic test via recognizer manager
                    inkManager.runSyntheticRecognitionTest();
                }
            }, 3000);
        }
        // Ensure model and do a quick probe of model-download APIs
        inkManager.ensureModelReady(() -> {
            Log.d("InkRec", "Startup ensureInkModelReady: modelReady=" + inkManager.isReady());
            inkManager.probeModelDownloadApis();
        });
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveNow();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN
                && event.getRepeatCount() == 0
                && isStylusHardwareKey(event.getKeyCode())) {
            recordStylusEvent("Key " + KeyEvent.keyCodeToString(event.getKeyCode()));
            handleStylusHardwareGesture();
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_BUTTON_PRESS
                && isStylusHardwareButton(event.getButtonState())) {
            recordStylusEvent("Button state " + event.getButtonState());
            handleStylusHardwareGesture();
            return true;
        }
        return super.dispatchGenericMotionEvent(event);
    }

    private void applyPalette() {
        if (darkMode) {
            bg = Color.rgb(18, 19, 22);
            surface = Color.rgb(28, 30, 34);
            surfaceStrong = Color.rgb(37, 40, 46);
            ink = Color.rgb(245, 247, 251);
            muted = Color.rgb(161, 168, 179);
            line = Color.rgb(52, 56, 64);
            accent = Color.rgb(70, 198, 182);
            pageColor = Color.rgb(34, 37, 43);
            toolBg = Color.rgb(36, 39, 45);
        } else {
            bg = Color.rgb(237, 243, 247);
            surface = Color.WHITE;
            surfaceStrong = Color.WHITE;
            ink = Color.rgb(31, 41, 55);
            muted = Color.rgb(107, 114, 128);
            line = Color.rgb(201, 212, 221);
            accent = Color.rgb(27, 127, 121);
            pageColor = Color.rgb(255, 253, 247);
            toolBg = Color.rgb(231, 238, 243);
        }

        Window window = getWindow();
        window.setStatusBarColor(surface);
        window.setNavigationBarColor(bg);
        if (!darkMode && android.os.Build.VERSION.SDK_INT >= 23) {
            window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        } else {
            window.getDecorView().setSystemUiVisibility(0);
        }
    }

    private void showShelf() {
        activeBookId = null;
        activeTool = Stroke.TOOL_PEN;
        applyPalette();
        root = baseRoot("Notebook Shelf", true);
        LinearLayout content = contentColumn();

        TextView searchHint = label("Tap a book to open it. Your books autosave on this device.");
        searchHint.setPadding(dp(20), dp(10), dp(20), dp(4));
        content.addView(searchHint);

        ScrollView scrollView = new ScrollView(this);
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(getResources().getConfiguration().screenWidthDp >= 900 ? 5 : 3);
        grid.setPadding(dp(20), dp(16), dp(20), dp(48));
        scrollView.addView(grid);
        content.addView(scrollView, new LinearLayout.LayoutParams(-1, 0, 1));

        for (Book book : books) {
            grid.addView(bookCard(book));
        }

        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        setStatus("Autosaved");
    }

    private void showEditor(String bookId) {
        activeBookId = bookId;
        Book book = activeBook();
        applyPalette();
        root = baseRoot(book.title, false);

        LinearLayout editor = new LinearLayout(this);
        editor.setOrientation(LinearLayout.HORIZONTAL);
        editor.setBackgroundColor(bg);

        editor.addView(toolRail(), new LinearLayout.LayoutParams(dp(78), -1));
        editor.addView(stage(book), new LinearLayout.LayoutParams(0, -1, 1));

        root.addView(editor, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        setStatus("Autosaved");
    }

    private LinearLayout baseRoot(String title, boolean shelf) {
        LinearLayout base = new LinearLayout(this);
        base.setOrientation(LinearLayout.VERTICAL);
        base.setBackgroundColor(bg);

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int statusInset = getStatusBarInset();
        bar.setPadding(dp(16), dp(10) + statusInset, dp(16), dp(10));
        bar.setBackgroundColor(surface);
        bar.setShowDividers(LinearLayout.SHOW_DIVIDER_NONE);

        if (!shelf) {
            Button back = iconButton("<");
            back.setContentDescription("Back to shelf");
            back.setOnClickListener(v -> showShelf());
            bar.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));
            bar.addView(space(dp(10), 1));
        }

        LinearLayout titleBlock = new LinearLayout(this);
        titleBlock.setOrientation(LinearLayout.VERTICAL);
        titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextColor(ink);
        titleView.setTextSize(22);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setSingleLine(true);
        statusView = new TextView(this);
        statusView.setText("Autosaved");
        statusView.setTextColor(muted);
        statusView.setTextSize(12);
        titleBlock.addView(titleView);
        titleBlock.addView(statusView);
        bar.addView(titleBlock, new LinearLayout.LayoutParams(0, -2, 1));

        Button theme = iconButton(darkMode ? "Sun" : "Moon");
        theme.setContentDescription("Toggle dark mode");
        theme.setOnClickListener(v -> {
            darkMode = !darkMode;
            haptic(0.5f);
            if (activeBookId == null) {
                showShelf();
            } else {
                showEditor(activeBookId);
            }
            markDirty("Theme saved");
        });
        bar.addView(theme, new LinearLayout.LayoutParams(dp(76), dp(44)));

        Button settings = iconButton("Stylus");
        settings.setContentDescription("Stylus settings");
        settings.setOnClickListener(v -> showStylusSettings());
        LinearLayout.LayoutParams settingsParams = new LinearLayout.LayoutParams(dp(92), dp(44));
        settingsParams.leftMargin = dp(8);
        bar.addView(settings, settingsParams);

        // Delete book button (shared: editor delete or shelf selection delete)
        deleteBookButton = iconButton("Delete");
        deleteBookButton.setContentDescription("Delete book");
        LinearLayout.LayoutParams deleteBookParams = new LinearLayout.LayoutParams(dp(92), dp(44));
        deleteBookParams.leftMargin = dp(8);
        bar.addView(deleteBookButton, deleteBookParams);

        // Configure appearance and action depending on whether we're building the shelf or editor bar
        if (shelf) {
            // On shelf: highlight only when a selection exists
            if (shelfSelectionMode && !shelfSelectedBookIds.isEmpty()) {
                deleteBookButton.setEnabled(true);
                deleteBookButton.setBackground(round(Color.rgb(180, 35, 24), line, dp(8)));
                deleteBookButton.setTextColor(Color.WHITE);
                deleteBookButton.setOnClickListener(v -> confirmDeleteSelectedBooks());
            } else {
                deleteBookButton.setEnabled(false);
                deleteBookButton.setBackground(round(surfaceStrong, line, dp(8)));
                deleteBookButton.setTextColor(ink);
                deleteBookButton.setOnClickListener(v -> {
                    // No-op when no selection
                });
            }
        } else {
            // In editor: allow deleting the active book via existing flow
            deleteBookButton.setEnabled(true);
            deleteBookButton.setBackground(round(surfaceStrong, line, dp(8)));
            deleteBookButton.setTextColor(Color.rgb(180, 35, 24));
            deleteBookButton.setOnClickListener(v -> confirmDeleteBook());
        }

        if (shelf) {
            Button add = primaryButton("New Book");
            add.setOnClickListener(v -> showCreateBookDialog());
            LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(dp(124), dp(44));
            addParams.leftMargin = dp(8);
            bar.addView(add, addParams);
        }

        base.addView(bar, new LinearLayout.LayoutParams(-1, dp(72) + statusInset));
        return base;
    }

    private LinearLayout contentColumn() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setBackgroundColor(bg);
        return content;
    }

    private View bookCard(Book book) {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setPadding(dp(8), dp(8), dp(8), dp(16));
        wrapper.setClickable(true);
        wrapper.setFocusable(true);
        // Visual selection state for shelf
        if (shelfSelectedBookIds.contains(book.id)) {
            wrapper.setBackground(round(accent, accent, dp(9)));
        } else {
            wrapper.setBackground(round(bg, line, dp(9)));
        }
        wrapper.setOnClickListener(v -> {
            if (shelfSelectionMode) {
                if (shelfSelectedBookIds.contains(book.id)) {
                    shelfSelectedBookIds.remove(book.id);
                } else {
                    shelfSelectedBookIds.add(book.id);
                }
                if (shelfSelectedBookIds.isEmpty()) shelfSelectionMode = false;
                showShelf();
            } else {
                showEditor(book.id);
            }
        });
        wrapper.setOnLongClickListener(v -> {
            // Enter selection mode when a book is long-pressed on the shelf
            shelfSelectionMode = true;
            shelfSelectedBookIds.add(book.id);
            showShelf();
            return true;
        });

        TextView cover = new TextView(this);
        cover.setText(book.title + "\n\n\n" + book.pages.size() + (book.pages.size() == 1 ? " page" : " pages"));
        cover.setTextColor(Color.WHITE);
        cover.setTextSize(18);
        cover.setTypeface(Typeface.DEFAULT_BOLD);
        cover.setGravity(Gravity.BOTTOM | Gravity.START);
        cover.setPadding(dp(18), dp(16), dp(14), dp(18));
        cover.setBackground(bookCover(book.coverIndex));
        cover.setElevation(dp(6));
        wrapper.addView(cover, new LinearLayout.LayoutParams(-1, dp(230)));

        TextView caption = label("Updated " + String.format(Locale.getDefault(), "%tF", book.updatedAt));
        caption.setPadding(0, dp(10), 0, 0);
        wrapper.addView(caption);

        GridLayout.LayoutParams params = new GridLayout.LayoutParams();
        params.width = dp(180);
        params.height = -2;
        params.setMargins(dp(6), dp(6), dp(6), dp(10));
        wrapper.setLayoutParams(params);
        return wrapper;
    }

    private LinearLayout toolRail() {
        LinearLayout rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setGravity(Gravity.CENTER_HORIZONTAL);
        rail.setPadding(dp(9), dp(12), dp(9), dp(12));
        rail.setBackgroundColor(toolBg);

        rail.addView(toolButton("Pen", Stroke.TOOL_PEN));
        rail.addView(toolButton("Mark", Stroke.TOOL_HIGHLIGHTER));
        rail.addView(toolButton("Erase", Stroke.TOOL_ERASER));
        rail.addView(toolButton("Select", Stroke.TOOL_SELECT));
        rail.addView(space(1, dp(12)));

        for (int color : penColors) {
            View swatch = new View(this);
            GradientDrawable bgDrawable = new GradientDrawable();
            bgDrawable.setShape(GradientDrawable.OVAL);
            bgDrawable.setColor(color);
            bgDrawable.setStroke(color == activeColor ? dp(3) : dp(1), color == activeColor ? accent : line);
            swatch.setBackground(bgDrawable);
            swatch.setOnClickListener(v -> {
                activeColor = color;
                haptic(0.6f);
                showEditor(activeBookId);
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(34), dp(34));
            params.setMargins(0, dp(4), 0, dp(4));
            rail.addView(swatch, params);
        }

        TextView sizeLabel = label("Size");
        sizeLabel.setGravity(Gravity.CENTER);
        sizeLabel.setPadding(0, dp(10), 0, 0);
        rail.addView(sizeLabel);

        SeekBar size = new SeekBar(this);
        size.setMax(63);
        size.setProgress(Math.round(currentToolSize() - 1));
        size.setOnSeekBarChangeListener(new SimpleSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                setCurrentToolSize(progress + 1);
            }
        });
        rail.addView(size, new LinearLayout.LayoutParams(dp(62), dp(48)));

        Button undo = iconButton("Undo");
        undo.setOnClickListener(v -> undoStroke());
        rail.addView(undo, new LinearLayout.LayoutParams(dp(60), dp(44)));

        Button clear = iconButton("Clear");
        clear.setTextColor(Color.rgb(180, 35, 24));
        clear.setOnClickListener(v -> confirmClearPage());
        LinearLayout.LayoutParams clearParams = new LinearLayout.LayoutParams(dp(60), dp(44));
        clearParams.topMargin = dp(8);
        rail.addView(clear, clearParams);

        Button recognize = iconButton("Recognize");
        recognize.setOnClickListener(v -> {
            if (!handwritingRecognitionEnabled) {
                setStatus("Handwriting recognition is disabled");
                return;
            }
            if (drawingView != null) recognizeSelectedStrokes();
        });
        // Hide manual recognize control when live recognition is enabled
        if (handwritingRecognitionEnabled) {
            recognize.setVisibility(View.GONE);
        } else {
            recognize.setVisibility(View.VISIBLE);
        }
        LinearLayout.LayoutParams recParams = new LinearLayout.LayoutParams(dp(80), dp(44));
        recParams.topMargin = dp(8);
        rail.addView(recognize, recParams);
        return rail;
    }

    private Button toolButton(String text, int tool) {
        Button button = iconButton(text);
        if (activeTool == tool) {
            button.setTextColor(Color.WHITE);
            button.setBackground(round(accent, accent, dp(8)));
        }
        button.setOnClickListener(v -> {
            activeTool = tool;
            haptic(0.7f);
            showEditor(activeBookId);
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(60), dp(44));
        params.setMargins(0, 0, 0, dp(8));
        button.setLayoutParams(params);
        return button;
    }

    private float currentToolSize() {
        return activeTool == Stroke.TOOL_ERASER ? eraserSize : penSize;
    }

    private void setCurrentToolSize(float size) {
        if (activeTool == Stroke.TOOL_ERASER) {
            eraserSize = size;
        } else {
            penSize = size;
        }
    }

    private LinearLayout stage(Book book) {
        LinearLayout stage = new LinearLayout(this);
        stage.setOrientation(LinearLayout.VERTICAL);
        stage.setPadding(dp(16), dp(14), dp(18), dp(18));
        stage.setBackgroundColor(bg);

        LinearLayout strip = new LinearLayout(this);
        strip.setGravity(Gravity.CENTER_VERTICAL);

        Button prev = iconButton("<");
        prev.setEnabled(book.pageIndex > 0);
        prev.setOnClickListener(v -> changePage(-1));
        strip.addView(prev, new LinearLayout.LayoutParams(dp(44), dp(42)));

        EditText title = new EditText(this);
        title.setSingleLine(true);
        title.setText(book.title);
        title.setTextColor(ink);
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(dp(12), 0, dp(12), 0);
        title.setBackground(round(surfaceStrong, line, dp(8)));
        title.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus) {
                renameActiveBook(title.getText().toString());
            }
        });
        title.setOnEditorActionListener((v, actionId, event) -> {
            renameActiveBook(title.getText().toString());
            title.clearFocus();
            return false;
        });
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, dp(42), 1);
        titleParams.setMargins(dp(10), 0, dp(10), 0);
        strip.addView(title, titleParams);

        TextView pageInfo = label("Page " + (book.pageIndex + 1) + " of " + book.pages.size());
        pageInfo.setGravity(Gravity.CENTER);
        strip.addView(pageInfo, new LinearLayout.LayoutParams(dp(128), dp(42)));

        Button next = iconButton(">");
        next.setEnabled(book.pageIndex < book.pages.size() - 1);
        next.setOnClickListener(v -> changePage(1));
        strip.addView(next, new LinearLayout.LayoutParams(dp(44), dp(42)));

        Button addPage = primaryButton("Add Page");
        addPage.setOnClickListener(v -> addPage());
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(dp(112), dp(42));
        addParams.leftMargin = dp(10);
        strip.addView(addPage, addParams);

        // Delete current page button
        Button deletePage = iconButton("Delete Page");
        deletePage.setTextColor(Color.rgb(180, 35, 24));
        deletePage.setEnabled(book.pages.size() > 1);
        deletePage.setOnClickListener(v -> confirmDeletePage());
        LinearLayout.LayoutParams delParams = new LinearLayout.LayoutParams(dp(112), dp(42));
        delParams.leftMargin = dp(8);
        strip.addView(deletePage, delParams);

        stage.addView(strip, new LinearLayout.LayoutParams(-1, dp(46)));

        FrameLayout paperFrame = new FrameLayout(this);
        paperFrame.setPadding(dp(1), dp(1), dp(1), dp(1));
        paperFrame.setBackground(round(pageColor, line, dp(8)));
        drawingView = new DrawingPageView(this);
        drawingView.setPage(activePage());
        drawingView.setBackgroundColor(Color.TRANSPARENT);
        paperFrame.addView(drawingView, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams frameParams = new LinearLayout.LayoutParams(-1, 0, 1);
        frameParams.topMargin = dp(12);
        stage.addView(paperFrame, frameParams);
        return stage;
    }

    private void renameActiveBook(String value) {
        Book book = activeBook();
        String title = value.trim().isEmpty() ? "Untitled Book" : value.trim();
        book.title = title;
        book.updatedAt = System.currentTimeMillis();
        titleView.setText(title);
        markDirty("Title saved");
    }

    private void showCreateBookDialog() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(18), dp(8), dp(18), 0);

        EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setText("Studio Notes");
        form.addView(name, new LinearLayout.LayoutParams(-1, dp(56)));

        Spinner covers = new Spinner(this);
        covers.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Ink", "Forest", "Sunrise", "Plum"}));
        form.addView(covers, new LinearLayout.LayoutParams(-1, dp(56)));

        new AlertDialog.Builder(this)
                .setTitle("New Book")
                .setView(form)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Create", (dialog, which) -> {
                    Book book = new Book();
                    book.id = id("book");
                    book.title = name.getText().toString().trim().isEmpty() ? "Untitled Book" : name.getText().toString().trim();
                    book.coverIndex = covers.getSelectedItemPosition();
                    book.pageIndex = 0;
                    book.updatedAt = System.currentTimeMillis();
                    book.pages.add(new Page(id("page")));
                    books.add(0, book);
                    markDirty("Book created");
                    showEditor(book.id);
                })
                .show();
    }

    private void showStylusSettings() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(8), dp(18), 0);

        CheckBox pressure = checkbox("Pressure sensitivity", pressureEnabled);
        CheckBox palm = checkbox("Palm rejection", palmRejectionEnabled);
        CheckBox barrel = checkbox("Barrel button eraser", barrelEraserEnabled);
        CheckBox handwriting = checkbox("Handwriting recognition", handwritingRecognitionEnabled);
        panel.addView(pressure);
        panel.addView(palm);
        panel.addView(barrel);
        panel.addView(handwriting);

        CheckBox grouping = checkbox("Group recognized words", groupRecognizedWords);
        panel.addView(grouping);

        // Recognized text font size (dp)
        TextView fontLabel = label("Recognized word font size: " + Math.round(recognizedTextSizeDp) + " dp");
        fontLabel.setPadding(0, dp(10), 0, 0);
        final SeekBar fontSeek = new SeekBar(this);
        fontSeek.setMax(36); // 12..48dp
        int initial = Math.max(0, Math.min(36, Math.round(recognizedTextSizeDp) - 12));
        fontSeek.setProgress(initial);
        fontSeek.setOnSeekBarChangeListener(new SimpleSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                fontLabel.setText("Recognized word font size: " + (12 + progress) + " dp");
            }
        });
        panel.addView(fontLabel);
        panel.addView(fontSeek, new LinearLayout.LayoutParams(-1, dp(54)));

        TextView doubleTapLabel = label("Double tap action");
        doubleTapLabel.setPadding(0, dp(12), 0, 0);
        panel.addView(doubleTapLabel);
        Spinner doubleTap = new Spinner(this);
        String[] actions = {"Toggle eraser", "Cycle color", "New page", "None"};
        ArrayAdapter<String> doubleTapAdapter = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, actions) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View v = super.getView(position, convertView, parent);
                if (v instanceof TextView) {
                    ((TextView) v).setTextColor(ink);
                    v.setBackgroundColor(surface);
                }
                return v;
            }

            @Override
            public View getDropDownView(int position, View convertView, ViewGroup parent) {
                View v = super.getDropDownView(position, convertView, parent);
                if (v instanceof TextView) {
                    ((TextView) v).setTextColor(ink);
                    v.setBackgroundColor(surface);
                }
                return v;
            }
        };
        doubleTapAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        doubleTap.setAdapter(doubleTapAdapter);
        doubleTap.setSelection(doubleTapSelection());
        panel.addView(doubleTap, new LinearLayout.LayoutParams(-1, dp(56)));

        TextView haptics = label("Tablet haptic strength");
        panel.addView(haptics);
        SeekBar hapticSlider = new SeekBar(this);
        hapticSlider.setMax(80);
        hapticSlider.setProgress(hapticMs);
        panel.addView(hapticSlider, new LinearLayout.LayoutParams(-1, dp(54)));

        TextView note = label("OnePlus Stylo 2 pen vibration is not exposed through standard Android APIs. The pen-side double-tap can work only if OxygenOS reports it as a standard stylus key or button event; tapping the pen tip twice on the page is ignored.");
        note.setPadding(0, dp(10), 0, 0);
        panel.addView(note);

        stylusEventView = label(lastStylusEvent);
        stylusEventView.setPadding(0, dp(10), 0, 0);
        panel.addView(stylusEventView);

        AlertDialog alert = new AlertDialog.Builder(this)
                .setTitle("Stylus")
                .setView(panel)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (dialog, which) -> {
                    pressureEnabled = pressure.isChecked();
                    palmRejectionEnabled = palm.isChecked();
                    barrelEraserEnabled = barrel.isChecked();
                    handwritingRecognitionEnabled = handwriting.isChecked();
                    groupRecognizedWords = grouping.isChecked();
                    doubleTapAction = actionFromSelection(doubleTap.getSelectedItemPosition());
                    hapticMs = hapticSlider.getProgress();
                    // Save recognized text size (dp)
                    try {
                        recognizedTextSizeDp = 12 + fontSeek.getProgress();
                    } catch (Exception ignored) {}
                    haptic(1f);
                    markDirty("Stylus settings saved");
                    // Refresh the editor UI so tools (like Recognize) update visibility
                    if (activeBookId != null) showEditor(activeBookId);
                })
                .setOnDismissListener(dialog -> stylusEventView = null)
                .show();

        if (alert.getWindow() != null) {
            alert.getWindow().setBackgroundDrawable(new ColorDrawable(surface));
        }
        int titleId = alert.getContext().getResources().getIdentifier("alertTitle", "id", "android");
        TextView alertTitle = alert.findViewById(titleId);
        if (alertTitle != null) alertTitle.setTextColor(ink);
        Button pos = alert.getButton(AlertDialog.BUTTON_POSITIVE);
        Button neg = alert.getButton(AlertDialog.BUTTON_NEGATIVE);
        if (pos != null) pos.setTextColor(ink);
        if (neg != null) neg.setTextColor(ink);
    }

    private CheckBox checkbox(String text, boolean checked) {
        CheckBox box = new CheckBox(this);
        box.setText(text);
        box.setTextColor(ink);
        box.setTextSize(16);
        box.setChecked(checked);
        box.setMinHeight(dp(48));
        return box;
    }

    private int doubleTapSelection() {
        if ("color".equals(doubleTapAction)) return 1;
        if ("page".equals(doubleTapAction)) return 2;
        if ("none".equals(doubleTapAction)) return 3;
        return 0;
    }

    private String actionFromSelection(int position) {
        if (position == 1) return "color";
        if (position == 2) return "page";
        if (position == 3) return "none";
        return "eraser";
    }

    private boolean isStylusHardwareKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_STYLUS_BUTTON_PRIMARY
                || keyCode == KeyEvent.KEYCODE_STYLUS_BUTTON_SECONDARY
                || keyCode == KeyEvent.KEYCODE_STYLUS_BUTTON_TERTIARY
                || keyCode == KeyEvent.KEYCODE_STYLUS_BUTTON_TAIL;
    }

    private boolean isStylusHardwareButton(int buttonState) {
        return (buttonState & (MotionEvent.BUTTON_STYLUS_PRIMARY | MotionEvent.BUTTON_STYLUS_SECONDARY)) != 0;
    }

    private void handleStylusHardwareGesture() {
        long now = System.currentTimeMillis();
        if (now - lastStylusHardwareGestureTime < 250) {
            return;
        }
        lastStylusHardwareGestureTime = now;
        performConfiguredDoubleTapAction();
    }

    private void recordStylusEvent(String eventName) {
        lastStylusEvent = String.format(Locale.getDefault(), "Last stylus hardware event: %s at %tT", eventName, System.currentTimeMillis());
        if (stylusEventView != null) {
            stylusEventView.setText(lastStylusEvent);
        }
        setStatus(lastStylusEvent);
    }

    private void performConfiguredDoubleTapAction() {
        if ("none".equals(doubleTapAction)) return;
        if ("eraser".equals(doubleTapAction)) {
            activeTool = activeTool == Stroke.TOOL_ERASER ? Stroke.TOOL_PEN : Stroke.TOOL_ERASER;
            haptic(1f);
            if (activeBookId != null) showEditor(activeBookId);
        } else if ("color".equals(doubleTapAction)) {
            int next = 0;
            for (int i = 0; i < penColors.length; i++) {
                if (penColors[i] == activeColor) next = (i + 1) % penColors.length;
            }
            activeColor = penColors[next];
            haptic(1f);
            if (activeBookId != null) showEditor(activeBookId);
        } else if ("page".equals(doubleTapAction) && activeBookId != null) {
            addPage();
        }
    }

    private void changePage(int direction) {
        Book book = activeBook();
        int next = book.pageIndex + direction;
        if (next < 0 || next >= book.pages.size()) return;
        animatePage(direction, () -> {
            book.pageIndex = next;
            book.updatedAt = System.currentTimeMillis();
            haptic(0.8f);
            markDirty("Page saved");
            showEditor(book.id);
        });
    }

    private void addPage() {
        Book book = activeBook();
        book.pages.add(book.pageIndex + 1, new Page(id("page")));
        book.pageIndex++;
        book.updatedAt = System.currentTimeMillis();
        haptic(1f);
        markDirty("New page saved");
        showEditor(book.id);
    }

    private void animatePage(int direction, Runnable after) {
        if (drawingView == null) {
            after.run();
            return;
        }
        drawingView.post(() -> {
            final int w = drawingView.getWidth();
            drawingView.setCameraDistance(dp(24000));
            // Forward: new page rolls in from right -> left
            if (direction > 0) {
                // Outgoing page: pivot left, roll/slide slightly left
                drawingView.setPivotX(0f);
                drawingView.setPivotY(drawingView.getHeight() / 2f);
                ObjectAnimator outRot = ObjectAnimator.ofFloat(drawingView, "rotationY", 0f, -60f);
                ObjectAnimator outTrans = ObjectAnimator.ofFloat(drawingView, "translationX", 0f, -w * 0.45f);
                ObjectAnimator outScale = ObjectAnimator.ofFloat(drawingView, "scaleX", 1f, 0.98f);
                AnimatorSet outSet = new AnimatorSet();
                outSet.playTogether(outRot, outTrans, outScale);
                outSet.setDuration(360);
                outSet.setInterpolator(new AccelerateInterpolator());
                outSet.addListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        after.run();
                        // Incoming page: come from right edge, pivot right and roll into place
                        if (drawingView != null) {
                            drawingView.post(() -> {
                                try {
                                    drawingView.setCameraDistance(dp(24000));
                                    drawingView.setPivotX(w);
                                    drawingView.setPivotY(drawingView.getHeight() / 2f);
                                    drawingView.setTranslationX(w * 0.6f);
                                    drawingView.setRotationY(60f);
                                    drawingView.setScaleX(0.98f);
                                    ObjectAnimator inRot = ObjectAnimator.ofFloat(drawingView, "rotationY", 60f, 0f);
                                    ObjectAnimator inTrans = ObjectAnimator.ofFloat(drawingView, "translationX", w * 0.6f, 0f);
                                    ObjectAnimator inScale = ObjectAnimator.ofFloat(drawingView, "scaleX", 0.98f, 1f);
                                    AnimatorSet inSet = new AnimatorSet();
                                    inSet.playTogether(inRot, inTrans, inScale);
                                    inSet.setDuration(360);
                                    inSet.setInterpolator(new DecelerateInterpolator());
                                    inSet.start();
                                } catch (Exception ignored) {
                                }
                            });
                        }
                    }
                });
                outSet.start();
            } else {
                // Backward: page rolls out from left -> right
                drawingView.setPivotX(drawingView.getWidth());
                drawingView.setPivotY(drawingView.getHeight() / 2f);
                ObjectAnimator outRot = ObjectAnimator.ofFloat(drawingView, "rotationY", 0f, 60f);
                ObjectAnimator outTrans = ObjectAnimator.ofFloat(drawingView, "translationX", 0f, w * 0.45f);
                ObjectAnimator outScale = ObjectAnimator.ofFloat(drawingView, "scaleX", 1f, 0.98f);
                AnimatorSet outSet = new AnimatorSet();
                outSet.playTogether(outRot, outTrans, outScale);
                outSet.setDuration(360);
                outSet.setInterpolator(new AccelerateInterpolator());
                outSet.addListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        after.run();
                        if (drawingView != null) {
                            drawingView.post(() -> {
                                try {
                                    drawingView.setCameraDistance(dp(24000));
                                    drawingView.setPivotX(0f);
                                    drawingView.setPivotY(drawingView.getHeight() / 2f);
                                    drawingView.setTranslationX(-w * 0.6f);
                                    drawingView.setRotationY(-60f);
                                    drawingView.setScaleX(0.98f);
                                    ObjectAnimator inRot = ObjectAnimator.ofFloat(drawingView, "rotationY", -60f, 0f);
                                    ObjectAnimator inTrans = ObjectAnimator.ofFloat(drawingView, "translationX", -w * 0.6f, 0f);
                                    ObjectAnimator inScale = ObjectAnimator.ofFloat(drawingView, "scaleX", 0.98f, 1f);
                                    AnimatorSet inSet = new AnimatorSet();
                                    inSet.playTogether(inRot, inTrans, inScale);
                                    inSet.setDuration(360);
                                    inSet.setInterpolator(new DecelerateInterpolator());
                                    inSet.start();
                                } catch (Exception ignored) {
                                }
                            });
                        }
                    }
                });
                outSet.start();
            }
        });
    }

    private void undoStroke() {
        Page page = activePage();
        if (page.strokes.isEmpty()) return;
        page.strokes.remove(page.strokes.size() - 1);
        activeBook().updatedAt = System.currentTimeMillis();
        if (drawingView != null) drawingView.clearSelection();
        markDirty("Undo saved");
        haptic(0.6f);
    }

    private void confirmClearPage() {
        if (activePage().strokes.isEmpty() && (activePage().recognizedTexts == null || activePage().recognizedTexts.isEmpty())) return;
        new AlertDialog.Builder(this)
                .setTitle("Clear page?")
                .setMessage("This removes all strokes and recognized text on the current page.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Clear", (dialog, which) -> {
                    activePage().strokes.clear();
                    if (activePage().recognizedTexts != null) activePage().recognizedTexts.clear();
                    activeBook().updatedAt = System.currentTimeMillis();
                    if (drawingView != null) drawingView.clearSelection();
                    markDirty("Page cleared");
                    haptic(1f);
                })
                .show();
    }

    private void confirmDeletePage() {
        Book book = activeBook();
        if (book == null) return;
        new AlertDialog.Builder(this)
                .setTitle("Delete page?")
                .setMessage("This will permanently remove the current page.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (dialog, which) -> {
                    int idx = book.pageIndex;
                    if (idx >= 0 && idx < book.pages.size()) {
                        book.pages.remove(idx);
                        if (book.pages.isEmpty()) book.pages.add(new Page(id("page")));
                        book.pageIndex = Math.max(0, Math.min(idx, book.pages.size() - 1));
                        book.updatedAt = System.currentTimeMillis();
                        if (drawingView != null) drawingView.clearSelection();
                        markDirty("Page deleted");
                        haptic(1f);
                        showEditor(book.id);
                    }
                })
                .show();
    }

    private void confirmDeleteBook() {
        Book book = activeBook();
        if (book == null) return;
        new AlertDialog.Builder(this)
                .setTitle("Delete book?")
                .setMessage("This will permanently remove the book and all its pages.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (dialog, which) -> {
                    books.remove(book);
                    if (books.isEmpty()) books.add(starterBook());
                    markDirty("Book deleted");
                    haptic(1f);
                    showShelf();
                })
                .show();
    }

    private void confirmDeleteSelectedBooks() {
        if (shelfSelectedBookIds.isEmpty()) return;
        new AlertDialog.Builder(this)
                .setTitle("Delete selected books?")
                .setMessage("This will permanently remove the selected book(s).")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (dialog, which) -> {
                    // Remove all books whose ids are in the selection set
                    books.removeIf(b -> shelfSelectedBookIds.contains(b.id));
                    if (books.isEmpty()) books.add(starterBook());
                    shelfSelectedBookIds.clear();
                    shelfSelectionMode = false;
                    markDirty("Books deleted");
                    haptic(1f);
                    showShelf();
                })
                .show();
    }

    private void ensureInkModelReady(Runnable onReady) {
        // Delegate to InkRecognizerManager
        if (inkManager == null) inkManager = new InkRecognizerManager(this);
        inkManager.ensureModelReady(onReady);
    }

    // Debug helper: construct a small synthetic Ink and run recognition to force
    // the native initializer / model-download codepath so we can capture full logs.
    private void runSyntheticRecognitionTest() {
        if (inkManager == null) inkManager = new InkRecognizerManager(this);
        inkManager.runSyntheticRecognitionTest();
    }

    private void recognizeSelectedStrokes() {
        if (drawingView == null) return;
        ArrayList<Stroke> selected = drawingView.getSelectedStrokes();
        if (selected.isEmpty()) {
            setStatus("No strokes selected");
            return;
        }
        recognizeStrokes(selected, true);
    }

    // Shared recognition helper used for auto and manual recognition (delegates to InkRecognizerManager)
    private void recognizeStrokes(ArrayList<Stroke> strokes, boolean removeAfter) {
        if (strokes == null || strokes.isEmpty()) return;
        if (drawingView == null) return;
        if (inkManager == null) inkManager = new InkRecognizerManager(this);
        final int w = drawingView.getWidth();
        final int h = drawingView.getHeight();
        runOnUiThread(() -> setStatus("Recognizing..."));
        inkManager.recognizeStrokes(strokes, w, h, new InkRecognizerManager.RecognitionListener() {
            @Override
            public void onSuccess(String rawText, float confidence) {
                String normalized = normalizeRecognizedText(rawText == null ? "" : rawText);
                applyRecognitionResult(strokes, normalized, confidence, removeAfter);
            }

            @Override
            public void onFailure(Exception e) {
                Log.e("InkRec", "Recognition failed", e);
                runOnUiThread(() -> setStatus("Recognition failed: " + (e == null ? "" : e.getMessage())));
            }
        });
    }

    private void applyRecognitionResult(ArrayList<Stroke> strokes, String normalized, float confidence, boolean removeAfter) {
        try {
            Log.d("InkRec", "Recognized text='" + normalized + "'");
            final String displayText = normalized;
            runOnUiThread(() -> setStatus("Recognized: " + displayText));
            // compute bounds of strokes to place text
            float left = Float.MAX_VALUE, right = 0f, top = Float.MAX_VALUE, bottom = 0f;
            int w = drawingView.getWidth();
            int h = drawingView.getHeight();
            for (Stroke s : strokes) {
                for (InkPoint p : s.points) {
                    float px = p.x * w, py = p.y * h;
                    left = Math.min(left, px);
                    right = Math.max(right, px);
                    top = Math.min(top, py);
                    bottom = Math.max(bottom, py);
                }
            }
            float centerY = (top + bottom) / 2f;
            int gap = dp(44);
            float nearestLine = Math.round(centerY / gap) * gap;
            float normX = left / (float) w;
            float normY = nearestLine / (float) h;
            // Use uniform recognized text size from stylus setting (dp -> normalized)
            float normSize = dp(recognizedTextSizeDp) / (float) h;
            int rtColor = activeColor;
            try {
                if (strokes != null && !strokes.isEmpty()) rtColor = strokes.get(0).color;
            } catch (Exception ignored) {}
            Page page = activePage();
            // Split normalized text into words and lay them out with nearly-uniform spacing.
            String recogStr = normalized == null ? "" : normalized;
            String groupId = groupRecognizedWords ? id("rtg") : null;
            Pattern wordPat = Pattern.compile("\\S+");
            Matcher m = wordPat.matcher(recogStr);
            ArrayList<String> words = new ArrayList<>();
            ArrayList<Integer> gapCounts = new ArrayList<>();
            int lastEnd = -1;
            while (m.find()) {
                words.add(m.group());
                if (lastEnd >= 0) gapCounts.add(m.start() - lastEnd);
                lastEnd = m.end();
            }
            if (words.isEmpty()) {
                // nothing recognized
            } else if (words.size() == 1) {
                RecognizedText rt = new RecognizedText(id("rt"), words.get(0), normX, normY, normSize, confidence, rtColor);
                rt.groupId = groupId;
                page.recognizedTexts.add(rt);
            } else {
                // prepare paint for measuring
                Paint measure = new Paint();
                measure.setAntiAlias(true);
                float textSizePx = normSize * h;
                measure.setTextSize(textSizePx);
                // measure widths
                ArrayList<Float> widths = new ArrayList<>();
                float totalWordWidth = 0f;
                for (String wstr : words) {
                    float ww = measure.measureText(wstr);
                    widths.add(ww);
                    totalWordWidth += ww;
                }
                float boundingWidth = Math.max(4f, right - left);
                int numGaps = words.size() - 1;
                // detect if user included extra spaces (weight gaps by original whitespace length)
                ArrayList<Integer> weights = new ArrayList<>();
                int sumWeights = 0;
                boolean hasExtra = false;
                for (int gc : gapCounts) {
                    int wght = gc <= 1 ? 1 : gc; // preserve multiple spaces
                    if (gc > 1) hasExtra = true;
                    weights.add(wght);
                    sumWeights += wght;
                }
                if (sumWeights == 0) sumWeights = numGaps; // fallback
                float minGap = dp(4);
                float availableGapWidth = boundingWidth - totalWordWidth;
                float unitGap = availableGapWidth > 0f ? (availableGapWidth / (float) sumWeights) : minGap;
                // if unitGap is very small, allow minimal spacing
                if (unitGap < minGap) unitGap = minGap;
                // place words starting at left
                float curX = left;
                for (int i = 0; i < words.size(); i++) {
                    String wstr = words.get(i);
                    float ww = widths.get(i);
                    float wordNormX = curX / (float) w;
                    RecognizedText rt = new RecognizedText(id("rt"), wstr, wordNormX, normY, normSize, confidence, rtColor);
                    rt.groupId = groupId;
                    page.recognizedTexts.add(rt);
                    curX += ww;
                    if (i < numGaps) {
                        int wght = weights.get(i);
                        curX += unitGap * wght;
                    }
                }
            }
            if (removeAfter && confidence >= RECOGNITION_CONFIDENCE_THRESHOLD) {
                java.util.Set<String> ids = new java.util.HashSet<>();
                for (Stroke s : strokes) ids.add(s.id);
                if (drawingView != null) drawingView.removeStrokesById(ids);
            }
            markDirty("Recognition saved");
            runOnUiThread(() -> showEditor(activeBookId));
        } catch (Exception e) {
            Log.e("InkRec", "applyRecognitionResult failed", e);
            runOnUiThread(() -> setStatus("Recognition failed"));
        }
    }

    private Book activeBook() {
        if (activeBookId != null) {
            for (Book book : books) {
                if (book.id.equals(activeBookId)) return book;
            }
        }
        return books.get(0);
    }

    private Page activePage() {
        Book book = activeBook();
        return book.pages.get(book.pageIndex);
    }

    private void markDirty(String status) {
        setStatus(status);
        handler.removeCallbacks(saveRunnable);
        handler.postDelayed(saveRunnable, SAVE_DELAY_MS);
    }

    private void setStatus(String status) {
        if (statusView != null) statusView.setText(status);
    }

    private String normalizeRecognizedText(String text) {
        if (text == null) return "";
        String s = text.trim();
        s = s.replaceAll("\\s+", " ");
        s = s.replace('\u2013', '-').replace('\u2014', '-');
        s = s.replace("\uFEFF", "");
        return s;
    }

    private void saveNow() {
        try {
            JSONObject json = new JSONObject();
            json.put("settingsVersion", SETTINGS_VERSION);
            json.put("darkMode", darkMode);
            json.put("pressure", pressureEnabled);
            json.put("palm", palmRejectionEnabled);
            json.put("barrel", barrelEraserEnabled);
            json.put("doubleTap", doubleTapAction);
            json.put("hapticMs", hapticMs);
            json.put("handwriting", handwritingRecognitionEnabled);
            json.put("groupRecognizedWords", groupRecognizedWords);
            json.put("recognizedTextSizeDp", recognizedTextSizeDp);
            json.put("penSize", penSize);
            json.put("eraserSize", eraserSize);
            JSONArray bookArray = new JSONArray();
            for (Book book : books) bookArray.put(book.toJson());
            json.put("books", bookArray);
            try (FileOutputStream output = openFileOutput(STATE_FILE, MODE_PRIVATE)) {
                output.write(json.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (statusView != null) {
                statusView.setText(String.format(Locale.getDefault(), "Autosaved %tR", System.currentTimeMillis()));
            }
        } catch (JSONException | IOException ignored) {
            if (statusView != null) statusView.setText("Save failed");
        }
    }

    private void loadState() {
        String raw = readStateFile();
        if (raw != null) {
            try {
                JSONObject json = new JSONObject(raw);
                int settingsVersion = json.optInt("settingsVersion", 1);
                darkMode = json.optBoolean("darkMode", false);
                pressureEnabled = json.optBoolean("pressure", true);
                palmRejectionEnabled = json.optBoolean("palm", true);
                barrelEraserEnabled = settingsVersion < 2 ? false : json.optBoolean("barrel", false);
                doubleTapAction = json.optString("doubleTap", "eraser");
                hapticMs = json.optInt("hapticMs", 18);
                handwritingRecognitionEnabled = json.optBoolean("handwriting", false);
                groupRecognizedWords = json.optBoolean("groupRecognizedWords", true);
                recognizedTextSizeDp = (float) json.optDouble("recognizedTextSizeDp", 18.0);
                penSize = (float) json.optDouble("penSize", 5);
                eraserSize = (float) json.optDouble("eraserSize", 30);
                JSONArray bookArray = json.optJSONArray("books");
                if (bookArray != null) {
                    for (int i = 0; i < bookArray.length(); i++) {
                        books.add(Book.fromJson(bookArray.getJSONObject(i)));
                    }
                }
            } catch (JSONException ignored) {
                books.clear();
            }
        }
        if (books.isEmpty()) books.add(starterBook());
    }

    private String readStateFile() {
        File file = new File(getFilesDir(), STATE_FILE);
        if (!file.exists()) return null;
        try (FileInputStream input = new FileInputStream(file);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            return output.toString(StandardCharsets.UTF_8.name());
        } catch (IOException ignored) {
            return null;
        }
    }

    private Book starterBook() {
        Book book = new Book();
        book.id = id("book");
        book.title = "OnePlus Pad Ideas";
        book.coverIndex = 0;
        book.pageIndex = 0;
        book.updatedAt = System.currentTimeMillis();
        book.pages.add(new Page(id("page")));
        return book;
    }

    private void haptic(float multiplier) {
        int ms = Math.round(hapticMs * multiplier);
        if (ms <= 0) return;
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26 && vibrator != null && vibrator.hasVibrator()) {
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK));
                } else {
                    vibrator.vibrate(VibrationEffect.createOneShot(Math.min(120, ms), VibrationEffect.DEFAULT_AMPLITUDE));
                }
            } else if (root != null) {
                root.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
            }
        } catch (SecurityException ignored) {
            if (root != null) root.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
        }
    }

    private Button iconButton(String text) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(text);
        button.setTextSize(13);
        button.setTextColor(ink);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(4), 0, dp(4), 0);
        button.setBackground(round(surfaceStrong, line, dp(8)));
        return button;
    }

    private Button primaryButton(String text) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(text);
        button.setTextColor(Color.WHITE);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setBackground(round(accent, accent, dp(8)));
        return button;
    }

    private TextView label(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(muted);
        view.setTextSize(14);
        view.setLineSpacing(0, 1.1f);
        return view;
    }

    private View space(int width, int height) {
        Space view = new Space(this);
        view.setLayoutParams(new LinearLayout.LayoutParams(width, height));
        return view;
    }

    private GradientDrawable round(int fill, int stroke, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setStroke(dp(1), stroke);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private GradientDrawable bookCover(int index) {
        int[][] stops = {
                {Color.rgb(25, 50, 74), Color.rgb(27, 127, 121)},
                {Color.rgb(45, 90, 65), Color.rgb(157, 187, 99)},
                {Color.rgb(198, 79, 61), Color.rgb(242, 184, 75)},
                {Color.rgb(86, 48, 93), Color.rgb(209, 122, 136)}
        };
        int[] colors = stops[Math.max(0, Math.min(index, stops.length - 1))];
        GradientDrawable drawable = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
        drawable.setCornerRadius(dp(9));
        return drawable;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private int getStatusBarInset() {
        int resourceId = getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (resourceId > 0) {
            return getResources().getDimensionPixelSize(resourceId);
        }
        return dp(24);
    }

    private String id(String prefix) {
        return prefix + "-" + Long.toString(System.currentTimeMillis(), 36) + "-" + Integer.toString((int) (Math.random() * 100000), 36);
    }

    private abstract static class SimpleSeekBarChangeListener implements SeekBar.OnSeekBarChangeListener {
        @Override public void onStartTrackingTouch(SeekBar seekBar) {}
        @Override public void onStopTrackingTouch(SeekBar seekBar) {}
    }

    private class DrawingPageView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint selectionPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint eraserPreviewPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Set<String> selectedIds = new HashSet<>();
        private Page page;
        private Stroke currentStroke;
        private int currentPointerId = -1;
        private boolean currentEraserMode;
        private boolean erasedInCurrentGesture;
        private boolean eraserPreviewVisible;
        private float eraserPreviewX;
        private float eraserPreviewY;
        private RectF selectedRect;
        private RectF selectionStartRect;
        private float selectionStartX;
        private float selectionStartY;
        private float moveLastX;
        private float moveLastY;
        private boolean movingSelection;
        private float swipeStartX;
        private float swipeStartY;
        private boolean trackingSwipe;
        private long swipeStartTime;

        DrawingPageView(Context context) {
            super(context);
            setLayerType(View.LAYER_TYPE_HARDWARE, null);
            setFocusable(true);
            selectionPaint.setStyle(Paint.Style.STROKE);
            selectionPaint.setStrokeWidth(dp(2));
            selectionPaint.setColor(accent);
            selectionPaint.setPathEffect(new DashPathEffect(new float[]{12, 9}, 0));
            eraserPreviewPaint.setStyle(Paint.Style.STROKE);
            eraserPreviewPaint.setStrokeWidth(dp(2));
            eraserPreviewPaint.setColor(accent);
            textPaint.setColor(ink);
            textPaint.setTextSize(dp(18));
            textPaint.setTextAlign(Paint.Align.LEFT);
        }

        void setPage(Page page) {
            this.page = page;
            // Reset auto-recognition index when page changes
            lastAutoRecognizedIndex = page == null ? 0 : page.strokes.size();
            invalidate();
        }

        void clearSelection() {
            selectedIds.clear();
            selectedRect = null;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            drawPaper(canvas);
            if (page == null) return;

            int layer = canvas.saveLayer(0, 0, getWidth(), getHeight(), null);
            for (Stroke stroke : page.strokes) {
                drawStroke(canvas, stroke);
            }
            canvas.restoreToCount(layer);

            if (selectedRect != null) {
                canvas.drawRect(toPixels(selectedRect), selectionPaint);
            }
            // Draw recognized text overlays
            if (page != null && page.recognizedTexts != null) {
                for (RecognizedText rt : page.recognizedTexts) {
                    float px = rt.x * getWidth();
                    float py = rt.y * getHeight();
                    float oldSize = textPaint.getTextSize();
                    int oldColor = textPaint.getColor();
                    Paint.Style oldStyle = textPaint.getStyle();
                    float oldStroke = textPaint.getStrokeWidth();
                    // Use stored color and uniform size
                    textPaint.setColor(rt.color);
                    textPaint.setStyle(Paint.Style.FILL_AND_STROKE);
                    float textSizePx = rt.size > 0f ? rt.size * getHeight() : dp(recognizedTextSizeDp);
                    textPaint.setTextSize(textSizePx);
                    textPaint.setStrokeWidth(Math.max(1f, dp(1)));
                    canvas.drawText(rt.text, px, py, textPaint);
                    textPaint.setTextSize(oldSize);
                    textPaint.setColor(oldColor);
                    textPaint.setStyle(oldStyle);
                    textPaint.setStrokeWidth(oldStroke);
                }
            }
            if (eraserPreviewVisible) {
                float radius = eraserRadiusPx();
                canvas.drawCircle(eraserPreviewX * getWidth(), eraserPreviewY * getHeight(), radius, eraserPreviewPaint);
            }
        }

        private void drawPaper(Canvas canvas) {
            canvas.drawColor(pageColor);
            linePaint.setStrokeWidth(dp(1));
            linePaint.setColor(darkMode ? Color.argb(24, 236, 242, 255) : Color.argb(34, 65, 99, 119));
            int gap = dp(44);
            for (int y = gap; y < getHeight(); y += gap) {
                canvas.drawLine(0, y, getWidth(), y, linePaint);
            }
            linePaint.setColor(Color.argb(darkMode ? 70 : 86, 225, 82, 62));
            linePaint.setStrokeWidth(dp(2));
            canvas.drawLine(dp(64), 0, dp(64), getHeight(), linePaint);
        }

        private void drawStroke(Canvas canvas, Stroke stroke) {
            if (stroke.points.isEmpty()) return;
            paint.reset();
            paint.setAntiAlias(true);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStyle(Paint.Style.STROKE);

            if (stroke.tool == Stroke.TOOL_ERASER) {
                paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
                paint.setAlpha(255);
            } else {
                paint.setColor(stroke.color);
                paint.setAlpha(stroke.tool == Stroke.TOOL_HIGHLIGHTER ? 92 : 255);
                paint.setXfermode(null);
            }

            for (int i = 1; i < stroke.points.size(); i++) {
                InkPoint a = stroke.points.get(i - 1);
                InkPoint b = stroke.points.get(i);
                paint.setStrokeWidth(strokeWidth(stroke, b));
                canvas.drawLine(a.x * getWidth(), a.y * getHeight(), b.x * getWidth(), b.y * getHeight(), paint);
            }

            if (stroke.points.size() == 1) {
                InkPoint point = stroke.points.get(0);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(point.x * getWidth(), point.y * getHeight(), Math.max(1f, stroke.size / 2f), paint);
            }
            paint.setXfermode(null);
        }

        private float strokeWidth(Stroke stroke, InkPoint point) {
            float pressure = pressureEnabled ? Math.max(0.28f, point.pressure) : 0.75f;
            float tiltBoost = stroke.tool == Stroke.TOOL_HIGHLIGHTER ? 1.7f : 1f + Math.min(0.35f, Math.abs(point.tilt) / 1.3f);
            return Math.max(1f, stroke.size * pressure * tiltBoost);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (palmRejectionEnabled && event.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER && currentPointerId != -1) {
                return true;
            }
            int toolType = event.getToolType(0);

            if (action == MotionEvent.ACTION_DOWN) {
                requestFocus();
                currentPointerId = event.getPointerId(0);
                float x = clamp(event.getX() / Math.max(1, getWidth()));
                float y = clamp(event.getY() / Math.max(1, getHeight()));

                // If finger input (and not selection), treat as a potential page-swipe
                if (toolType == MotionEvent.TOOL_TYPE_FINGER && activeTool != Stroke.TOOL_SELECT) {
                    swipeStartX = event.getX();
                    swipeStartY = event.getY();
                    swipeStartTime = System.currentTimeMillis();
                    trackingSwipe = true;
                    return true;
                }
                trackingSwipe = false;

                if (activeTool == Stroke.TOOL_SELECT) {
                    beginSelection(x, y);
                    stylusContactFeedback(event);
                    return true;
                }

                boolean barrelErase = barrelEraserEnabled
                        && toolType == MotionEvent.TOOL_TYPE_STYLUS
                        && (event.getButtonState() & MotionEvent.BUTTON_STYLUS_SECONDARY) != 0;
                currentEraserMode = barrelErase || activeTool == Stroke.TOOL_ERASER;
                if (currentEraserMode) {
                    erasedInCurrentGesture = false;
                    updateEraserPreview(x, y);
                    eraseAt(x, y);
                    stylusContactFeedback(event);
                    invalidate();
                    return true;
                }

                // Only create strokes for stylus input (finger input is reserved for swipes)
                if (toolType == MotionEvent.TOOL_TYPE_STYLUS) {
                    currentStroke = new Stroke();
                    currentStroke.id = id("stroke");
                    currentStroke.tool = activeTool;
                    currentStroke.color = activeColor;
                    currentStroke.size = penSize;
                    currentStroke.points.add(pointFromEvent(event));
                    page.strokes.add(currentStroke);
                    stylusContactFeedback(event);
                    invalidate();
                    return true;
                }
                return true;
            }

            if (event.getPointerId(0) != currentPointerId) return true;

            if (action == MotionEvent.ACTION_MOVE) {
                float moveX = clamp(event.getX() / Math.max(1, getWidth()));
                float moveY = clamp(event.getY() / Math.max(1, getHeight()));
                if (currentEraserMode) {
                    for (int i = 0; i < event.getHistorySize(); i++) {
                        InkPoint point = pointFromHistoricalEvent(event, i);
                        eraseAt(point.x, point.y);
                    }
                    updateEraserPreview(moveX, moveY);
                    eraseAt(moveX, moveY);
                    setStatus("Erasing...");
                    invalidate();
                    return true;
                }
                if (activeTool == Stroke.TOOL_SELECT) {
                    updateSelection(moveX, moveY);
                    return true;
                }
                if (currentStroke != null) {
                    for (int i = 0; i < event.getHistorySize(); i++) {
                        currentStroke.points.add(pointFromHistoricalEvent(event, i));
                    }
                    currentStroke.points.add(pointFromEvent(event));
                    activeBook().updatedAt = System.currentTimeMillis();
                    setStatus("Writing...");
                    // Debounce auto-recognition while the user is writing
                    MainActivity.this.handler.removeCallbacks(autoRecognizeRunnable);
                    MainActivity.this.handler.postDelayed(autoRecognizeRunnable, 800);
                    invalidate();
                    return true;
                }
            }

            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                // If we were tracking a finger swipe, evaluate it now (on release)
                if (trackingSwipe && toolType == MotionEvent.TOOL_TYPE_FINGER) {
                    float dxPx = event.getX() - swipeStartX;
                    float dyPx = event.getY() - swipeStartY;
                    if (Math.abs(dxPx) > dp(80) && Math.abs(dyPx) < dp(60)) {
                        int direction = dxPx < 0 ? 1 : -1;
                        trackingSwipe = false;
                        currentPointerId = -1;
                        MainActivity.this.changePage(direction);
                        return true;
                    }
                    trackingSwipe = false;
                }
                if (activeTool == Stroke.TOOL_SELECT) {
                    finishSelection();
                } else if (currentEraserMode) {
                    currentEraserMode = false;
                    eraserPreviewVisible = false;
                    if (erasedInCurrentGesture) {
                        activeBook().updatedAt = System.currentTimeMillis();
                        markDirty("Erased");
                    }
                    invalidate();
                } else if (currentStroke != null) {
                    currentStroke = null;
                    activeBook().updatedAt = System.currentTimeMillis();
                    markDirty("Saving...");
                    // Schedule a near-immediate recognition of the newly finished stroke(s)
                    MainActivity.this.handler.removeCallbacks(autoRecognizeRunnable);
                    MainActivity.this.handler.postDelayed(autoRecognizeRunnable, 450);
                }
                trackingSwipe = false;
                currentPointerId = -1;
                return true;
            }
            return true;
        }

        private InkPoint pointFromEvent(MotionEvent event) {
            return new InkPoint(
                    clamp(event.getX() / Math.max(1, getWidth())),
                    clamp(event.getY() / Math.max(1, getHeight())),
                    Math.max(0.05f, event.getPressure()),
                    event.getAxisValue(MotionEvent.AXIS_TILT)
            );
        }

        private InkPoint pointFromHistoricalEvent(MotionEvent event, int index) {
            return new InkPoint(
                    clamp(event.getHistoricalX(index) / Math.max(1, getWidth())),
                    clamp(event.getHistoricalY(index) / Math.max(1, getHeight())),
                    Math.max(0.05f, event.getHistoricalPressure(index)),
                    event.getHistoricalAxisValue(MotionEvent.AXIS_TILT, index)
            );
        }

        private void updateEraserPreview(float x, float y) {
            eraserPreviewVisible = true;
            eraserPreviewX = x;
            eraserPreviewY = y;
        }

        private float eraserRadiusPx() {
            return Math.max(dp(3), eraserSize);
        }

        private void eraseAt(float x, float y) {
            if (page == null) return;
            if (page.strokes.isEmpty() && (page.recognizedTexts == null || page.recognizedTexts.isEmpty())) return;
            boolean removed = false;
            for (int i = page.strokes.size() - 1; i >= 0; i--) {
                Stroke stroke = page.strokes.get(i);
                if (stroke.tool == Stroke.TOOL_ERASER) continue;
                if (strokeTouchesEraser(stroke, x, y)) {
                    selectedIds.remove(stroke.id);
                    page.strokes.remove(i);
                    removed = true;
                }
            }
            // Also erase recognized text items if the eraser touches them
                if (page.recognizedTexts != null) {
                    for (int i = page.recognizedTexts.size() - 1; i >= 0; i--) {
                        RecognizedText rt = page.recognizedTexts.get(i);
                        if (recognizedTextTouchesEraser(rt, x, y)) {
                            page.recognizedTexts.remove(i);
                            removed = true;
                        }
                    }
                }
            if (removed) {
                erasedInCurrentGesture = true;
                updateSelectedRectFromStrokes();
            }
        }

        private boolean strokeTouchesEraser(Stroke stroke, float x, float y) {
            if (stroke.points.isEmpty()) return false;
            float cx = x * getWidth();
            float cy = y * getHeight();
            float hitRadius = eraserRadiusPx() + Math.max(1f, stroke.size * 0.5f);

            if (stroke.points.size() == 1) {
                InkPoint point = stroke.points.get(0);
                float px = point.x * getWidth();
                float py = point.y * getHeight();
                return Math.hypot(cx - px, cy - py) <= hitRadius;
            }

            for (int i = 1; i < stroke.points.size(); i++) {
                InkPoint a = stroke.points.get(i - 1);
                InkPoint b = stroke.points.get(i);
                float ax = a.x * getWidth();
                float ay = a.y * getHeight();
                float bx = b.x * getWidth();
                float by = b.y * getHeight();
                if (distanceToSegment(cx, cy, ax, ay, bx, by) <= hitRadius) {
                    return true;
                }
            }
            return false;
        }

        private boolean recognizedTextTouchesEraser(RecognizedText rt, float x, float y) {
            if (rt == null || rt.text == null || rt.text.isEmpty()) return false;
            float cx = x * getWidth();
            float cy = y * getHeight();
            float textSizePx = rt.size > 0f ? rt.size * getHeight() : dp(recognizedTextSizeDp);
            Paint p = new Paint(textPaint);
            p.setTextSize(textSizePx);
            float textWidth = p.measureText(rt.text);
            Paint.FontMetrics fm = p.getFontMetrics();
            float ascent = Math.abs(fm.ascent);
            float descent = Math.abs(fm.descent);
            float left = rt.x * getWidth();
            float right = left + textWidth;
            float top = rt.y * getHeight() - ascent;
            float bottom = rt.y * getHeight() + descent;
            float hitRadius = eraserRadiusPx();
            // Quick bounding check expanded by hit radius
            if (cx < left - hitRadius || cx > right + hitRadius || cy < top - hitRadius || cy > bottom + hitRadius) return false;
            float nearestX = Math.max(left, Math.min(cx, right));
            float nearestY = Math.max(top, Math.min(cy, bottom));
            float dx = cx - nearestX;
            float dy = cy - nearestY;
            return dx * dx + dy * dy <= hitRadius * hitRadius;
        }

        private float distanceToSegment(float px, float py, float ax, float ay, float bx, float by) {
            float dx = bx - ax;
            float dy = by - ay;
            float lengthSquared = dx * dx + dy * dy;
            if (lengthSquared == 0f) {
                return (float) Math.hypot(px - ax, py - ay);
            }
            float t = ((px - ax) * dx + (py - ay) * dy) / lengthSquared;
            t = Math.max(0f, Math.min(1f, t));
            float nearestX = ax + t * dx;
            float nearestY = ay + t * dy;
            return (float) Math.hypot(px - nearestX, py - nearestY);
        }

        private void stylusContactFeedback(MotionEvent event) {
            if (event.getToolType(0) != MotionEvent.TOOL_TYPE_STYLUS || hapticMs <= 0) {
                return;
            }
            performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
            haptic(1f);
        }

        private void beginSelection(float x, float y) {
            if (selectedRect != null && selectedRect.contains(x, y) && !selectedIds.isEmpty()) {
                movingSelection = true;
                moveLastX = x;
                moveLastY = y;
                return;
            }
            selectedIds.clear();
            selectionStartX = x;
            selectionStartY = y;
            selectedRect = new RectF(x, y, x, y);
            selectionStartRect = new RectF(selectedRect);
            movingSelection = false;
            invalidate();
        }

        private void updateSelection(float x, float y) {
            if (movingSelection) {
                float dx = x - moveLastX;
                float dy = y - moveLastY;
                for (Stroke stroke : page.strokes) {
                    if (!selectedIds.contains(stroke.id)) continue;
                    for (InkPoint point : stroke.points) {
                        point.x = clamp(point.x + dx);
                        point.y = clamp(point.y + dy);
                    }
                }
                // Move recognized text items that are selected
                if (page.recognizedTexts != null) {
                    for (RecognizedText rt : page.recognizedTexts) {
                        if (!selectedIds.contains(rt.id)) continue;
                        rt.x = clamp(rt.x + dx);
                        rt.y = clamp(rt.y + dy);
                    }
                }
                moveLastX = x;
                moveLastY = y;
                updateSelectedRectFromStrokes();
                activeBook().updatedAt = System.currentTimeMillis();
                setStatus("Moving selection...");
                invalidate();
                return;
            }
            if (selectionStartRect == null) return;
            selectedRect = new RectF(
                    Math.min(selectionStartX, x),
                    Math.min(selectionStartY, y),
                    Math.max(selectionStartX, x),
                    Math.max(selectionStartY, y)
            );
            invalidate();
        }

        private void finishSelection() {
            if (movingSelection) {
                movingSelection = false;
                markDirty("Selection moved");
                return;
            }
            if (selectedRect == null) return;
            selectedIds.clear();
            for (Stroke stroke : page.strokes) {
                if (stroke.tool != Stroke.TOOL_ERASER && strokeIntersects(stroke, selectedRect)) {
                    selectedIds.add(stroke.id);
                }
            }
            // Also select recognized text items intersecting the selection rectangle
            if (page.recognizedTexts != null) {
                for (RecognizedText rt : page.recognizedTexts) {
                    RectF rtb = recognizedTextBoundsNormalized(rt);
                    if (rtb == null) continue;
                    if (RectF.intersects(rtb, selectedRect)) {
                        if (groupRecognizedWords && rt.groupId != null) {
                            // select all texts in the same group
                            String gid = rt.groupId;
                            for (RecognizedText r2 : page.recognizedTexts) {
                                if (gid.equals(r2.groupId)) selectedIds.add(r2.id);
                            }
                        } else {
                            selectedIds.add(rt.id);
                        }
                    }
                }
            }
            updateSelectedRectFromStrokes();
            selectionStartRect = null;
            haptic(0.8f);
            invalidate();
            // If handwriting recognition is enabled, trigger recognition for the selected strokes shortly after selection
            if (handwritingRecognitionEnabled) {
                MainActivity.this.handler.postDelayed(() -> recognizeSelectedStrokes(), 250);
            }
        }

        private boolean strokeIntersects(Stroke stroke, RectF rect) {
            for (InkPoint point : stroke.points) {
                if (rect.contains(point.x, point.y)) return true;
            }
            return false;
        }

        private void updateSelectedRectFromStrokes() {
            RectF rect = null;
            for (Stroke stroke : page.strokes) {
                if (!selectedIds.contains(stroke.id) || stroke.points.isEmpty()) continue;
                RectF bounds = strokeBounds(stroke);
                if (rect == null) rect = new RectF(bounds);
                else rect.union(bounds);
            }
            // Include recognized text bounds for selected text items
            if (page.recognizedTexts != null) {
                for (RecognizedText rt : page.recognizedTexts) {
                    if (!selectedIds.contains(rt.id)) continue;
                    RectF rtb = recognizedTextBoundsNormalized(rt);
                    if (rtb == null) continue;
                    if (rect == null) rect = new RectF(rtb);
                    else rect.union(rtb);
                }
            }
            selectedRect = rect;
        }

        private RectF recognizedTextBoundsNormalized(RecognizedText rt) {
            if (rt == null || rt.text == null || rt.text.isEmpty()) return null;
            float textSizePx = rt.size > 0f ? rt.size * getHeight() : dp(recognizedTextSizeDp);
            Paint p = new Paint(textPaint);
            p.setTextSize(textSizePx);
            float textWidth = p.measureText(rt.text);
            Paint.FontMetrics fm = p.getFontMetrics();
            float ascent = Math.abs(fm.ascent);
            float descent = Math.abs(fm.descent);
            float leftPx = rt.x * getWidth();
            float topPx = rt.y * getHeight() - ascent;
            float rightPx = leftPx + textWidth;
            float bottomPx = rt.y * getHeight() + descent;
            return new RectF(leftPx / getWidth(), topPx / getHeight(), rightPx / getWidth(), bottomPx / getHeight());
        }

        private RectF strokeBounds(Stroke stroke) {
            float left = 1f;
            float top = 1f;
            float right = 0f;
            float bottom = 0f;
            for (InkPoint point : stroke.points) {
                left = Math.min(left, point.x);
                top = Math.min(top, point.y);
                right = Math.max(right, point.x);
                bottom = Math.max(bottom, point.y);
            }
            return new RectF(left, top, right, bottom);
        }

        private RectF toPixels(RectF rect) {
            return new RectF(rect.left * getWidth(), rect.top * getHeight(), rect.right * getWidth(), rect.bottom * getHeight());
        }

        // Auto-recognition state
        private int lastAutoRecognizedIndex = 0;
        private final Runnable autoRecognizeRunnable = new Runnable() {
            @Override
            public void run() {
                if (!handwritingRecognitionEnabled) return;
                if (page == null) return;
                int total = page.strokes.size();
                if (total <= lastAutoRecognizedIndex) return;
                ArrayList<Stroke> toRec = new ArrayList<>();
                for (int i = lastAutoRecognizedIndex; i < total; i++) toRec.add(page.strokes.get(i));
                lastAutoRecognizedIndex = total;
                recognizeStrokes(toRec, true);
            }
        };

        private float clamp(float value) {
            return Math.max(0f, Math.min(1f, value));
        }

        public ArrayList<Stroke> getSelectedStrokes() {
            ArrayList<Stroke> list = new ArrayList<>();
            if (page == null) return list;
            for (Stroke stroke : page.strokes) {
                if (selectedIds.contains(stroke.id)) list.add(stroke);
            }
            return list;
        }

        public void removeStrokesById(Set<String> ids) {
            if (page == null || ids.isEmpty()) return;
            for (int i = page.strokes.size() - 1; i >= 0; i--) {
                if (ids.contains(page.strokes.get(i).id)) page.strokes.remove(i);
            }
            // Also remove any recognized text entries whose ids are in the set
            if (page.recognizedTexts != null) {
                for (int i = page.recognizedTexts.size() - 1; i >= 0; i--) {
                    if (ids.contains(page.recognizedTexts.get(i).id)) page.recognizedTexts.remove(i);
                }
            }
            selectedIds.removeAll(ids);
            // Reset auto-recognition index when strokes are removed to avoid indexing errors
            lastAutoRecognizedIndex = page.strokes.size();
            invalidate();
        }

        public Set<String> getSelectedIds() {
            return new HashSet<>(selectedIds);
        }
    }

    // Book, Page and RecognizedText are now top-level classes in their own files.

}
