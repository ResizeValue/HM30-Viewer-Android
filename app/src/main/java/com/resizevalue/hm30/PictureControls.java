package com.resizevalue.hm30;

import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.TextureView;
import android.widget.*;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

final class PictureControls {
    private final ViewerActivity a;
    private final SharedPreferences prefs;
    private final TextureView video;
    private final LinearLayout box;
    private final SeekBar brightness, contrast, saturation;
    private final CheckBox flip, mirror;
    private boolean ready;

    PictureControls(ViewerActivity a, LinearLayout box, SharedPreferences prefs, TextureView video) {
        this.a = a;
        this.box = box;
        this.prefs = prefs;
        this.video = video;
        box.addView(a.text(a.getString(R.string.phone_view), 17, 0xfff5f8fc, true), a.space(MATCH_PARENT, WRAP_CONTENT, 18));
        box.addView(a.text(a.getString(R.string.preview_note), 14, 0xffa4b2c4, false), a.space(MATCH_PARENT, WRAP_CONTENT, 5));
        brightness = slider(R.string.brightness, "brightness", 100, 200);
        contrast = slider(R.string.contrast, "contrast", 100, 200);
        saturation = slider(R.string.saturation, "saturation", 100, 200);
        flip = check(R.string.flip_image, "flip");
        mirror = check(R.string.mirror_image, "mirror");
        Button reset = button(R.string.reset_view);
        reset.setOnClickListener(v -> {
            ready = false;
            brightness.setProgress(100);
            contrast.setProgress(100);
            saturation.setProgress(100);
            flip.setChecked(false);
            mirror.setChecked(false);
            ready = true;
            update(true);
        });
        button(R.string.screen_auto).setOnClickListener(v ->
            a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED));
        ready = true;
        update(false);
    }

    private Button button(int title) {
        Button b = new Button(a);
        b.setText(title);
        b.setAllCaps(false);
        b.setTextColor(0xff67e8c3);
        a.button(b, 0xff1a3035, 14);
        box.addView(b, a.space(MATCH_PARENT, WRAP_CONTENT, 10));
        return b;
    }

    private CheckBox check(int title, String key) {
        CheckBox b = new CheckBox(a);
        b.setText(title);
        b.setMinHeight(a.dp(46));
        b.setChecked(prefs.getBoolean(key, false));
        b.setOnCheckedChangeListener((v, on) -> update(true));
        box.addView(b, MATCH_PARENT, WRAP_CONTENT);
        return b;
    }

    private SeekBar slider(int title, String key, int initial, int max) {
        LinearLayout row = a.line(false);
        row.addView(a.text(a.getString(title), 15, 0xffe8eff7, true), new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        TextView value = a.text("", 14, 0xff67e8c3, true);
        value.setGravity(Gravity.END);
        row.addView(value);
        box.addView(row, a.space(MATCH_PARENT, WRAP_CONTENT, 13));
        SeekBar s = new SeekBar(a);
        s.setContentDescription(a.getString(title));
        s.setMax(max);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar v, int x, boolean user) {
                value.setText(String.format(java.util.Locale.getDefault(), "%d", title == R.string.brightness ? x-100 : x));
                update(user);
            }
            public void onStartTrackingTouch(SeekBar v) {}
            public void onStopTrackingTouch(SeekBar v) {}
        });
        s.setProgress(prefs.getInt(key, initial));
        value.setText(String.format(java.util.Locale.getDefault(), "%d",
            title == R.string.brightness ? s.getProgress()-100 : s.getProgress()));
        box.addView(s, MATCH_PARENT, a.dp(42));
        return s;
    }

    private void update(boolean save) {
        if (!ready) return;
        int b = brightness.getProgress(), c = contrast.getProgress(), s = saturation.getProgress();
        float k = c/100f, offset = b-100 + 128*(1-k);
        ColorMatrix matrix = new ColorMatrix();
        matrix.setSaturation(s/100f);
        matrix.postConcat(new ColorMatrix(new float[]{
            k,0,0,0,offset, 0,k,0,0,offset, 0,0,k,0,offset, 0,0,0,1,0}));
        Paint paint = new Paint();
        if (b != 100 || c != 100 || s != 100) paint.setColorFilter(new ColorMatrixColorFilter(matrix));
        video.setLayerPaint(paint);
        video.setRotation(flip.isChecked() ? 180 : 0);
        video.setScaleX(mirror.isChecked() ? -1 : 1);
        if (save) prefs.edit().putInt("brightness", b).putInt("contrast", c).putInt("saturation", s)
            .putBoolean("flip", flip.isChecked()).putBoolean("mirror", mirror.isChecked()).apply();
    }
}
