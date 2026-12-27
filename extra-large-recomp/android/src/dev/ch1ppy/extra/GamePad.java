package dev.ch1ppy.extra;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.hardware.input.InputManager;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import java.util.Locale;
import static android.view.KeyEvent.*;
import static android.view.MotionEvent.*;
import static dev.ch1ppy.extra.PadLayout.START_INDEX;

final class GamePad extends View implements InputManager.InputDeviceListener {
    // Match runtime/hw/pad.h and the desktop controller layout.
    private static final int LEFT=1, RIGHT=2, DOWN=4, UP=8, Z=16, R=32, L=64,
            A=256, B=512, X=1024, Y=2048, START=4096;
    // Keep in sync with MainActivity's one-based bookPrompts choices and phone.cpp.
    static final int GAMECUBE=2, XBOX=3, PLAYSTATION=4, SWITCH=5, KEYBOARD=6;
    private static final int TOUCH = Integer.MIN_VALUE; // -1 is Android's virtual keyboard.
    private final int promptOverride;
    private int prompts = GAMECUBE;
    private static final int[] MASK = { L, START, R, Z, UP, DOWN, LEFT, RIGHT, A, B, X, Y };
    private final String[] labels = { "L", "START", "R", "Z", "▲", "▼", "◀", "▶", "A", "B", "X", "Y" };
    private final boolean sideControls;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ValueAnimator fade = new ValueAnimator();
    private int controlsAlpha = 255;
    private boolean bookActive;
    private final InputManager input;
    private PadLayout layout;
    private int mainId = -1, cameraId = -1, device = TOUCH;
    private int keys, touch, hats, x, y, cx, cy, l, r;

    GamePad(Context context, boolean russian, int promptOverride, boolean sideControls) {
        super(context);
        this.sideControls = sideControls;
        this.promptOverride = promptOverride;
        if (russian) labels[START_INDEX] = "СТАРТ";
        input = context.getSystemService(InputManager.class);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setFakeBoldText(true);
        fade.setDuration(180);
        fade.addUpdateListener(animation -> {
            controlsAlpha = (int) animation.getAnimatedValue();
            invalidate();
        });
        send();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        input.registerInputDeviceListener(this, null);
    }

    @Override protected void onDetachedFromWindow() {
        fade.cancel();
        input.unregisterInputDeviceListener(this);
        super.onDetachedFromWindow();
    }

    @Override public void onInputDeviceAdded(int id) {}
    @Override public void onInputDeviceChanged(int id) {}
    @Override public void onInputDeviceRemoved(int id) {
        if (device == id) {
            select(TOUCH, GAMECUBE);
            send();
        }
    }

    void setBookActive(boolean active) {
        bookActive = active;
        // Release held touch controls, keeping physical controllers independent.
        if (active && device == TOUCH) reset();
        fade.cancel();
        fade.setIntValues(controlsAlpha, active ? 0 : 255);
        fade.start();
    }

    void reset() {
        // Pausing releases held inputs without changing the last active device.
        select(device, prompts);
        send();
    }

    private void select(int id, int detected) {
        device = id;
        prompts = detected;
        mainId = cameraId = -1;
        keys = hats = touch = x = y = cx = cy = l = r = 0;
        invalidate();
    }

    static int bookPrompts(int choice, int detected) {
        return choice >= GAMECUBE && choice <= KEYBOARD ? choice : detected;
    }

    private void send() {
        int mask = keys | touch | hats | (l > 233 ? L : 0) | (r > 233 ? R : 0);
        GameActivity.nativePad(mask & 0xffff, 128+x, 128+y, 128+cx, 128+cy,
                (mask & L) != 0 ? 255 : l, (mask & R) != 0 ? 255 : r, bookPrompts(promptOverride, prompts));
    }

    static int gamepadPrompts(int vendor, String name) {
        if (vendor == 0x054c) return PLAYSTATION;
        if (vendor == 0x057e) return SWITCH;
        if (vendor == 0x045e) return XBOX;
        String model = name.toLowerCase(Locale.ROOT);
        if (model.contains("playstation") || model.contains("dualshock") || model.contains("dualsense")
                || model.contains("ps4") || model.contains("ps5")) return PLAYSTATION;
        if (model.contains("nintendo") || model.contains("switch") || model.contains("joy-con")) return SWITCH;
        return XBOX;
    }

