package br.app.eschatia;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextWatcher;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.AtomicFile;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedDispatcher;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class MainActivity extends Activity {
    private static final int WHITE = Color.WHITE;
    private static final int MUTED = 0xffadadad;
    private static final int HINT = 0xff858585;
    private static final int PHRASE_FADE_MS = 300;
    private static final int PHRASE_HOLD_MS = 5_000;
    private static final int RULE = 0xff333333;
    private static final int MATCH = FrameLayout.LayoutParams.MATCH_PARENT;
    private static final int WRAP = FrameLayout.LayoutParams.WRAP_CONTENT;
    private static final Locale PORTUGUESE_BRAZIL = Locale.forLanguageTag("pt-BR");

    private enum Icon { BACK, ARCHIVE, OPTIONS }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private FrameLayout root, home, hero;
    private LinearLayout panel, page;
    private TextView battery, clock, phrase, memorize;
    private EditText editor;
    private Typeface light, regular, medium;
    private MemoryStore store;
    private AtomicFile draft;
    private ValueAnimator bounds;
    private View archiveButton;
    private boolean ime, expanded, collapsedByBack, showingPhrase, reading;
    private boolean saveVisible;
    private int keyboardOverlap;
    private int targetTop = -1, targetHeight = -1;
    private String savedDraft = "";
    private int savedStart, savedEnd;

    private final Runnable updateTime = new Runnable() {
        @Override public void run() {
            clock.setText(DateFormat.getTimeFormat(MainActivity.this).format(new Date()));
            handler.postDelayed(this, 60_000 - System.currentTimeMillis() % 60_000);
        }
    };
    private final Runnable showPhrase = () -> setPhrase(true);
    private final Runnable hidePhrase = () -> setPhrase(false);
    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            int level = intent.getIntExtra("level", -1);
            int scale = intent.getIntExtra("scale", 0);
            if (level >= 0 && scale > 0) {
                battery.setText(getString(R.string.battery_percentage, Math.round(100f * level / scale)));
            }
        }
    };

    @Override protected void attachBaseContext(Context base) {
        // The activity configuration includes the Android per-app language preference.
        Locale preferred = base.getResources().getConfiguration().getLocales().get(0);
        Locale supported = "pt".equals(preferred.getLanguage()) && "BR".equals(preferred.getCountry())
                ? PORTUGUESE_BRAZIL : Locale.US;
        // Restrict resource matching to the supported locale, including for pt-PT.
        Configuration localized = new Configuration();
        localized.setLocale(supported);
        super.attachBaseContext(base.createConfigurationContext(localized));
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        store = new MemoryStore(getFilesDir());
        draft = new AtomicFile(new File(getFilesDir(), "rascunho"));

        Window window = getWindow();
        window.setDecorFitsSystemWindows(false);
        window.setNavigationBarContrastEnforced(false);
        window.setNavigationBarColor(Color.BLACK);
        window.setBackgroundDrawableResource(android.R.color.black);

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        light = typeface(330);
        regular = typeface(400);
        medium = typeface(550);
        buildHome();
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets safe = insets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.navigationBars() | WindowInsets.Type.displayCutout());
            Insets keyboard = insets.getInsets(WindowInsets.Type.ime());
            ime = insets.isVisible(WindowInsets.Type.ime());
            keyboardOverlap = Math.max(0, keyboard.bottom - safe.bottom);
            root.setPadding(safe.left, safe.top, safe.right, safe.bottom + keyboardOverlap);
            return WindowInsets.CONSUMED;
        });
        setContentView(root);
        window.getInsetsController().setSystemBarsAppearance(0,
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS);
        hideStatus();
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::goBack);
        }
        restoreDraft();
    }

    private void hideStatus() {
        getWindow().getInsetsController().hide(WindowInsets.Type.statusBars());
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) {
            hideStatus();
            handler.removeCallbacks(updateTime);
            updateTime.run();
        }
    }

    @Override protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(batteryReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(batteryReceiver, filter);
        }
        handler.removeCallbacks(updateTime);
        updateTime.run();
        handler.postDelayed(showPhrase, 30_000);
    }

    @Override protected void onPause() {
        persistDraft();
        super.onPause();
    }

    @Override protected void onStop() {
        unregisterReceiver(batteryReceiver);
        handler.removeCallbacks(updateTime);
        handler.removeCallbacks(showPhrase);
        handler.removeCallbacks(hidePhrase);
        showingPhrase = false;
        clock.animate().cancel();
        phrase.animate().cancel();
        clock.setAlpha(1f);
        phrase.setAlpha(0f);
        super.onStop();
    }

    private void setPhrase(boolean show) {
        showingPhrase = show && page == null && !editor.hasFocus() && !expanded;
        clock.animate().alpha(showingPhrase ? 0f : 1f).setDuration(PHRASE_FADE_MS).start();
        phrase.animate().alpha(showingPhrase ? 1f : 0f).setDuration(PHRASE_FADE_MS).start();
        handler.removeCallbacks(hidePhrase);
        handler.removeCallbacks(showPhrase);
        handler.postDelayed(showingPhrase ? hidePhrase : showPhrase,
                showingPhrase ? PHRASE_HOLD_MS + PHRASE_FADE_MS : 30_000);
    }

    private void buildHome() {
        home = new FrameLayout(this);
        home.setFocusableInTouchMode(true);
        root.addView(home, frame(MATCH, MATCH, Gravity.TOP));

        hero = new FrameLayout(this);
        home.addView(hero, frame(MATCH, dp(108), Gravity.TOP));
        battery = label("", 13, MUTED, medium);
        battery.setGravity(Gravity.CENTER);
        battery.setLetterSpacing(.075f);
        hero.addView(battery, frame(MATCH, dp(20), Gravity.TOP));

        clock = label("", 68, WHITE, light);
        clock.setGravity(Gravity.CENTER);
        clock.setMaxLines(1);
        clock.setAutoSizeTextTypeUniformWithConfiguration(24, 68, 1, TypedValue.COMPLEX_UNIT_SP);
        clock.setLetterSpacing(-.035f);
        clock.setFontFeatureSettings("'tnum'");
        FrameLayout.LayoutParams timePosition = frame(MATCH, dp(83), Gravity.TOP);
        timePosition.topMargin = dp(24);
        hero.addView(clock, timePosition);

        phrase = label(getString(R.string.contemplative_message), 24, WHITE, light);
        phrase.setGravity(Gravity.CENTER);
        phrase.setLineSpacing(dp(3), 1f);
        phrase.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        phrase.setAlpha(0f);
        FrameLayout.LayoutParams phrasePosition = frame(MATCH, dp(83), Gravity.TOP);
        phrasePosition.topMargin = dp(24);
        hero.addView(phrase, phrasePosition);

        archiveButton = icon(Icon.ARCHIVE, getString(R.string.open_memories));
        FrameLayout.LayoutParams archivePosition = frame(dp(48), dp(48), Gravity.TOP | Gravity.LEFT);
        archivePosition.topMargin = dp(11);
        archivePosition.leftMargin = dp(15);
        home.addView(archiveButton, archivePosition);
        archiveButton.setOnClickListener(view -> showArchive());

        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(shape(Color.BLACK, RULE, 24));
        panel.setPadding(dp(1), dp(1), dp(1), dp(1));
        FrameLayout.LayoutParams panelPosition = frame(MATCH, dp(62), Gravity.TOP);
        panelPosition.leftMargin = panelPosition.rightMargin = dp(20);
        home.addView(panel, panelPosition);

        editor = new EditText(this);
        editor.setBackgroundColor(Color.TRANSPARENT);
        editor.setTextColor(WHITE);
        editor.setHintTextColor(HINT);
        editor.setTextSize(18);
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setPadding(dp(19), dp(17), dp(19), dp(15));
        editor.setIncludeFontPadding(false);
        editor.setLineSpacing(dp(5), 1f);
        editor.setHorizontallyScrolling(false);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        editor.setHint(R.string.writing_hint);
        editor.setTypeface(regular);
        GradientDrawable cursor = shape(WHITE, Color.TRANSPARENT, 1);
        cursor.setSize(dp(2), dp(22));
        editor.setTextCursorDrawable(cursor);
        editor.setCursorVisible(true);
        editor.setHighlightColor(0xff555555);
        panel.addView(editor, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        memorize = label(getString(R.string.memorize), 14, WHITE, medium);
        memorize.setGravity(Gravity.CENTER);
        memorize.setPadding(dp(16), 0, dp(16), 0);
        memorize.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),
                shape(0xff161616, RULE, 18), null));
        LinearLayout.LayoutParams savePosition = new LinearLayout.LayoutParams(WRAP, dp(48));
        savePosition.gravity = Gravity.RIGHT;
        savePosition.setMargins(0, 0, dp(8), dp(8));
        panel.addView(memorize, savePosition);
        memorize.setVisibility(View.GONE);
        memorize.setOnClickListener(view -> saveMemory());
        editor.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                collapsedByBack = false;
                placeEditor(true);
            }
            @Override public void afterTextChanged(Editable text) {}
        });
        editor.setOnFocusChangeListener((view, focused) -> {
            if (focused) {
                collapsedByBack = false;
                if (showingPhrase) setPhrase(false);
            }
            placeEditor(true);
        });
        home.addOnLayoutChangeListener((view, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (r - l != oldR - oldL || b - t != oldB - oldT) placeEditor(false);
        });
        home.requestFocus();
    }

    private void placeEditor(boolean animate) {
        int height = home.getHeight();
        int width = home.getWidth() - dp(80);
        if (height <= 0 || width <= 0) return;

        Editable text = editor.getText();
        boolean valid = hasContent(text);
        if (valid != saveVisible) {
            saveVisible = valid;
            memorize.setVisibility(valid ? View.VISIBLE : View.GONE);
        }

        int measureLength = Math.min(text.length(), 2048);
        Layout textLayout = StaticLayout.Builder.obtain(text, 0, measureLength, editor.getPaint(), width)
                .setIncludePad(false).setLineSpacing(dp(5), 1f).build();
        int desired = Math.max(dp(62), textLayout.getHeight() + dp(37)) + (valid ? dp(56) : 0);
        int fullHeight = height + keyboardOverlap;
        boolean docked = keyboardOverlap > 0;
        int panelBottom = height - dp(docked ? 8 : 12);
        int restingTop = Math.round(fullHeight * .59f - dp(31));
        int lastTop = panelBottom - desired;
        int compactTop = Math.max(dp(12), docked ? lastTop : Math.min(restingTop, lastTop));
        int threshold = Math.min(dp(220), Math.max(dp(120), Math.round(fullHeight * .46f)));
        expanded = (!collapsedByBack && (desired > threshold || measureLength < text.length()))
                || (docked && lastTop < dp(54));
        int top = expanded ? dp(12) : compactTop;
        int available = panelBottom - top;
        int fittedHeight = Math.max(1, expanded ? available : Math.min(desired, available));

        int heroTop = Math.max(dp(39), Math.round(fullHeight * .408f - dp(61)));
        int heroLimit = top - dp(116);
        if (docked) heroTop = Math.max(dp(39), Math.min(heroTop, heroLimit));
        hero.setTranslationY(heroTop);
        boolean showHero = !expanded && heroTop <= heroLimit;
        float heroAlpha = showHero ? 1f : 0f;
        float archiveAlpha = expanded ? 0f : 1f;
        if (animate) {
            hero.animate().alpha(heroAlpha).setDuration(170).start();
            archiveButton.animate().alpha(archiveAlpha).setDuration(170).start();
        } else {
            hero.animate().cancel();
            archiveButton.animate().cancel();
            hero.setAlpha(heroAlpha);
            archiveButton.setAlpha(archiveAlpha);
        }
        hero.setImportantForAccessibility(showHero ? View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                : View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        archiveButton.setEnabled(!expanded);
        archiveButton.setImportantForAccessibility(expanded ? View.IMPORTANT_FOR_ACCESSIBILITY_NO
                : View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);

        if (top == targetTop && fittedHeight == targetHeight && animate) return;
        targetTop = top;
        targetHeight = fittedHeight;
        if (bounds != null) bounds.cancel();
        FrameLayout.LayoutParams position = (FrameLayout.LayoutParams) panel.getLayoutParams();
        if (!animate || !panel.isLaidOut()) {
            setPanelBounds(position, top, fittedHeight);
            return;
        }
        int startTop = position.topMargin;
        int startHeight = position.height;
        final int endHeight = fittedHeight;
        bounds = ValueAnimator.ofFloat(0f, 1f);
        bounds.setDuration(210);
        bounds.setInterpolator(new DecelerateInterpolator());
        bounds.addUpdateListener(animation -> {
            float progress = (float) animation.getAnimatedValue();
            setPanelBounds(position, startTop + Math.round((top - startTop) * progress),
                    startHeight + Math.round((endHeight - startHeight) * progress));
        });
        bounds.start();
    }

    private void setPanelBounds(FrameLayout.LayoutParams position, int top, int height) {
        if (position.topMargin == top && position.height == height) return;
        position.topMargin = top;
        position.height = height;
        panel.setLayoutParams(position);
    }

    private static boolean hasContent(CharSequence text) {
        for (int index = 0; index < text.length(); index++) {
            char character = text.charAt(index);
            if (!Character.isWhitespace(character) && !Character.isSpaceChar(character)) return true;
        }
        return false;
    }

    private void saveMemory() {
        String text = editor.getText().toString();
        if (!hasContent(text)) return;
        try {
            store.save(text, getString(R.string.untitled_memory), getString(R.string.memory_created));
        } catch (IOException error) {
            toast(R.string.error_save_memory);
            return;
        }
        draft.delete();
        savedDraft = "";
        savedStart = savedEnd = 0;
        editor.getText().clear();
        closeKeyboard();
        home.requestFocus();
        placeEditor(true);
    }

    private void restoreDraft() {
        if (!draft.getBaseFile().exists()) return;
        try {
            ByteBuffer data = ByteBuffer.wrap(draft.readFully());
            savedStart = data.getInt();
            savedEnd = data.getInt();
            savedDraft = StandardCharsets.UTF_8.decode(data).toString();
            editor.setText(savedDraft);
            editor.setSelection(Math.max(0, Math.min(savedStart, editor.length())),
                    Math.max(0, Math.min(savedEnd, editor.length())));
        } catch (IOException | java.nio.BufferUnderflowException error) {
            toast(R.string.error_open_draft);
        }
    }

    private void persistDraft() {
        String text = editor.getText().toString();
        int start = editor.getSelectionStart();
        int end = editor.getSelectionEnd();
        if (text.equals(savedDraft) && start == savedStart && end == savedEnd) return;
        if (text.isEmpty()) {
            draft.delete();
        } else {
            FileOutputStream output = null;
            try {
                byte[] utf8 = text.getBytes(StandardCharsets.UTF_8);
                byte[] header = ByteBuffer.allocate(8).putInt(start).putInt(end).array();
                output = draft.startWrite();
                output.write(header);
                output.write(utf8);
                draft.finishWrite(output);
            } catch (IOException error) {
                draft.failWrite(output);
                toast(R.string.error_save_draft);
                return;
            }
        }
        savedDraft = text;
        savedStart = start;
        savedEnd = end;
    }

    private void closeKeyboard() {
        getWindow().getInsetsController().hide(WindowInsets.Type.ime());
    }

    @Override public void onBackPressed() {
        goBack();
    }

    private void goBack() {
        if (reading) {
            showArchive();
        } else if (page != null) {
            root.removeView(page);
            page = null;
            home.setVisibility(View.VISIBLE);
            home.requestFocus();
            home.setAlpha(0f);
            home.animate().alpha(1f).setDuration(180).start();
        } else if (ime) {
            closeKeyboard();
        } else if (expanded || editor.hasFocus()) {
            collapsedByBack = true;
            home.requestFocus();
            placeEditor(true);
        } else {
            finish();
        }
    }

    private LinearLayout showPage(String heading, MemoryStore.Entry entry) {
        closeKeyboard();
        home.requestFocus();
        home.setVisibility(View.INVISIBLE);
        if (page != null) root.removeView(page);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Color.BLACK);
        page.setPadding(dp(24), dp(10), dp(24), 0);
        root.addView(page, frame(MATCH, MATCH, Gravity.TOP));

        FrameLayout actions = new FrameLayout(this);
        page.addView(actions, new LinearLayout.LayoutParams(MATCH, dp(48)));
        View back = icon(Icon.BACK, getString(R.string.back));
        actions.addView(back, frame(dp(48), MATCH, Gravity.LEFT));
        back.setOnClickListener(view -> goBack());
        if (entry != null) {
            View options = icon(Icon.OPTIONS, getString(R.string.memory_options));
            actions.addView(options, frame(dp(48), MATCH, Gravity.RIGHT));
            options.setOnClickListener(view -> showMemoryOptions(view, entry));
        }

        if (heading != null) {
            TextView title = label(heading, 40, WHITE, light);
            title.setAccessibilityHeading(true);
            title.setPadding(0, dp(17), 0, dp(21));
            page.addView(title);
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        page.addView(scroll, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        LinearLayout contents = new LinearLayout(this);
        contents.setOrientation(LinearLayout.VERTICAL);
        contents.setPadding(0, 0, 0, dp(24));
        scroll.addView(contents);
        page.setAlpha(0f);
        page.animate().alpha(1f).setDuration(180).start();
        return contents;
    }

    private void showArchive() {
        reading = false;
        LinearLayout contents = showPage(getString(R.string.memories), null);
        List<MemoryStore.Entry> entries = store.list();
        if (entries.isEmpty()) {
            TextView empty = label(getString(R.string.empty_memories), 17, MUTED, regular);
            empty.setPadding(0, dp(12), 0, 0);
            contents.addView(empty);
        }
        for (MemoryStore.Entry entry : entries) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(16), 0, dp(16));
            row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22ffffff), null,
                    shape(WHITE, Color.TRANSPARENT, 0)));
            TextView title = label(entry.title, 20, WHITE, regular);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(title);
            TextView date = label(memoryDate(entry.created), 13, MUTED, regular);
            date.setPadding(0, dp(6), 0, 0);
            row.addView(date);
            contents.addView(row, new LinearLayout.LayoutParams(MATCH, WRAP));
            View line = new View(this);
            line.setBackgroundColor(RULE);
            contents.addView(line, new LinearLayout.LayoutParams(MATCH, dp(1)));
            row.setOnClickListener(view -> openMemory(entry));
        }
    }

    private void openMemory(MemoryStore.Entry entry) {
        String body;
        try {
            body = entry.body();
        } catch (IOException error) {
            toast(R.string.error_open_memory);
            return;
        }
        reading = true;
        LinearLayout contents = showPage(null, entry);
        TextView title = label(entry.title, 34, WHITE, light);
        title.setAccessibilityHeading(true);
        title.setPadding(0, dp(17), 0, dp(10));
        contents.addView(title);
        TextView date = label(memoryDate(entry.created), 13, MUTED, regular);
        contents.addView(date);
        TextView text = label(body, 18, WHITE, regular);
        text.setPadding(0, dp(28), 0, 0);
        text.setLineSpacing(dp(6), 1f);
        text.setTextIsSelectable(true);
        text.setHighlightColor(0xff555555);
        contents.addView(text, new LinearLayout.LayoutParams(MATCH, WRAP));
    }

    private String memoryDate(OffsetDateTime created) {
        Locale locale = getResources().getConfiguration().getLocales().get(0);
        String datePattern = DateFormat.getBestDateTimePattern(locale, "yMMdd");
        String timePattern = DateFormat.getBestDateTimePattern(locale,
                DateFormat.is24HourFormat(this) ? "Hm" : "hm");
        return getString(R.string.memory_date_time,
                created.format(DateTimeFormatter.ofPattern(datePattern, locale)),
                created.format(DateTimeFormatter.ofPattern(timePattern, locale)));
    }

    private void showMemoryOptions(View anchor, MemoryStore.Entry entry) {
        LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding(dp(5), dp(5), dp(5), dp(5));
        PopupWindow popup = new PopupWindow(menu, dp(168), WRAP, true);
        popup.setBackgroundDrawable(shape(Color.BLACK, RULE, 15));
        popup.setOutsideTouchable(true);
        popup.setAnimationStyle(R.style.MemoryMenuAnimation);
        addMemoryAction(menu, getString(R.string.export), () -> {
            popup.dismiss();
            exportMemory(entry);
        });
        addMemoryAction(menu, getString(R.string.delete), () -> {
            popup.dismiss();
            confirmDeletion(entry);
        });
        popup.showAsDropDown(anchor, 0, dp(3), Gravity.RIGHT);
    }

    private void addMemoryAction(LinearLayout menu, String caption, Runnable action) {
        TextView item = label(caption, 16, WHITE, regular);
        item.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        item.setPadding(dp(13), dp(9), dp(13), dp(9));
        item.setMinHeight(dp(46));
        item.setFocusable(true);
        item.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22ffffff), null,
                shape(WHITE, Color.TRANSPARENT, 10)));
        menu.addView(item, new LinearLayout.LayoutParams(MATCH, WRAP));
        item.setOnClickListener(view -> action.run());
    }

    private void exportMemory(MemoryStore.Entry entry) {
        if (!entry.file.isFile()) {
            toast(R.string.error_export_memory);
            return;
        }
        Uri uri = MemoryShareProvider.uriFor(entry.file);
        Intent send = new Intent(Intent.ACTION_SEND).setType(MemoryShareProvider.MIME_TYPE)
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newRawUri(entry.title, uri));
        try {
            startActivity(Intent.createChooser(send, null));
        } catch (ActivityNotFoundException error) {
            toast(R.string.error_open_share);
        }
    }

    private void confirmDeletion(MemoryStore.Entry entry) {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(24), dp(24), dp(10));
        TextView title = label(getString(R.string.delete_memory_title), 21, WHITE, medium);
        title.setAccessibilityHeading(true);
        content.addView(title);
        TextView warning = label(getString(R.string.delete_memory_warning), 16, MUTED, regular);
        warning.setPadding(0, dp(10), 0, 0);
        content.addView(warning);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(content)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (window, choice) -> {
                    try {
                        Files.delete(entry.file.toPath());
                        showArchive();
                    } catch (IOException error) {
                        toast(R.string.error_delete_memory);
                    }
                })
                .create();
        dialog.getWindow().setBackgroundDrawable(shape(Color.BLACK, RULE, 18));
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTypeface(regular);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTypeface(medium);
    }

    private View icon(Icon icon, String description) {
        View view = new View(this) {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Path path = new Path();

            @Override protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                canvas.save();
                canvas.translate(getWidth() / 2f, getHeight() / 2f);
                float density = getResources().getDisplayMetrics().density;
                canvas.scale(density, density);
                paint.setColor(0xffdedede);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setStrokeWidth(1.5f);
                if (icon == Icon.BACK) {
                    path.reset();
                    path.moveTo(0, -6);
                    path.lineTo(-6, 0);
                    path.lineTo(0, 6);
                    canvas.drawPath(path, paint);
                    canvas.drawLine(-6, 0, 7, 0, paint);
                } else if (icon == Icon.OPTIONS) {
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(0, -5, 1.25f, paint);
                    canvas.drawCircle(0, 0, 1.25f, paint);
                    canvas.drawCircle(0, 5, 1.25f, paint);
                } else {
                    canvas.drawRoundRect(-8, -8, 8, 8, 3, 3, paint);
                    canvas.drawLine(-4, -2, 4, -2, paint);
                    canvas.drawLine(-4, 2, 2, 2, paint);
                }
                canvas.restore();
            }
        };
        view.setContentDescription(description);
        view.setFocusable(true);
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22ffffff), null,
                shape(WHITE, Color.TRANSPARENT, 24)));
        return view;
    }

    private Typeface typeface(int weight) {
        Typeface font = new Typeface.Builder(getAssets(), "Cantarell-VF.otf")
                .setFontVariationSettings("'wght' " + weight)
                .setFallback("sans-serif")
                .build();
        return font != null ? font : Typeface.create(Typeface.DEFAULT, weight, false);
    }

    private TextView label(String text, float size, int color, Typeface font) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(font);
        view.setIncludeFontPadding(false);
        return view;
    }

    private GradientDrawable shape(int fill, int border, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(radius));
        if (border != Color.TRANSPARENT) drawable.setStroke(dp(1), border);
        return drawable;
    }

    private FrameLayout.LayoutParams frame(int width, int height, int gravity) {
        return new FrameLayout.LayoutParams(width, height, gravity);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void toast(int message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }
}
