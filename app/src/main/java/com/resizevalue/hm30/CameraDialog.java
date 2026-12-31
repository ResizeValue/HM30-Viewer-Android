package com.resizevalue.hm30;

import android.app.AlertDialog;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static com.resizevalue.hm30.SiyiCamera.Profile;

final class CameraDialog {
    private static final int[] WIDTH = {1280, 1920, 2560, 3840};
    private static final int[] HEIGHT = {720, 1080, 1440, 2160};
    private static final int[] NAMES = {R.string.cam_recordprofile, R.string.cam_liveprofile, R.string.cam_subprofile};
    private static final int[] STATES = {R.string.cam_recordready, R.string.cam_recordactive,
        R.string.cam_nocard, R.string.cam_carderror};
    private final ViewerActivity a;
    private final String host;
    private final SiyiCamera client;
    private final ExecutorService io = Executors.newFixedThreadPool(5);
    private final LinearLayout body;
    private final ScrollView scroll;
    private final AlertDialog dialog;
    private final Profile[] profiles = new Profile[3];
    private AlertDialog prompt;
    private String model, firmware;
    private int selected = 1, state = -1;
    private boolean busy, closed;

    CameraDialog(ViewerActivity owner, String host) {
        a = owner;
        this.host = host;
        client = new SiyiCamera(host);
        body = a.line(true);
        body.setPadding(a.dp(22), a.dp(6), a.dp(22), a.dp(8));
        scroll = new ScrollView(a);
        scroll.addView(body);
        dialog = new AlertDialog.Builder(a).setTitle(R.string.camera_settings).setView(scroll)
            .setNegativeButton(R.string.close_panel, null).setNeutralButton(R.string.cam_refresh, null).create();
        dialog.setOnDismissListener(d -> dismiss());
    }

