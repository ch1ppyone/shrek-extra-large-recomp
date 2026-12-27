package dev.ch1ppy.extra;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.system.ErrnoException;
import android.system.Os;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;
import java.io.File;
import java.io.IOException;

public class GameActivity extends Activity implements SurfaceHolder.Callback {
    private native String nativeRun(String iso, String saveDir, int scale, String hdDir, boolean widescreen);
    private static native void nativeSurface(Surface surface);
    private static native void nativePause(boolean paused);
    private static native void nativeStop();
    static native void nativePad(int buttons, int x, int y, int cx, int cy, int l, int r, int prompts);

    private GamePad pad;
    // Both the native state and the card lock live until this process exits.
    private static boolean claimed;
    private boolean owner;
    private final boolean pal = this instanceof GameActivityPal;
    private SaveCard save;
    private boolean started, running, resumed, stopping, english;
    private AlertDialog menu;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        english = getIntent().getBooleanExtra("english", true);
        if (claimed) {
            setResult(RESULT_CANCELED, new Intent().putExtra("error", "Дождитесь завершения предыдущей игры."));
            finish();
            return;
        }
        claimed = owner = true;
        String library = pal ? "shrek_pal" : "shrek";
        try {
            System.loadLibrary(library);
        } catch (UnsatisfiedLinkError e) {
            done("Не удалось загрузить lib" + library + ".so. " + e.getMessage());
            return;
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        boolean sideControls = getIntent().getBooleanExtra("sideControls", false);
        SurfaceView output = new SurfaceView(this);
        output.getHolder().addCallback(this);
        FrameLayout root = new FrameLayout(this) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                if (sideControls) {
                    int w = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
                    int h = MeasureSpec.getSize(heightSpec) - getPaddingTop() - getPaddingBottom();
                    int k = PadLayout.gameScale(w, h);
                    LayoutParams size = (LayoutParams) output.getLayoutParams();
                    size.width = 4 * k;
                    size.height = 3 * k;
                }
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        if (sideControls) root.setOnApplyWindowInsetsListener((v, insets) -> {
            // Mirror each safe inset so an off-centre cutout never shifts the game.
            int x, y;
            if (Build.VERSION.SDK_INT >= 30) {
                Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                x = Math.max(safe.left, safe.right);
                y = Math.max(safe.top, safe.bottom);
            } else {
                x = Math.max(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetRight());
                y = Math.max(insets.getSystemWindowInsetTop(), insets.getSystemWindowInsetBottom());
                DisplayCutout cutout = insets.getDisplayCutout();
                if (cutout != null) {
                    x = Math.max(x, Math.max(cutout.getSafeInsetLeft(), cutout.getSafeInsetRight()));
                    y = Math.max(y, Math.max(cutout.getSafeInsetTop(), cutout.getSafeInsetBottom()));
                }
            }
            v.setPadding(x, y, x, y);
            return insets;
        });
        root.setBackgroundColor(0xff000000);
        root.addView(output, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        pad = new GamePad(this, getIntent().getBooleanExtra("ru", false),
                getIntent().getIntExtra("bookPrompts", 1), sideControls);
        pad.setContentDescription(english ? "GameCube controller" : "Геймпад GameCube");
        root.addView(pad);
        setContentView(root);
    }

    @Override public void surfaceCreated(SurfaceHolder holder) {
        nativeSurface(holder.getSurface());
        if (started || stopping) return;
        started = running = true;
        updatePause();
        int slot = getIntent().getIntExtra("slot", 1);
        int scale = getIntent().getIntExtra("scale", 1);
        boolean widescreen = getIntent().getBooleanExtra("widescreen", false);
        File home = DiscLibrary.home(getFilesDir(), pal);
        File disc = new File(home, "game.iso");
        String textures = !pal && getIntent().getBooleanExtra("hd", false) ? new File(home, "hd").getPath() : "";
        boolean russian = getIntent().getBooleanExtra("ru", false);
        new Thread(() -> {
            try {
                DiscImage.verify(disc, pal);
            } catch (IOException e) {
                runOnUiThread(() -> done("Не удалось открыть диск. " + e.getMessage()));
                return;
            }
            if (russian) {
                File dir = new File(home, "ru");
                try {
                    RussianPack.verify(dir, pal);
                    Os.setenv("GCN_MOD", dir.getAbsolutePath(), true);
                } catch (IOException | ErrnoException e) {
                    runOnUiThread(() -> done("Не удалось включить перевод. " + e.getMessage()));
                    return;
                }
            }
            try {
                if (!russian) Os.unsetenv("GCN_MOD");
                if (pal) Os.setenv("GCN_LANGUAGE", UiText.palLanguage(getIntent().getIntExtra("palLanguage", 1)), true);
                save = new SaveCard(getFilesDir(), home, slot);
                save.backup();
                String error = nativeRun(disc.getPath(), save.card.getParent(), scale, textures, widescreen);
                runOnUiThread(() -> done(error));
            } catch (ErrnoException e) {
                runOnUiThread(() -> done(e.getMessage()));
            } catch (IOException e) {
                runOnUiThread(() -> done("Карта памяти. " + e.getMessage()));
            }
        }, "game-runtime").start();
    }

    @Override public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) {
        nativeSurface(holder.getSurface());
    }

    @Override public void surfaceDestroyed(SurfaceHolder holder) { nativeSurface(null); }

    // Called by nativeRun on the game thread.
    final void bookChanged(boolean active) {
        runOnUiThread(() -> {
            if (running && !stopping) pad.setBookActive(active);
        });
    }

    private void updatePause() {
        if (!running || stopping) return;
        boolean pause = !resumed || menu != null;
        if (pause) pad.reset();
        nativePause(pause);
    }

    @Override protected void onPause() {
        resumed = false;
        updatePause();
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        updatePause();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (running && menu == null && !stopping && pad.key(event)) return true;
        return super.dispatchKeyEvent(event);
    }

    @Override public boolean onGenericMotionEvent(MotionEvent event) {
        if (running && menu == null && !stopping && pad.stick(event)) return true;
        return super.onGenericMotionEvent(event);
    }

    @Override public void onBackPressed() {
        if (!started) { stopping = true; done(null); return; }
        if (!running || stopping || menu != null) return;
        menu = new AlertDialog.Builder(this).setTitle(english ? "Paused" : "Пауза")
                .setMessage(english ? "Quitting will discard unsaved progress." : "При выходе несохранённый прогресс будет потерян.")
                .setPositiveButton(english ? "Resume" : "Продолжить", null)
                .setNegativeButton(english ? "Quit" : "Выйти", (dialog, which) -> stopGame())
                .setOnDismissListener(dialog -> { menu = null; updatePause(); })
                .show();
        updatePause();
    }

    private void stopGame() {
        if (!running || stopping) return;
        stopping = true;
        nativeStop();
    }

    private void done(String error) {
        running = false;
        if (isDestroyed()) { Process.killProcess(Process.myPid()); return; }
        if ("manage-card".equals(error)) setResult(RESULT_OK, new Intent().putExtra("manageCard", true));
        else setResult(error == null ? RESULT_OK : RESULT_CANCELED, new Intent().putExtra("error", error));
        finish();
    }

    @Override protected void onDestroy() {
        stopGame();
        if (menu != null) menu.dismiss();
        super.onDestroy();
        if (owner && !running) Process.killProcess(Process.myPid());
    }
}