    private boolean useController(int id, boolean keyboard, boolean active) {
        if (device == id && keyboard == (prompts == KEYBOARD)) return true;
        // Stale releases, key repeats and stick drift must not steal control.
        if (!active) return false;
        if (keyboard) select(id, KEYBOARD);
        else {
            InputDevice pad = input.getInputDevice(id);
            select(id, pad == null ? XBOX : gamepadPrompts(pad.getVendorId(), pad.getName()));
        }
        return true;
    }

    // Desktop keys. Use the high bits for arrows driving the main stick, separate from IJKL.
    static int button(int code, boolean keyboard) {
        switch (code) {
            case KEYCODE_BUTTON_A: case KEYCODE_X: return A;
            case KEYCODE_BUTTON_X: case KEYCODE_Z: return B;
            case KEYCODE_BUTTON_B: case KEYCODE_C: return X;
            case KEYCODE_BUTTON_Y: case KEYCODE_S: return Y;
            case KEYCODE_BUTTON_START: case KEYCODE_ENTER: case KEYCODE_NUMPAD_ENTER: return START;
            case KEYCODE_BUTTON_L1: case KEYCODE_BUTTON_L2: case KEYCODE_Q: return L;
            case KEYCODE_BUTTON_R1: case KEYCODE_D: return Z;
            case KEYCODE_BUTTON_R2: case KEYCODE_W: return R;
            case KEYCODE_J: return LEFT;
            case KEYCODE_L: return RIGHT;
            case KEYCODE_K: return DOWN;
            case KEYCODE_I: return UP;
            case KEYCODE_DPAD_LEFT: return keyboard ? LEFT << 16 : LEFT;
            case KEYCODE_DPAD_RIGHT: return keyboard ? RIGHT << 16 : RIGHT;
            case KEYCODE_DPAD_DOWN: return keyboard ? DOWN << 16 : DOWN;
            case KEYCODE_DPAD_UP: return keyboard ? UP << 16 : UP;
            default: return 0;
        }
    }

    boolean key(KeyEvent event) {
        int code = event.getKeyCode();
        boolean keyboard = code >= KEYCODE_A && code <= KEYCODE_Z || code == KEYCODE_ENTER
                || code == KEYCODE_NUMPAD_ENTER || (code >= KEYCODE_DPAD_UP && code <= KEYCODE_DPAD_RIGHT
                && event.isFromSource(InputDevice.SOURCE_KEYBOARD) && !event.isFromSource(InputDevice.SOURCE_GAMEPAD));
        int bit = button(code, keyboard);
        if (bit == 0) return false;
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        if (!useController(event.getDeviceId(), keyboard, down && event.getRepeatCount() == 0)) return true;
        if (down) keys |= bit;
        else keys &= ~bit;
        if (keyboard) {
            int arrows = keys >>> 16;
            x = ((arrows & RIGHT) != 0 ? 100 : 0) - ((arrows & LEFT) != 0 ? 100 : 0);
            y = ((arrows & UP) != 0 ? 100 : 0) - ((arrows & DOWN) != 0 ? 100 : 0);
        }
        send();
        return true;
    }

    private static int axis(float value) {
        if (Math.abs(value) < .12f) return 0;
        return Math.max(-127, Math.min(127, Math.round(127 * value)));
    }

    private static int trigger(MotionEvent event, int first, int second) {
        float v = Math.max(event.getAxisValue(first), event.getAxisValue(second));
        return Math.max(0, Math.min(255, Math.round(v * 255)));
    }

