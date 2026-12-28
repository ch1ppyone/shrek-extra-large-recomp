package dev.ch1ppy.extra;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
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
    private static final int HOME = 0, GAME = 1, DISPLAY = 2, INPUT = 3, MODS = 4;
    private int page = HOME;
    private LauncherView ui;
    private Bitmap scene, logo;
    private final RadioButton[] slots = new RadioButton[3];

    private LinearLayout panel;
    private SharedPreferences launcher, prefs;
    private TextView status;
    private ProgressBar progress;
    private Button pick, switchDisc, play, pickHd, cards, pickRu, downloadRu, downloadHd;
    private Switch hd;
    private DiscLibrary library;
    private File home, disc;
    private boolean busy, ready, english, pal, hasRu;
    private String gameKey;
    private ModRelease translation;
    private String current = "";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        logo = LauncherView.art(this,"logo");
        scene = LauncherView.art(this,"swamp");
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
        hasRu = RussianPack.installed(new File(home, "ru"), pal);
        english = !hasRu || launcher.getInt("language", 2) != 1;
        translation = pal ? ModRelease.RU_PAL : ModRelease.RU;
    }

    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        layout();
        show(current);
    }

    private String tr(String ru, String en) { return english ? en : ru; }

    @Override public void onBackPressed() {
        if (page == HOME) super.onBackPressed();
        else navigate(HOME);
    }

    private void navigate(int target) {
        if (!busy && ready && page != target) current = "";
        page = target;
        layout();
        show(current);
    }

    private void layout() {
        ui = new LauncherView(this, scene, logo, page == HOME);
        panel = ui.panel;
        if (page == HOME) {
            ui.brand();
            ui.rail.addView(ui.action(tr("Настройки", "Settings"), false, v -> navigate(GAME)));
            homePage();
        } else {
            settings();
        }
        setContentView(ui);
    }

    private void homePage() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(ui.title(tr("Карта памяти", "Memory card")), new LinearLayout.LayoutParams(0,-2,1));
        cards = ui.action(tr("Управление", "Manage"), false, v -> manageCards());
        cards.setPadding(dp(14),0,dp(14),0);
        row.addView(cards);
        panel.addView(row);

        RadioGroup group = new RadioGroup(this);
        group.setOrientation(RadioGroup.HORIZONTAL);
        group.setPadding(0,dp(10),0,dp(6));
        for (int i = 0; i < slots.length; i++) {
            RadioButton slot = slots[i] = new RadioButton(this);
            slot.setId(View.generateViewId());
            slot.setButtonDrawable(null);
            ui.style(slot,false);
            slot.setMinHeight(dp(64));
            slot.setChecked(i + 1 == prefs.getInt("slot", 1));
            ui.cell(group,slot);
        }
        group.setOnCheckedChangeListener((g,id) ->
                prefs.edit().putInt("slot", 1 + g.indexOfChild(g.findViewById(id))).apply());
        panel.addView(group);

        feedback();
        play = button(tr("▶   Играть", "▶   Play"), ready, v -> launch());
        LinearLayout discs = new LinearLayout(this);
        discs.setOrientation(ui.wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        pick = ui.action(tr("Выбрать ISO или CISO", "Choose ISO or CISO"), !ready, v -> choose(PICK_DISC));
        ui.cell(discs,pick);
        switchDisc = null;
        if (library.available(!pal)) {
            switchDisc = ui.action(pal ? tr("Переключиться на США", "Switch to USA")
                                       : tr("Переключиться на Европу", "Switch to Europe"),
                    false, v -> prepare(null, SWITCH_DISC));
            ui.cell(discs,switchDisc);
        }
        ui.cell(panel,discs);
    }

    private void launch() {
        boolean textures = prefs.getBoolean("hd", false) && HdPack.installed(home);
        int choice = UiText.gameChoice(pal, hasRu, prefs.getInt(gameKey, 1));
        int aspect = prefs.getInt("aspect", 1);
        busy = true;
        show("Запуск игры…");
        startActivityForResult(new Intent(this, pal ? GameActivityPal.class : GameActivity.class)
                .putExtra("slot", prefs.getInt("slot", 1))
                .putExtra("hd", textures)
                .putExtra("ru", hasRu && choice == UiText.gameLanguages(pal, true).length)
                .putExtra("english", english)
                .putExtra("palLanguage", pal ? choice : 0)
                .putExtra("bookPrompts", prefs.getInt("bookPrompts", 1))
                .putExtra("widescreen", aspect == 2)
                .putExtra("sideControls", aspect == 3)
                .putExtra("scale", prefs.getInt("scale", 1)), PLAY);
    }

    private void settings() {
        LinearLayout heading = new LinearLayout(this);
        TextView title = ui.title(tr("Настройки", "Settings"));
        title.setMinHeight(dp(32));
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.addView(title, new LinearLayout.LayoutParams(0,-2,1));
        Button done = ui.action(tr("Готово", "Done"), true, v -> navigate(HOME));
        if (!ui.wide) heading.addView(done,-2,-2);
        LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(ui.wide ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        String[] labels = {tr("Игра","Game"), tr("Экран","Display"), tr("Ввод","Input"), tr("Моды","Mods")};
        for (int i = 0; i < labels.length; i++) {
            final int target = i + 1;
            Button tab = ui.action(labels[i],false,v -> {
                boolean keyboard = !v.isInTouchMode();
                navigate(target);
                if (keyboard) ui.findViewWithTag("tab" + target).requestFocus();
            });
            tab.setTag("tab" + target);
            tab.setSelected(page == target);
            ui.cell(menu,tab);
        }
        if (ui.wide) {
            ScrollView scroll = new ScrollView(this);
            if (getResources().getConfiguration().screenHeightDp >= 380) menu.addView(heading,0);
            scroll.addView(menu);
            ui.rail.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
            ui.cell(ui.rail,done);
        } else {
            ui.rail.addView(heading);
            ui.cell(ui.rail,menu);
        }

        if (page == GAME) {
            if (hasRu) options(tr("Язык интерфейса", "Interface language"), "language", "Русский", "English");
            String[] languages = UiText.gameLanguages(pal, hasRu);
            if (languages.length > 1) {
                options(tr("Язык игры", "Game language"), gameKey, languages);
            } else {
                panel.addView(ui.title(tr("Язык игры", "Game language")));
                text(tr("Английский (оригинал)", "English (original)"), 16, LauncherView.TEXT);
            }
        } else if (page == DISPLAY) {
            options(tr("Масштаб рендера", "Render scale"), "scale", "1×", "2×", "3×");
            options(tr("Формат экрана", "Aspect ratio"), "aspect", "4:3", "16:9",
                    tr("4:3 · кнопки по бокам", "4:3 · side controls"));
        } else if (page == INPUT) {
            options(tr("Подсказки кнопок", "Button prompts"), "bookPrompts",
                    tr("Авто", "Auto"), "GameCube", "Xbox", "PlayStation", "Switch", tr("Клавиатура", "Keyboard"));
            text(tr("Касания, геймпад или клавиатура (X, Z, Enter). Нажмите «Назад» для паузы и выхода.",
                    "Use touch, a gamepad or a keyboard (X, Z, Enter). Press Back to pause or quit."), 14, LauncherView.MUTED);
        } else {
            mods();
        }
    }

    private void mods() {
        feedback();
        panel.addView(ui.title(tr("Русский перевод", "Russian translation") +
                (pal ? tr(" · Европа", " · Europe") : tr(" · США", " · USA"))));
        text(hasRu ? tr("Установлен. Язык можно сменить в разделе «Игра».", "Installed. Change languages under Game.")
                   : tr("Оригинальная озвучка сохранена.", "Keeps the original voices."), 14, LauncherView.MUTED);
        modActions(PICK_RU, hasRu, translation);
        hd = new Switch(this);
        hd.setText(tr("Текстуры HD 4×", "HD textures 4×"));
        hd.setTextSize(20);
        hd.setTypeface(Typeface.SERIF, Typeface.BOLD);
        hd.setTextColor(LauncherView.TEXT);
        hd.setMinHeight(dp(54));
        hd.setChecked(prefs.getBoolean("hd", false) && HdPack.installed(home));
        hd.setOnCheckedChangeListener((view, enabled) -> prefs.edit().putBoolean("hd", enabled).apply());
        ui.cell(panel,hd);
        text(pal ? tr("Для установки нужно 1,3 ГБ свободного места.", "Allow 1.3 GB of free space for installation.")
                 : tr("Для установки нужно 1,2 ГБ свободного места.", "Allow 1.2 GB of free space for installation."),
                14, LauncherView.MUTED);
        modActions(PICK_HD, HdPack.installed(home), ModRelease.hd(pal));
    }

    private void feedback() {
        status = text("", 15, LauncherView.MUTED);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(busy);
        progress.setProgressTintList(ColorStateList.valueOf(LauncherView.GOLD));
        panel.addView(progress);
    }

    private void modActions(int request, boolean installed, ModRelease mod) {
        String action = installed ? tr("Обновить с GitHub", "Update from GitHub") : tr("Скачать с GitHub", "Download from GitHub");
        String title = action + " · " + Math.round(mod.size / 1000000.0) + tr(" МБ", " MB");
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(ui.wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        Button get = ui.action(title, true, v -> new AlertDialog.Builder(this).setTitle(title)
                .setMessage(ModRelease.REPO + " · " + ModRelease.TAG + "\n" + (request == PICK_RU ? "RU" : "HD 4×") + (pal ? " · PAL" : " · USA"))
                .setNegativeButton(tr("Отмена", "Cancel"), null)
                .setPositiveButton(tr("Скачать", "Download"), (d, i) -> prepare(null, request))
                .show());
        Button local = ui.action(tr("Из ZIP", "Import ZIP"),false,v -> choose(request));
        if (ui.wide) {
            row.addView(get,new LinearLayout.LayoutParams(0,-2,2));
            local.setMinHeight(dp(52));
        } else ui.cell(row,get);
        ui.cell(row,local);
        ui.cell(panel,row);
        if (request == PICK_RU) { downloadRu = get; pickRu = local; }
        else { downloadHd = get; pickHd = local; }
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

    private Button button(String caption, boolean primary, View.OnClickListener action) {
        Button b = ui.action(caption,primary,action);
        ui.cell(panel,b);
        return b;
    }

    private void options(String label, String key, String... values) {
        RadioGroup group = new RadioGroup(this);
        Configuration config = getResources().getConfiguration();
        boolean stacked = values.length > 3 || key.equals("aspect") || config.screenWidthDp < 310 * config.fontScale;
        group.setOrientation(stacked ? RadioGroup.VERTICAL : RadioGroup.HORIZONTAL);
        panel.addView(ui.title(label));
        SharedPreferences settings = key.equals("language") ? launcher : prefs;
        int selected = settings.getInt(key, key.equals("language") ? 2 : 1);
        if (selected < 1 || selected > values.length) selected = 1;
        for (int i = 0; i < values.length; i++) {
            RadioButton radio = new RadioButton(this);
            radio.setId(View.generateViewId());
            radio.setTag(key + (i + 1));
            radio.setButtonDrawable(null);
            ui.style(radio,false);
            radio.setText(values[i]);
            radio.setContentDescription(label + ", " + values[i]);
            ui.cell(group,radio);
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
            show(result == RESULT_OK ? "" :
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
        if (page != HOME && page != MODS) return;
        String display = UiText.message(message, english);
        if (page == HOME) {
            for (int i = 0; i < slots.length; i++) {
                int slot = i + 1;
                boolean used = new File(home, "saves/slot" + slot + "/memcard_a.raw").isFile();
                slots[i].setText(tr("Слот ", "Slot ") + slot + "\n" +
                        (used ? tr("Карта", "In use") : tr("Новый", "New")));
                slots[i].setEnabled(!busy);
            }
            if (ready && message.isEmpty()) {
                display = (pal ? tr("Европа", "Europe") + "  ·  GS9P6S" : tr("США", "USA") + "  ·  GS9E6S")
                        + tr("  ·  Можно играть", "  ·  Ready to play");
            }
            pick.setEnabled(!busy);
            if (switchDisc != null) switchDisc.setEnabled(!busy);
            cards.setEnabled(!busy);
            play.setEnabled(ready && !busy);
        } else {
            pickRu.setEnabled(!busy);
            downloadRu.setEnabled(ready && !busy);
            downloadHd.setEnabled(ready && !busy);
            pickHd.setEnabled(ready && !busy);
            hd.setEnabled(!busy && HdPack.installed(home));
        }
        status.setText(display);
        status.setVisibility(display.isEmpty() ? View.GONE : View.VISIBLE);
        if (!display.isEmpty()) status.post(() ->
                status.requestRectangleOnScreen(new Rect(0, 0, status.getWidth(), status.getHeight())));
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
    }

    private void prepare(Uri source, int request) {
        boolean textures = request == PICK_HD, language = request == PICK_RU;
        boolean download = source == null && (textures || language);
        boolean selecting = request == PICK_DISC || request == SWITCH_DISC;
        boolean update = language && prefs.contains(gameKey);
        busy = true;
        progress.setIndeterminate(true);
        String checking = language ? "Проверка перевода…" : textures ? "Проверка и установка текстур…" :
                source == null ? "Проверка диска…" : "Копирование и проверка диска…";
        show(download ? "Загрузка с GitHub…" : checking);
        new Thread(() -> {
            File stage = new File(home, language ? "ru.zip.part" : textures ? "textures.zip.part" : "game.part");
            String message;
            boolean ok = false;
            boolean next = request == SWITCH_DISC ? !pal : pal;
            try {
                if (download) {
                    ModRelease mod = language ? translation : ModRelease.hd(pal);
                    mod.download(stage, percent -> {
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
                    if (!download) copy(source, stage, RussianPack.LIMIT, null);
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
                            "Перевод установлен. Выбран русский язык игры.";
                } else if (textures) {
                    String checksum = ModRelease.hd(pal).sha;
                    if (!download) {
                        MessageDigest hash = DiscImage.digest("SHA-256");
                        copy(source, stage, HdPack.LIMIT, hash);
                        checksum = DiscImage.hex(hash.digest());
                        if (checksum.equals(ModRelease.hd(!pal).sha))
                            throw new IOException("Выберите HD-пакет для региона этого диска.");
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
                    message = "";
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
                if (valid && textures) prefs.edit().putBoolean("hd",true).apply();
                if (valid && selecting) {
                    ready = true;
                    launcher.edit().putBoolean("pal", region).apply();
                    if (region != pal) selectRegion(region);
                }
                if (valid && language) {
                    hasRu = true;
                    if (!update) prefs.edit().putInt(gameKey, UiText.gameLanguages(pal, true).length).apply();
                }
                if (valid) layout();
                show(valid && page != MODS && ready ? "" : result);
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
