package dev.ch1ppy.extra;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.io.InputStream;

// The same two artwork files are used by the desktop launcher.
final class LauncherView extends LinearLayout {
    static final int INK = 0xff0c1a17, GOLD = 0xffffd477, TEXT = 0xfffff4d8, MUTED = 0xffb7cec0;
    private static final int[][] STATES = {
            {-android.R.attr.state_enabled}, {android.R.attr.state_focused},
            {android.R.attr.state_checked}, {android.R.attr.state_selected}, {}
    };

    final LinearLayout rail, panel;
    final boolean wide;
    private final Bitmap logo;

    static Bitmap art(Context context, String name) {
        try (InputStream stream = context.getAssets().open(name + ".png")) {
            return BitmapFactory.decodeStream(stream);
        } catch (IOException e) {
            return null;
        }
    }

    LauncherView(Context context, Bitmap scene, Bitmap logo, boolean home) {
        super(context);
        this.logo = logo;
        setBackgroundColor(INK);
        setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        android.content.res.Configuration config = getResources().getConfiguration();
        wide = config.screenWidthDp >= 540 && config.screenWidthDp > config.screenHeightDp;
        setOrientation(wide ? HORIZONTAL : VERTICAL);
        FrameLayout cover = new FrameLayout(context);
        ImageView background = new ImageView(context);
        background.setImageBitmap(scene);
        background.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (home || wide) cover.addView(background, -1, -1);
        rail = new LinearLayout(context);
        rail.setOrientation(VERTICAL);
        int inset = dp(wide ? 16 : 12);
        rail.setPadding(inset, dp(8), inset, dp(10));
        rail.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                home ? new int[]{0x25071615,0x00071615,0xc4071615} : new int[]{0xd0091713,0xe6091713}));
        cover.addView(rail, -1, -1);
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        panel = new LinearLayout(context);
        panel.setOrientation(VERTICAL);
        panel.setGravity(home ? Gravity.CENTER_VERTICAL : Gravity.TOP);
        int pad = dp(Math.min(52, config.screenWidthDp / 26));
        panel.setPadding(pad,dp(8),pad,dp(12));
        panel.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xff172f27,INK}));
        scroll.addView(panel);
        if (wide) {
            float share = home ? .38f : .30f;
            addView(cover,new LayoutParams(0,-1,share));
            addView(scroll,new LayoutParams(0,-1,1-share));
        } else {
            addView(cover, home ? new LayoutParams(-1,0,.37f) : new LayoutParams(-1,-2));
            addView(scroll,new LayoutParams(-1,0,home ? .63f : 1f));
        }
    }

    void brand() {
        ImageView mark = new ImageView(getContext());
        mark.setImageBitmap(logo);
        mark.setContentDescription("Shrek Extra Large Recomp");
        mark.setScaleType(ImageView.ScaleType.FIT_CENTER);
        mark.setPadding(dp(6),0,dp(6),dp(16));
        rail.addView(mark, new LayoutParams(-1,0,1));
    }

    int dp(int size) { return Math.round(size * getResources().getDisplayMetrics().density); }

    TextView title(String label) {
        TextView t = new TextView(getContext());
        t.setText(label);
        t.setTextSize(21);
        t.setTextColor(TEXT);
        t.setTypeface(Typeface.SERIF, Typeface.BOLD);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(dp(44));
        t.setAccessibilityHeading(true);
        return t;
    }

    private ColorStateList colors(int disabled, int focus, int active, int normal) {
        return new ColorStateList(STATES, new int[]{disabled,focus,active,active,normal});
    }

    void style(TextView b, boolean primary) {
        GradientDrawable fill = new GradientDrawable();
        fill.setCornerRadius(dp(10));
        fill.setColor(colors(0xff1a3028, primary ? 0xffffe7ae : 0xff41644e, 0xff364b33,
                primary ? GOLD : 0xff203d32));
        fill.setStroke(dp(1), colors(0xff32463c,0xffffffff,GOLD, primary ? 0xffffe8ad : 0xff466452));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),fill,null));
        b.setTextColor(colors(0xff91a99c,primary ? INK : TEXT,GOLD,primary ? INK : TEXT));
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(primary ? 52 : 48));
        b.setMinWidth(0);
        b.setTextSize(primary ? 18 : 15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setPadding(dp(6),dp(5),dp(6),dp(5));
        b.setAllCaps(false);
        b.setStateListAnimator(null);
    }

    Button action(String name, boolean primary, OnClickListener listener) {
        Button b = new Button(getContext());
        style(b,primary);
        b.setText(name);
        b.setOnClickListener(listener);
        return b;
    }

    void cell(LinearLayout row, View view) {
        LayoutParams p = row.getOrientation() == HORIZONTAL ?
                new LayoutParams(0,-2,1) : new LayoutParams(-1,-2);
        if (row.getChildCount() != 0) {
            if (row.getOrientation() == HORIZONTAL) p.leftMargin = dp(8);
            else p.topMargin = dp(8);
        }
        row.addView(view,p);
    }
}
