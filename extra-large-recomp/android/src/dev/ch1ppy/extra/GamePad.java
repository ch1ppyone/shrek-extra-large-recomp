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
import static android.view.KeyEvent.*;
import static android.view.MotionEvent.*;

final class GamePad extends View implements InputManager.InputDeviceListener {
    // Match runtime/hw/pad.h and the desktop controller layout.
    private static final int LEFT=1, RIGHT=2, DOWN=4, UP=8, Z=16, R=32, L=64,
            A=256, B=512, X=1024, Y=2048, START=4096;
    private static final int[] MASK = { L, START, R, Z, UP, DOWN, LEFT, RIGHT, A, B, X, Y };
    private final String[] labels = { "L", "START", "R", "Z", "▲", "▼", "◀", "▶", "A", "B", "X", "Y" };
    private static final int START_INDEX = 1;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ValueAnimator fade = new ValueAnimator();
    private int controlsAlpha = 255;
    private boolean bookActive;
    private final float[] px = new float[MASK.length], py = new float[MASK.length];
    private final InputManager input;
    private float unit, left, right, bottom;
    private int mainId = -1, cameraId = -1, device = -1;
    private int keys, touch, hats, x, y, cx, cy, l, r;

    GamePad(Context context, boolean russian) {
        super(context);
        if (russian) labels[START_INDEX] = "СТАРТ";
        input = context.getSystemService(InputManager.class);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setFakeBoldText(true);
        fade.setDuration(180);
        fade.addUpdateListener(animation -> {
            controlsAlpha = (int) animation.getAnimatedValue();
            invalidate();
        });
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
    @Override public void onInputDeviceRemoved(int id) { if (device == id) reset(); }

    void setBookActive(boolean active) {
        bookActive = active;
        // Release held touch controls, keeping physical controllers independent.
        if (active && device == -1) reset();
        fade.cancel();
        fade.setIntValues(controlsAlpha, active ? 0 : 255);
        fade.start();
    }

    void reset() {
        mainId = cameraId = device = -1;
        keys = hats = touch = x = y = cx = cy = l = r = 0;
        send();
        invalidate();
    }

    private void send() {
        int mask = keys | touch | hats | (l > 233 ? L : 0) | (r > 233 ? R : 0);
        GameActivity.nativePad(mask, 128+x, 128+y, 128+cx, 128+cy,
                (mask & L) != 0 ? 255 : l, (mask & R) != 0 ? 255 : r);
    }

    private void useController(int id) {
        if (device == id) return;
        reset();
        device = id;
    }

    boolean key(KeyEvent event) {
        int bit;
        switch (event.getKeyCode()) {
            case KEYCODE_BUTTON_A: bit=A; break;
            case KEYCODE_BUTTON_X: bit=B; break;
            case KEYCODE_BUTTON_B: bit=X; break;
            case KEYCODE_BUTTON_Y: bit=Y; break;
            case KEYCODE_BUTTON_START: bit=START; break;
            case KEYCODE_BUTTON_L1: case KEYCODE_BUTTON_L2: bit=L; break;
            case KEYCODE_BUTTON_R1: bit=Z; break;
            case KEYCODE_BUTTON_R2: bit=R; break;
            case KEYCODE_DPAD_LEFT: bit=LEFT; break;
            case KEYCODE_DPAD_RIGHT: bit=RIGHT; break;
            case KEYCODE_DPAD_DOWN: bit=DOWN; break;
            case KEYCODE_DPAD_UP: bit=UP; break;
            default: return false;
        }
        useController(event.getDeviceId());
        if (event.getAction() == KeyEvent.ACTION_DOWN) keys |= bit;
        else keys &= ~bit;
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
        useController(event.getDeviceId());
        x = axis(event.getAxisValue(AXIS_X));
        y = axis(-event.getAxisValue(AXIS_Y));
        cx = axis(event.getAxisValue(AXIS_Z));
        cy = axis(-event.getAxisValue(AXIS_RZ));
        l = trigger(event, AXIS_LTRIGGER, AXIS_BRAKE);
        r = trigger(event, AXIS_RTRIGGER, AXIS_GAS);
        float dx = event.getAxisValue(AXIS_HAT_X), dy = event.getAxisValue(AXIS_HAT_Y);
        hats = (dx < 0 ? LEFT : dx > 0 ? RIGHT : 0) | (dy < 0 ? UP : dy > 0 ? DOWN : 0);
        send();
        return true;
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        unit = Math.min(h, w / 1.6f) / 100;
        left = 20 * unit;
        right = w - left;
        bottom = h - 19 * unit;
        float[] dx = { -7, 9, 7, -9, 0, 0, -11, 11, 0, -12, 12, 0 };
        float[] dy = { 12, 12, 12, 12, 29, 51, 40, 40, 54, 42, 42, 30 };
        for (int i = 0; i < MASK.length; i++) {
            px[i] = (i < 2 || (i >= 4 && i < 8) ? left : right) + dx[i] * unit;
            py[i] = dy[i] * unit;
        }
    }

    private void circle(Canvas c, float x, float y, float radius, boolean held, String name) {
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

    private float buttonX(int button) {
        // Keep the skip control in the left margin of a 4:3 movie on a wide display.
        return bookActive && button == START_INDEX ? 7 * unit : px[button];
    }

    @Override protected void onDraw(Canvas c) {
        if (device != -1) return;
        circle(c, buttonX(START_INDEX), py[START_INDEX], (bookActive ? 6 : 7)*unit, (touch & START)!=0, labels[START_INDEX]);
        if (controlsAlpha == 0) return;
        if (controlsAlpha < 255) c.saveLayerAlpha(null, controlsAlpha);
        for (int i=0; i<MASK.length; i++) {
            if (i != START_INDEX) circle(c, px[i], py[i], 5.2f*unit, (touch & MASK[i])!=0, labels[i]);
        }
        circle(c, left, bottom, 14*unit, false, "");
        circle(c, left+x*unit/14, bottom-y*unit/14, 6*unit, mainId!=-1, "L");
        circle(c, right, bottom, 14*unit, false, "");
        circle(c, right+cx*unit/14, bottom-cy*unit/14, 6*unit, cameraId!=-1, "C");
        if (controlsAlpha < 255) c.restore();
    }

    private boolean hits(int button, float u, float v) {
        return Math.hypot(u-buttonX(button), v-py[button]) <= (button == START_INDEX ? 8 : 6)*unit;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (bookActive && event.getActionMasked() == MotionEvent.ACTION_DOWN
                && !hits(START_INDEX, event.getX(), event.getY()))
            return false;
        if (device != -1 || event.getActionMasked() == ACTION_CANCEL) reset();
        if (event.getActionMasked() == ACTION_CANCEL) return true;
        int action = event.getActionMasked();
        touch = x = y = cx = cy = 0;
        for (int i = 0; i < event.getPointerCount(); i++) {
            int id = event.getPointerId(i);
            if ((action == MotionEvent.ACTION_UP || action == ACTION_POINTER_UP) && i == event.getActionIndex()) {
                if (id == mainId) mainId = -1;
                if (id == cameraId) cameraId = -1;
                continue;
            }
            float u = event.getX(i), v = event.getY(i);
            if (bookActive) {
                if (hits(START_INDEX, u, v)) touch |= START;
                continue;
            }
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
                    if (hits(j, u, v)) {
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
