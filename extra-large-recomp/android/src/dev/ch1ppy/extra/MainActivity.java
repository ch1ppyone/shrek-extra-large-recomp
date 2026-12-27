package dev.ch1ppy.extra;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Date;

public class MainActivity extends Activity {
    private static final int PICK_DISC = 1, PLAY = 2, PICK_HD = 3, PICK_RU = 7;
    private static final int IMPORT = 4, EXPORT = 5, RESTORE = 6, SWITCH_DISC = 8;
    private static final int LIME = 0xffc1e783, INK = 0xff101b17;
    private LinearLayout panel;
    private SharedPreferences launcher, prefs;
    private TextView status;
    private ProgressBar progress;
    private Button pick, switchDisc, play, pickHd, cards, pickRu, downloadRu, downloadHd;
    private Switch hd;
    private DiscLibrary library;
    private File home, disc;
    private boolean busy, ready, english, pal;
    private String gameKey;
    private ModRelease translation;
    private String current = "";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        launcher = getPreferences(MODE_PRIVATE);
        english = launcher.getInt("language", 2) == 2;
        try {
            library = new DiscLibrary(getFilesDir(), getApplicationInfo().sourceDir);
        } catch (IOException e) {
            Toast.makeText(this, UiText.message(e.getMessage(), english), Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        selectRegion(library.initialPal(launcher.getBoolean("pal", false)));
        layout();
        if (disc.exists()) prepare(null, PICK_DISC);
        else if (library.supports(!pal)) show("Выберите ISO или CISO версии GS9E6S или GS9P6S.");
        else show(pal ? "Выберите свой образ диска Европы (GS9P6S). Копия займёт до 1,5 ГБ."
                      : "Выберите свой образ диска США (GS9E6S). Копия займёт до 1,5 ГБ.");
    }

    private void selectRegion(boolean europe) {
        pal = europe;
        home = library.home(pal);
        disc = library.disc(pal);
        prefs = pal ? getSharedPreferences("GS9P6S", MODE_PRIVATE) : launcher;
        gameKey = pal ? "palLanguage" : "gameLanguage";
        translation = pal ? ModRelease.RU_PAL : ModRelease.RU;
    }

    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        layout();
        show(current);
    }

    private String tr(String ru, String en) { return english ? en : ru; }

