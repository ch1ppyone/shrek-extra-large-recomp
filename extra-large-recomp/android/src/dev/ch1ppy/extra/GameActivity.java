package dev.ch1ppy.extra;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Process;
import android.system.ErrnoException;
import android.system.Os;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import java.io.File;
import java.io.IOException;

public class GameActivity extends Activity implements SurfaceHolder.Callback {
    private native String nativeRun(String iso, String saveDir, int scale, String hdDir, boolean widescreen);
    private static native void nativeSurface(Surface surface);
    private static native void nativePause(boolean paused);
    private static native void nativeStop();
    static native void nativePad(int buttons, int x, int y, int cx, int cy, int l, int r);

    private GamePad pad;
    // Keep the card locked until :game exits, including any last EXI write after nativeRun returns.
    private SaveCard save;
    private boolean started, running, resumed, stopping, english;
    private AlertDialog menu;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        english = getIntent().getBooleanExtra("english", true);
        try {
            System.loadLibrary("shrek");
        } catch (UnsatisfiedLinkError e) {
            done("Не удалось загрузить libshrek.so. " + e.getMessage());
            return;
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xff000000);
        SurfaceView output = new SurfaceView(this);
        output.getHolder().addCallback(this);
        root.addView(output);
        pad = new GamePad(this, getIntent().getBooleanExtra("ru", false));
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
        File disc = new File(getFilesDir(), "game.iso");
        String textures = getIntent().getBooleanExtra("hd", false) ? new File(getFilesDir(), "hd").getPath() : "";
        boolean russian = getIntent().getBooleanExtra("ru", false);
        new Thread(() -> {
            if (russian) {
                File dir = new File(getFilesDir(), "ru");
                try {
                    RussianPack.verify(dir);
                    Os.setenv("GCN_MOD", dir.getAbsolutePath(), true);
                } catch (IOException | ErrnoException e) {
                    runOnUiThread(() -> done("Не удалось включить перевод. " + e.getMessage()));
                    return;
                }
            }
            try {
                int language = getIntent().getIntExtra("palLanguage", 0);
                String[] languages = {"en", "de", "fr", "es", "it"};
                if (language > 0 && language <= languages.length)
                    Os.setenv("GCN_LANGUAGE", languages[language - 1], true);
                save = new SaveCard(getFilesDir(), slot);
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
    private void bookChanged(boolean active) {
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
        // Runtime globals belong to one play session. Only this activity runs in :game.
        if (!running) Process.killProcess(Process.myPid());
    }
}