    void show() {
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> refresh());
        refresh();
    }

    void dismiss() {
        if (closed) return;
        closed = true;
        if (prompt != null) prompt.dismiss();
        dialog.dismiss();
        io.shutdownNow();
    }

    private <T> CompletableFuture<T> read(Callable<T> task, T fallback) {
        return CompletableFuture.supplyAsync(() -> {
            try { return task.call(); }
            catch (Exception e) { return fallback; }
        }, io);
    }

    private void waiting(int text) {
        busy = true;
        body.removeAllViews();
        label(a.getString(text), true);
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(false);
    }

    private void refresh() {
        if (closed || busy) return;
        waiting(R.string.cam_checkingsdk);
        var type = read(client::model, "");
        var version = read(client::firmware, "");
        var sd = read(client::recordState, -1);
        var feed = read(() -> client.read(1), null);
        var record = read(() -> client.read(0), null);
        var sub = type.thenCompose(name -> name.equals("ZT6") || name.equals("ZT30")
            ? read(() -> client.read(2), null) : CompletableFuture.<Profile>completedFuture(null));
        CompletableFuture.allOf(type, version, sd, feed, record, sub).thenRun(() -> a.runOnUiThread(() -> {
            if (closed) return;
            model = type.join();
            firmware = version.join();
            state = sd.join();
            profiles[0] = record.join();
            profiles[1] = feed.join();
            profiles[2] = sub.join();
            if (profiles[selected] == null)
                selected = profiles[1] != null ? 1 : profiles[0] != null ? 0 : 2;
            draw("");
        }));
    }

    private void label(String s, boolean emphasis) {
        body.addView(a.text(s, emphasis ? 16 : 14, emphasis ? 0xff67e8c3 : 0xffcad6df, emphasis),
            a.space(MATCH_PARENT, WRAP_CONTENT, 12));
    }

    private Button button(int title, View.OnClickListener click) {
        Button b = new Button(a);
        b.setText(title);
        b.setAllCaps(false);
        b.setOnClickListener(click);
        body.addView(b, a.space(MATCH_PARENT, WRAP_CONTENT, 6));
        return b;
    }

    private Spinner choices(List<String> options, int index) {
        Spinner s = new Spinner(a);
        s.setAdapter(new ArrayAdapter<>(a, android.R.layout.simple_spinner_dropdown_item, options));
        s.setSelection(index);
        s.setMinimumHeight(a.dp(46));
        body.addView(s, MATCH_PARENT, WRAP_CONTENT);
        return s;
    }

    private void draw(String outcome) {
        busy = false;
        body.removeAllViews();
        scroll.scrollTo(0, 0);
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(true);
        label(((model.isEmpty() ? a.getString(R.string.cam_camera) : model) + "  " + firmware + "   " + host).trim(), false);
        if (!outcome.isEmpty()) label(outcome, true);
        List<Integer> ids = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (int i : new int[]{1, 0, 2}) if (profiles[i] != null) {
            ids.add(i);
            names.add(a.getString(NAMES[i]));
        }
        if (names.isEmpty()) {
            label(a.getString(state < 0 ? R.string.sdk_missing : R.string.cam_noprofile), false);
        } else {
            if (ids.size() == 1) label(names.get(0), true);
            else {
                Spinner profile = choices(names, ids.indexOf(selected));
                profile.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                    public void onNothingSelected(AdapterView<?> parent) {}
                    public void onItemSelected(AdapterView<?> parent, View v, int pos, long itemId) {
                        if (closed || busy || profile.getParent() == null || selected == ids.get(pos)) return;
                        selected = ids.get(pos);
                        draw("");
                    }
                });
            }
            fields(profiles[selected]);
        }
        if (state >= 0) {
            label(a.getString(R.string.cam_sdcontrols), false);
            label(a.getString(STATES[state]), true);
            if (state < 2) {
                int title = state == 1 ? R.string.cam_stoprecord : R.string.cam_startrecord;
                int before = state;
                button(title, v -> confirm(title, a.getString(title) + " · " + host, () -> {
                    state = client.toggle(before);
                    return a.getString(state < 0 ? R.string.cam_unknownresult : STATES[state]);
                }));
                button(R.string.cam_photo, v -> execute(() -> a.getString(client.photo() ?
                    R.string.cam_photodone : R.string.cam_photofailed)));
            }
        }
    }

    private String describe(Profile p) {
        return p.width + " × " + p.height + (p.codec == 1 ? " · H.264 · " : " · H.265 · ") +
            p.kbps + " " + a.getString(R.string.cam_kbps) +
            (p.fps == 0 ? "" : " · " + p.fps + " " + a.getString(R.string.cam_fps));
    }

    private void fields(Profile p) {
        label(describe(p), false);
        if (p.id == 0 && state == 1) {
            label(a.getString(R.string.cam_recordinglocked), false);
            return;
        }
        boolean high = p.id == 0 && (model.equals("A8 mini") || p.width > 1920);
        List<String> sizes = new ArrayList<>();
        int selectedSize = -1;
        for (int i = 0; i < (high ? 4 : 2); i++) {
            if (p.width == WIDTH[i] && p.height == HEIGHT[i]) selectedSize = i;
            sizes.add(WIDTH[i] + " × " + HEIGHT[i]);
        }
        if (selectedSize == -1) {
            selectedSize = sizes.size();
            sizes.add(p.width + " × " + p.height);
        }
        label(a.getString(R.string.cam_resolution), true);
        Spinner size = choices(sizes, selectedSize);
        if (high) label(a.getString(R.string.cam_highmode), false);
        label(a.getString(R.string.cam_codec), true);
        Spinner codec = choices(java.util.Arrays.asList("H.264", "H.265"), p.codec - 1);
        label(a.getString(R.string.cam_rate), true);
        EditText rate = new EditText(a);
        rate.setInputType(InputType.TYPE_CLASS_NUMBER);
        rate.setText(String.format(java.util.Locale.getDefault(), "%d", p.kbps));
        rate.setSelectAllOnFocus(true);
        rate.setContentDescription(a.getString(R.string.cam_rate));
        body.addView(rate, MATCH_PARENT, WRAP_CONTENT);
        button(R.string.cam_apply, v -> {
            int i = size.getSelectedItemPosition();
            int kbps;
            try { kbps = Integer.parseInt(rate.getText().toString()); }
            catch (NumberFormatException e) { kbps = 0; }
            if (i < 0 || i >= (high ? 4 : 2) || kbps < 100 || kbps > 65535) {
                rate.setError(a.getString(R.string.cam_rateerror));
                rate.requestFocus();
                return;
            }
            Profile next = new Profile(p.id, codec.getSelectedItemPosition()+1, WIDTH[i], HEIGHT[i], kbps, 0);
            int msg = p.id == 0 ? R.string.cam_recordconfirm : p.id == 1 ? R.string.cam_confirm : R.string.cam_subconfirm;
            confirm(R.string.cam_writing, a.getString(msg, host, describe(next)), () -> write(next));
        });
    }

    private String write(Profile next) throws InterruptedException {
        try {
            if (next.id == 0) {
                state = client.recordState();
                if (state == 1) return a.getString(R.string.cam_recordinglocked);
            }
            if (!client.write(next)) return a.getString(R.string.cam_rejected);
            Thread.sleep(800);
            Profile result = client.read(next.id);
            profiles[next.id] = result;
            return a.getString(next.matches(result) ? R.string.cam_confirmed : R.string.cam_mismatch, host);
        } catch (IOException e) {
            return a.getString(R.string.cam_unconfirmed, host);
        }
    }

    private void confirm(int title, String message, Callable<String> job) {
        prompt = new AlertDialog.Builder(a).setTitle(title).setMessage(message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(title == R.string.cam_writing ? R.string.cam_apply : title,
                (d, which) -> execute(job)).show();
    }

    private void execute(Callable<String> job) {
        if (closed || busy) return;
        waiting(R.string.cam_waiting);
        read(job, a.getString(R.string.cam_unknownresult)).thenAccept(result -> a.runOnUiThread(() -> {
            if (!closed) draw(result);
        }));
    }
}