    private void layout() {
        Configuration config = getResources().getConfiguration();
        boolean wide = config.screenWidthDp >= 660 * Math.max(1f, config.fontScale);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(INK);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        int inset = dp(wide ? 16 : 20);
        body.setPadding(inset, dp(8), inset, dp(16));
        scroll.addView(body);
        setContentView(scroll);
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        if (wide) body.addView(panel, new LinearLayout.LayoutParams(0, -2, 1));
        else body.addView(panel);
        text("Shrek Extra Large", wide ? 24 : 28, 0xfff4f6e8).setTypeface(Typeface.DEFAULT_BOLD);
        options(tr("Язык интерфейса", "Interface language"), "language", "Русский", "English");
        boolean installed = RussianPack.installed(new File(home, "ru"), pal);
        String[] languages = UiText.gameLanguages(pal, installed);
        if (languages.length > 1) {
            options(installed ? tr("Язык игры · перевод частичный", "Game language · partial Russian translation")
                              : tr("Язык игры", "Game language"), gameKey, languages);
        } else {
            text(tr("Язык игры · английский (оригинал)", "Game language · English (original)"), 14, 0xffa4b9ae);
        }
        status = text("", 15, 0xffd5dfd3);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        panel.addView(progress);
        pick = button(tr("Выбрать ISO или CISO", "Choose ISO or CISO"), v -> choose(PICK_DISC));
        switchDisc = library.available(!pal)
                ? button(pal ? tr("Переключиться на США", "Switch to USA") : tr("Переключиться на Европу", "Switch to Europe"),
                         v -> prepare(null, SWITCH_DISC)) : null;
        play = button(tr("Играть", "Play") + (pal ? tr(" · Европа", " · Europe") : tr(" · США", " · USA")), v -> {
            boolean textures = !pal && hd.isEnabled() && hd.isChecked();
            int choice = prefs.getInt(gameKey, 1);
            int aspect = prefs.getInt("aspect", 1);
            busy = true;
            show("Запуск игры…");
            startActivityForResult(new Intent(this, pal ? GameActivityPal.class : GameActivity.class)
                    .putExtra("slot", prefs.getInt("slot", 1))
                    .putExtra("hd", textures)
                    .putExtra("ru", installed && choice == languages.length)
                    .putExtra("english", english)
                    .putExtra("palLanguage", pal ? choice : 0)
                    .putExtra("bookPrompts", prefs.getInt("bookPrompts", 1))
                    .putExtra("widescreen", aspect == 2)
                    .putExtra("sideControls", aspect == 3)
                    .putExtra("scale", prefs.getInt("scale", 1)), PLAY);
        });
        play.setBackgroundTintList(ColorStateList.valueOf(LIME));
        play.setTextColor(INK);
        pickRu = button(installed ? tr("Обновить перевод RU из ZIP", "Update Russian translation from ZIP")
                                   : tr("Импортировать перевод RU из ZIP", "Import partial Russian translation from ZIP"),
                v -> choose(PICK_RU));
        downloadRu = downloadButton(PICK_RU, installed, translation);
        text(tr("Касания, геймпад или клавиатура (X, Z, Enter). Нажмите «Назад» для паузы и выхода.",
                "Use touch, a gamepad or a keyboard (X, Z, Enter). Press Back to pause or quit."), 14, 0xffa4b9ae);
        if (wide) {
            panel = new LinearLayout(this);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setPadding(dp(20), 0, 0, 0);
            body.addView(panel, new LinearLayout.LayoutParams(0, -2, 1));
        }
        options(tr("Карта памяти", "Memory card"), "slot", tr("Слот 1","Slot 1"), tr("Слот 2","Slot 2"), tr("Слот 3","Slot 3"));
        cards = button(tr("Перенос карты и резервные копии", "Card transfer and backups"), v -> manageCards());
        options(tr("Масштаб рендера", "Render scale"), "scale", "1×", "2×", "3×");
        options(tr("Формат экрана", "Aspect ratio"), "aspect", "4:3", "16:9",
                tr("4:3 · кнопки по бокам", "4:3 · side controls"));
        options(tr("Подсказки кнопок", "Button prompts"), "bookPrompts",
                tr("Авто", "Auto"), "GameCube", "Xbox", "PlayStation", "Switch", tr("Клавиатура", "Keyboard"));
        if (pal) return;
        hd = new Switch(this);
        hd.setText(tr("Текстуры 4×", "4× textures"));
        hd.setMinHeight(dp(48));
        hd.setChecked(prefs.getBoolean("hd", false));
        hd.setOnCheckedChangeListener((view, enabled) -> prefs.edit().putBoolean("hd", enabled).apply());
        panel.addView(hd);
        pickHd = button(tr("Импортировать текстуры из ZIP", "Import textures from ZIP"), v -> choose(PICK_HD));
        downloadHd = downloadButton(PICK_HD, HdPack.installed(home), ModRelease.HD);
    }