    boolean stick(MotionEvent event) {
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.getAction() != ACTION_MOVE) return false;
        int sx = axis(event.getAxisValue(AXIS_X)), sy = axis(-event.getAxisValue(AXIS_Y));
        int scx = axis(event.getAxisValue(AXIS_Z)), scy = axis(-event.getAxisValue(AXIS_RZ));
        int sl = trigger(event, AXIS_LTRIGGER, AXIS_BRAKE), sr = trigger(event, AXIS_RTRIGGER, AXIS_GAS);
        float dx = event.getAxisValue(AXIS_HAT_X), dy = event.getAxisValue(AXIS_HAT_Y);
        boolean active = (sx | sy | scx | scy) != 0 || sl >= 31 || sr >= 31 || dx != 0 || dy != 0;
        if (!useController(event.getDeviceId(), false, active)) return true;
        x = sx; y = sy; cx = scx; cy = scy; l = sl; r = sr;
        hats = (dx < 0 ? LEFT : dx > 0 ? RIGHT : 0) | (dy < 0 ? UP : dy > 0 ? DOWN : 0);
        send();
        return true;
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        layout = new PadLayout(w, h, sideControls);
        if (sideControls && device == TOUCH) reset();
    }

    private void circle(Canvas c, float x, float y, float radius, boolean held, String name) {
        float unit = layout.unit;
        paint.setColor(held ? 0xddc1e783 : 0x88334238);
        paint.setStyle(Paint.Style.FILL);
        c.drawCircle(x,y,radius,paint);
        paint.setColor(0xaaffffff);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(.4f * unit);
        c.drawCircle(x,y,radius,paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(held ? 0xff101b17 : 0xeeffffff);
        paint.setTextSize((name.length() > 1 ? 2.8f : 5f) * unit);
        c.drawText(name, x, y - (paint.ascent()+paint.descent())/2, paint);
    }

    @Override protected void onDraw(Canvas c) {
        if (device != TOUCH || layout == null) return;
        int save = c.save();
        if (sideControls) c.clipOutRect(layout.gameLeft, 0, layout.gameRight, layout.height);
        circle(c, layout.buttonX(START_INDEX, bookActive), layout.py[START_INDEX],
                (bookActive ? 6 : 7)*layout.unit, (touch & START)!=0, labels[START_INDEX]);
        if (controlsAlpha > 0) drawControls(c);
        c.restoreToCount(save);
    }

    private void drawControls(Canvas c) {
        float unit = layout.unit, left = layout.left, right = layout.right, bottom = layout.bottom;
        if (controlsAlpha < 255) c.saveLayerAlpha(null, controlsAlpha);
        for (int i=0; i<MASK.length; i++) {
            if (i != START_INDEX) circle(c, layout.px[i], layout.py[i], 5.2f*unit, (touch & MASK[i])!=0, labels[i]);
        }
        circle(c, left, bottom, 14*unit, false, "");
        circle(c, left+x*unit/14, bottom-y*unit/14, 6*unit, mainId!=-1, "L");
        circle(c, right, bottom, 14*unit, false, "");
        circle(c, right+cx*unit/14, bottom-cy*unit/14, 6*unit, cameraId!=-1, "C");
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (layout == null) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN && (!layout.accepts(event.getX(), event.getY())
                || (bookActive && !layout.hits(START_INDEX, event.getX(), event.getY(), true)))) return false;
        if (device != TOUCH) {
            if (action != MotionEvent.ACTION_DOWN && action != ACTION_POINTER_DOWN) return true;
            if (!layout.accepts(event.getX(event.getActionIndex()), event.getY(event.getActionIndex()))) return true;
            select(TOUCH, GAMECUBE);
        }
        if (action == ACTION_CANCEL) { reset(); return true; }
        touch = x = y = cx = cy = 0;
        for (int i = 0; i < event.getPointerCount(); i++) {
            int id = event.getPointerId(i);
            float u = event.getX(i), v = event.getY(i);
            if (!layout.accepts(u, v) || ((action == MotionEvent.ACTION_UP || action == ACTION_POINTER_UP)
                    && i == event.getActionIndex())) {
                if (id == mainId) mainId = -1;
                if (id == cameraId) cameraId = -1;
                continue;
            }
            if (bookActive) {
                if (layout.hits(START_INDEX, u, v, true)) touch |= START;
                continue;
            }
            float unit = layout.unit, left = layout.left, right = layout.right, bottom = layout.bottom;
            if ((action == MotionEvent.ACTION_DOWN || action == ACTION_POINTER_DOWN) && i == event.getActionIndex()) {
                if (mainId == -1 && Math.hypot(u-left, v-bottom) < 17*unit) mainId = id;
                if (cameraId == -1 && Math.hypot(u-right, v-bottom) < 17*unit) cameraId = id;
            }
            if (id == mainId || id == cameraId) {
                float dx = u - (id == mainId ? left : right), dy = bottom - v;
                float norm = Math.max(11 * unit, (float)Math.hypot(dx, dy));
                if (id == mainId) { x = axis(dx/norm); y = axis(dy/norm); }
                else { cx = axis(dx/norm); cy = axis(dy/norm); }
            } else {
                for (int j=0; j<MASK.length; j++) {
                    if (layout.hits(j, u, v, false)) {
                        touch |= MASK[j];
                        break;
                    }
                }
            }
        }
        send();
        invalidate();
        return true;
    }
}