    private Button downloadButton(int request, boolean installed, ModRelease mod) {
        String verb = installed ? tr("Скачать обновление ", "Download update for ") : tr("Скачать ", "Download ");
        String title = verb + (request == PICK_RU ? "RU" : "HD 4×") + " · " +
                Math.round(mod.size / 1000000.0) + tr(" МБ", " MB");
        return button(title, v -> {
            EditText input = new EditText(this);
            input.setHint(tr("Токен GitHub для этой загрузки", "GitHub token for this download"));
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            input.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_ACTION_DONE);
            input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
            input.setSaveEnabled(false);
            AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title)
                    .setMessage(ModRelease.REPO + "\n" + ModRelease.TAG + "\n\n" +
                            tr("Для закрытого релиза введите токен с правом чтения Contents только этого репозитория. Приложение не сохраняет токен.",
                               "For a private release enter a token with read-only Contents access to this repository. The app does not save it."))
                    .setView(input)
                    .setNegativeButton(tr("Отмена", "Cancel"), null)
                    .setPositiveButton(tr("Скачать", "Download"),
                            (d, i) -> prepare(null, request, input.getText().toString().trim())).create();
            dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            dialog.setOnDismissListener(d -> input.getText().clear());
            dialog.show();
        });
    }

    private int dp(int size) { return Math.round(size * getResources().getDisplayMetrics().density); }

    private TextView text(String value, int size, int color) {
        TextView row = new TextView(this);
        row.setText(value);
        row.setTextSize(size);
        row.setTextColor(color);
        row.setPadding(0, dp(10), 0, dp(6));
        panel.addView(row);
        return row;
    }

    private Button button(String caption, View.OnClickListener action) {
        Button b = new Button(this);
        b.setText(caption);
        b.setMinHeight(dp(48));
        b.setAllCaps(false);
        b.setOnClickListener(action);
        panel.addView(b);
        return b;
    }

    private void options(String label, String key, String... values) {
        RadioGroup group = new RadioGroup(this);
        Configuration config = getResources().getConfiguration();
        boolean stacked = values.length > 3 || key.equals("aspect") || config.screenWidthDp < 310 * config.fontScale;
        group.setOrientation(stacked ? RadioGroup.VERTICAL : RadioGroup.HORIZONTAL);
        text(label, 14, LIME);
        SharedPreferences settings = key.equals("language") ? launcher : prefs;
        int selected = settings.getInt(key, key.equals("language") ? 2 : 1);
        if (selected < 1 || selected > values.length) selected = 1;
        for (int i = 0; i < values.length; i++) {
            RadioButton radio = new RadioButton(this);
            radio.setId(View.generateViewId());
            radio.setTag(key + (i + 1));
            radio.setText(values[i]);
            radio.setContentDescription(label + ", " + values[i]);
            radio.setGravity(Gravity.CENTER_VERTICAL);
            radio.setMinHeight(dp(48));
            group.addView(radio, new RadioGroup.LayoutParams(stacked ? -1 : 0, -2, stacked ? 0f : 1f));
            if (selected == i + 1) radio.setChecked(true);
        }
        group.setOnCheckedChangeListener((g, id) -> {
            int choice = 1 + g.indexOfChild(g.findViewById(id));
            settings.edit().putInt(key, choice).apply();
            if (key.equals("language")) {
                boolean keyboard = !g.isInTouchMode();
                english = choice == 2;
                layout();
                show(current);
                if (keyboard) getWindow().getDecorView().findViewWithTag(key + choice).requestFocus();
            }
        });
        panel.addView(group);
    }

    private void choose(int request) {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), request);
    }

    private void manageCards() {
        int slot = prefs.getInt("slot", 1);
        String caption = tr("Карта памяти · слот ", "Memory card · slot ") + slot;
        String preview = SaveCard.preview(new File(home, "saves/slot" + slot + "/memcard_a.raw"));
        new AlertDialog.Builder(this).setTitle(preview.isEmpty() ? caption : caption + "\n" + preview)
                .setItems(new String[]{tr("Импортировать .raw", "Import .raw"), tr("Экспортировать .raw", "Export .raw"),
                        tr("Восстановить копию", "Restore backup")},
                        (dialog, item) -> {
            if (item == 0) choose(IMPORT);
            else if (item == 1) {
                if (!new File(home, "saves/slot" + slot + "/memcard_a.raw").isFile()) {
                    show("В этом слоте ещё нет карты.");
                    return;
                }
                startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream")
                        .putExtra(Intent.EXTRA_TITLE, (pal ? "GS9P6S-slot" : "GS9E6S-slot") + slot + ".raw"), EXPORT);
            } else {
                File[] copies = SaveCard.history(home, slot)
                        .listFiles((dir, name) -> name.matches("[a-f0-9]{64}\\.raw"));
                if (copies == null || copies.length == 0) {
                    show("В этом слоте ещё нет резервных копий.");
                    return;
                }
                Arrays.sort(copies, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
                String[] labels = new String[copies.length];
                for (int i = 0; i < copies.length; i++) labels[i] = android.text.format.DateFormat
                        .format("dd.MM.yyyy HH:mm:ss", new Date(copies[i].lastModified()))
                        + " · " + copies[i].getName().substring(0, 8);
                new AlertDialog.Builder(this).setTitle(tr("Копии · слот ", "Backups · slot ") + slot)
                        .setItems(labels, (d, i) -> confirmCard(RESTORE, null, copies[i])).show();
            }
        }).show();
    }

    private void confirmCard(int request, Uri uri, File backup) {
        int slot = prefs.getInt("slot", 1);
        new AlertDialog.Builder(this).setTitle(tr("Заменить карту в слоте ", "Replace the card in slot ") + slot + "?")
                .setMessage(tr("Если в слоте уже есть карта, сначала будет создана резервная копия.",
                        "The existing card will be backed up first."))
                .setNegativeButton(tr("Отмена", "Cancel"), null)
                .setPositiveButton(tr("Заменить", "Replace"), (d, i) -> transferCard(slot, request, uri, backup)).show();
    }

    private void transferCard(int slot, int request, Uri uri, File backup) {
        busy = true;
        show("Проверка карты…");
        new Thread(() -> {
            String message;
            try (SaveCard save = new SaveCard(getFilesDir(), home, slot)) {
                if (request == EXPORT) {
                    byte[] bytes = SaveCard.read(save.card);
                    try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                        if (out == null) throw new IOException("Не удалось открыть файл для записи.");
                        out.write(bytes);
                    }
                    message = "Карта экспортирована · слот " + slot;
                } else {
                    if (request == RESTORE) save.restore(backup);
                    else {
                        byte[] bytes;
                        try (InputStream in = getContentResolver().openInputStream(uri)) {
                            bytes = SaveCard.read(in);
                        }
                        save.replace(bytes);
                    }
                    message = "Карта установлена · слот " + slot;
                }
            } catch (IOException | RuntimeException e) {
                message = "Карта памяти. " + e.getMessage();
            }
            final String result = message;
            runOnUiThread(() -> { busy = false; show(result); });
        }, "card-transfer").start();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == PLAY) {
            busy = false;
            String error = data == null ? null : data.getStringExtra("error");
            show(result == RESULT_OK ? "Игра закрыта." :
                    error != null ? error : "Игра завершилась неожиданно. Проверьте карту памяти и поддержку OpenGL ES 3.0.");
            if (result == RESULT_OK && data != null && data.getBooleanExtra("manageCard", false)) manageCards();
        } else if (result == RESULT_OK && data != null && data.getData() != null) {
            if (request == EXPORT) transferCard(prefs.getInt("slot", 1), EXPORT, data.getData(), null);
            else if (request == IMPORT) confirmCard(IMPORT, data.getData(), null);
            else prepare(data.getData(), request);
        }
    }

    private void show(String message) {
        current = message;
        status.setText(UiText.message(message, english));
        status.post(() -> status.requestRectangleOnScreen(new Rect(0, 0, status.getWidth(), status.getHeight())));
        pick.setEnabled(!busy);
        if (switchDisc != null) switchDisc.setEnabled(!busy);
        cards.setEnabled(!busy);
        pickRu.setEnabled(!busy);
        downloadRu.setEnabled(ready && !busy);
        if (!pal) {
            downloadHd.setEnabled(!busy);
            pickHd.setEnabled(!busy);
            hd.setEnabled(!busy && HdPack.installed(home));
        }
        play.setEnabled(ready && !busy);
        play.setAlpha(play.isEnabled() ? 1f : .45f);
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
    }

    private void prepare(Uri source, int request) {
        prepare(source, request, null);
    }

    private void prepare(Uri source, int request, String token) {
        boolean textures = request == PICK_HD, language = request == PICK_RU;
        boolean selecting = request == PICK_DISC || request == SWITCH_DISC;
        boolean update = language && prefs.contains(gameKey);
        busy = true;
        progress.setIndeterminate(true);
        String checking = language ? "Проверка перевода…" : textures ? "Проверка и установка текстур…" :
                source == null ? "Проверка диска…" : "Копирование и проверка диска…";
        show(token != null ? "Загрузка с GitHub…" : checking);
        new Thread(() -> {
            File stage = new File(home, language ? "ru.zip.part" : textures ? "textures.zip.part" : "game.part");
            String message;
            boolean ok = false;
            boolean next = request == SWITCH_DISC ? !pal : pal;
            try {
                if (token != null) {
                    ModRelease mod = language ? translation : ModRelease.HD;
                    mod.download(stage, token, percent -> {
                        if (isFinishing() || isDestroyed()) return false;
                        runOnUiThread(() -> {
                            progress.setIndeterminate(false);
                            progress.setProgress(percent);
                        });
                        return true;
                    });
                    runOnUiThread(() -> {
                        progress.setIndeterminate(true);
                        show(checking);
                    });
                }
                if (language) {
                    if (token == null) copy(source, stage, RussianPack.LIMIT, null);
                    File local = stage;
                    if (RussianPatch.isPatch(stage, pal)) {
                        if (!ready) throw new IOException("Сначала выберите ISO или CISO.");
                        local = RussianPatch.apply(disc, stage, getCacheDir(), pal);
                    }
                    try {
                        RussianPack.install(new File(home, "ru"), local, pal);
                    } finally {
                        if (local != stage) local.delete();
                    }
                    message = update ? "Перевод обновлён. Язык игры не изменён." :
                            "Частичный перевод установлен. Выбран русский язык игры.";
                } else if (textures) {
                    String checksum = ModRelease.HD.sha;
                    if (token == null) {
                        MessageDigest hash = DiscImage.digest("SHA-256");
                        copy(source, stage, HdPack.LIMIT, hash);
                        checksum = DiscImage.hex(hash.digest());
                    }
                    HdPack.install(home, stage);
                    message = "Текстуры установлены. SHA-256 архива\n" + checksum;
                } else {
                    if (source != null) {
                        copy(source, stage, 1500L << 20, null);
                        next = library.install(stage);
                    } else {
                        DiscImage.verify(library.disc(next), next);
                    }
                    message = next ? "GS9P6S  ·  Европа  ·  main.dol проверен" : "GS9E6S  ·  США  ·  main.dol проверен";
                }
                ok = true;
            } catch (IOException | RuntimeException e) {
                message = (language ? "Не удалось установить перевод. " :
                        textures ? "Не удалось установить текстуры. " : "Не удалось открыть диск. ")
                        + e.getMessage() + (selecting && ready ? " Прежний образ сохранён." : "");
            } finally {
                stage.delete();
            }
            final String result = message;
            final boolean valid = ok;
            final boolean region = next;
            runOnUiThread(() -> {
                busy = false;
                if (valid && textures) {
                    hd.setChecked(true);
                    layout();
                }
                if (valid && selecting) {
                    ready = true;
                    launcher.edit().putBoolean("pal", region).apply();
                    if (region != pal) {
                        selectRegion(region);
                        layout();
                    }
                }
                if (valid && language) {
                    if (!update) prefs.edit().putInt(gameKey, UiText.gameLanguages(pal, true).length).apply();
                    layout();
                }
                show(result);
            });
        }, "game-import").start();
    }

    private void copy(Uri source, File target, long limit, MessageDigest hash) throws IOException {
        try (InputStream input = getContentResolver().openInputStream(source);
             FileOutputStream out = new FileOutputStream(target)) {
            if (input == null) throw new IOException("Файл недоступен.");
            byte[] chunk = new byte[256 * 1024];
            long total = 0;
            int n;
            while ((n = input.read(chunk)) != -1) {
                total += n;
                if (total > limit) throw new IOException("Файл слишком большой.");
                if (hash != null) hash.update(chunk, 0, n);
                out.write(chunk, 0, n);
                if (isFinishing()) throw new IOException("Копирование отменено.");
            }
            out.getFD().sync();
        }
    }
}
