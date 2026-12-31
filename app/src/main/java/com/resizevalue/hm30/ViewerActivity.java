package com.resizevalue.hm30;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.LinkProperties;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;

import java.net.Inet4Address;


import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

public final class ViewerActivity extends Activity implements StreamPlayer.Listener {
    private static final int BG = 0xff0b1016, PANEL = 0xff151e28, TEXT = 0xfff5f8fc,
        DIM = 0xffa4b2c4, MINT = 0xff67e8c3, AMBER = 0xffffbc75;
    private final Handler main = new Handler(Looper.getMainLooper());
    private ConnectivityManager cm;
    private SharedPreferences prefs;
    private Network wifi;
    private String localIp = "", manual, currentUrl, resolution = "";
    private String[] urls;
    private int index, retries;
    private boolean tcp, running, live, failed, full, resumed, reconnect;
    private float aspect = 16f/9;
    private StreamPlayer player;
    private AndroidUpdater updates;
    private FrameLayout root, preview;
    private LinearLayout header, details, action;
    private ScrollView scroll;
    private ImageView actionIcon, expand;
    private TextView badge, actionText, wifiState, source, hint, info;
    private TextureView video;
    private LinearLayout connection, picture, rotateFull;
    private ImageView settingsFull;
    private TextView cameraButton;
    private CameraDialog camera;
    private boolean showingSettings;
    private Viewfinder finder;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        cm = getSystemService(ConnectivityManager.class);
        prefs = getSharedPreferences("viewer", MODE_PRIVATE);
        manual = prefs.getString("url", "");
        tcp = prefs.getBoolean("tcp", true);
        reconnect = state != null && state.getBoolean("resume");
        buildViews();
        player = new StreamPlayer(this, video, this);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
        }
        render();
    }

    int dp(int n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }

    LinearLayout line(boolean vertical) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    TextView text(String s, int size, int color, boolean medium) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        if (medium) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    private ImageView icon(int id, int color) {
        ImageView v = new ImageView(this);
        v.setImageResource(id);
        v.setColorFilter(color);
        return v;
    }

    private GradientDrawable shape(int fill, int radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(radius));
        bg.setColor(fill);
        return bg;
    }

    void button(View v, int fill, int radius) {
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x3345a999), shape(fill, radius), null));
        v.setFocusable(true);
    }

    LinearLayout.LayoutParams space(int w, int h, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = dp(top);
        return p;
    }

    private void buildViews() {
        root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets s = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                v.setPadding(s.left, s.top, s.right, s.bottom);
            } else {
                v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            v.post(this::layout);
            return insets;
        });
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        else root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        setContentView(root);

        header = line(false);
        header.addView(icon(R.drawable.logo, MINT), dp(31), dp(31));
        TextView title = text(getString(R.string.app_name), 23, TEXT, true);
        title.setPadding(dp(11), 0, 0, 0);
        title.setSingleLine(true);
        title.setAutoSizeTextTypeUniformWithConfiguration(14, 23, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        header.addView(title, new LinearLayout.LayoutParams(0, dp(40), 1));
        title.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(tool(R.drawable.rotate_screen, R.string.rotate_screen, v -> rotateScreen()));
        root.addView(header);

        preview = new FrameLayout(this);
        preview.setBackground(shape(Color.BLACK, 20));
        preview.setClipToOutline(true);
        video = new TextureView(this);
        preview.addView(video, new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.CENTER));
        finder = new Viewfinder(this);
        preview.addView(finder);
        badge = text("", 14, MINT, true);
        badge.setGravity(Gravity.CENTER);
        badge.setPadding(dp(12), dp(6), dp(12), dp(6));
        badge.setSingleLine(true);
        badge.setEllipsize(TextUtils.TruncateAt.END);
        preview.addView(badge);
        expand = icon(R.drawable.expand, TEXT);
        button(expand, 0xb00b1016, 14);
        expand.setPadding(dp(11), dp(11), dp(11), dp(11));
        FrameLayout.LayoutParams ep = new FrameLayout.LayoutParams(dp(46), dp(46), Gravity.BOTTOM | Gravity.END);
        ep.setMargins(dp(10), dp(10), dp(10), dp(10));
        preview.addView(expand, ep);
        expand.setOnClickListener(v -> fullscreen(!full));
        rotateFull = tool(R.drawable.rotate_screen, R.string.rotate_screen, v -> rotateScreen());
        FrameLayout.LayoutParams rp = new FrameLayout.LayoutParams(WRAP_CONTENT, dp(48), Gravity.BOTTOM | Gravity.START);
        rp.setMargins(dp(10), dp(10), dp(10), dp(10));
        preview.addView(rotateFull, rp);
        settingsFull = icon(R.drawable.settings, MINT);
        button(settingsFull, 0xc00b1016, 14);
        settingsFull.setPadding(dp(11), dp(11), dp(11), dp(11));
        settingsFull.setContentDescription(getString(R.string.settings_title));
        settingsFull.setOnClickListener(v -> showSettings(true));
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP | Gravity.END);
        sp.setMargins(dp(10), dp(10), dp(10), dp(10));
        preview.addView(settingsFull, sp);
        preview.setOnClickListener(v -> { if (live || full) fullscreen(!full); });
        root.addView(preview);

        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        details = line(true);
        details.setGravity(Gravity.TOP);
        details.setPadding(0, dp(8), 0, dp(8));
        scroll.addView(details);
        root.addView(scroll);
        connection = line(true);
        details.addView(connection, MATCH_PARENT, WRAP_CONTENT);
        LinearLayout section = line(false);
        TextView heading = text(getString(R.string.connection), 19, TEXT, true);
        section.addView(heading, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        section.addView(tool(R.drawable.settings, R.string.settings_title, v -> showSettings(true)));
        connection.addView(section, space(MATCH_PARENT, WRAP_CONTENT, 0));
        LinearLayout list = line(true);
        list.setBackground(shape(PANEL, 18));
        connection.addView(list, space(MATCH_PARENT, WRAP_CONTENT, 8));
        wifiState = row(list, R.drawable.wifi, R.string.wifi_settings, v -> openWifi());
        View divider = new View(this);
        divider.setBackgroundColor(0xff283440);
        LinearLayout.LayoutParams rule = space(MATCH_PARENT, dp(1), 0);
        rule.setMarginStart(dp(64));
        rule.setMarginEnd(dp(16));
        list.addView(divider, rule);
        source = row(list, R.drawable.source, R.string.source, v -> settings());
        hint = text("", 14, DIM, false);
        hint.setLineSpacing(dp(3), 1);
        connection.addView(hint, space(MATCH_PARENT, WRAP_CONTENT, 16));
        info = text("", 13, MINT, true);
        connection.addView(info, space(MATCH_PARENT, WRAP_CONTENT, 10));
        picture = line(true);
        picture.setVisibility(View.GONE);
        details.addView(picture, MATCH_PARENT, WRAP_CONTENT);
        picture.addView(text(getString(R.string.settings_title), 20, TEXT, true));
        LinearLayout cameraRow = line(true);
        cameraRow.setBackground(shape(PANEL, 16));
        picture.addView(cameraRow, space(MATCH_PARENT, WRAP_CONTENT, 10));
        cameraButton = row(cameraRow, R.drawable.source, R.string.camera_settings, v -> {
            if (!live) {
                Toast.makeText(this, R.string.need_video, Toast.LENGTH_SHORT).show();
                return;
            }
            camera = new CameraDialog(this, Uri.parse(currentUrl).getHost());
            camera.show();
        });
        new PictureControls(this, picture, prefs, video);
        if (ReleaseInfo.PACKAGE.equals(getPackageName())) updates = new AndroidUpdater(this, picture);

        action = line(false);
        action.setGravity(Gravity.CENTER);
        actionIcon = icon(R.drawable.play, BG);
        action.addView(actionIcon, dp(22), dp(22));
        actionText = text("", 17, BG, true);
        actionText.setPadding(dp(9), 0, 0, 0);
        action.addView(actionText);
        root.addView(action);
        action.setOnClickListener(v -> {
            if (showingSettings) showSettings(false);
            else if (running) stop(false);
            else if (wifi == null) openWifi();
            else connect();
        });
        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            if (r-l != or-ol || b-t != ob-ot) root.post(this::layout);
        });
        preview.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> preview.post(this::fit));
        video.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> player.resize(r-l, b-t));
    }

    private LinearLayout tool(int image, int label, View.OnClickListener click) {
        LinearLayout view = line(false);
        button(view, 0xe01b3235, 14);
        view.setMinimumHeight(dp(48));
        view.setPadding(dp(11), 0, dp(11), 0);
        view.addView(icon(image, MINT), dp(22), dp(22));
        TextView caption = text(getString(label), 14, MINT, true);
        caption.setPadding(dp(6), 0, 0, 0);
        caption.setMaxWidth(dp(132));
        view.addView(caption);
        view.setOnClickListener(click);
        return view;
    }

    private void showSettings(boolean open) {
        if (full) fullscreen(false);
        showingSettings = open;
        picture.setVisibility(open ? View.VISIBLE : View.GONE);
        connection.setVisibility(open ? View.GONE : View.VISIBLE);
        scroll.scrollTo(0, 0);
        render();
    }

    private void rotateScreen() {
        boolean landscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        setRequestedOrientation(landscape ? ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT :
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }

    private TextView row(LinearLayout list, int image, int title, View.OnClickListener click) {
        LinearLayout row = line(false);
        button(row, Color.TRANSPARENT, 16);
        row.setPadding(dp(18), dp(15), dp(16), dp(15));
        row.setOnClickListener(click);
        row.addView(icon(image, MINT), dp(25), dp(25));
        LinearLayout labels = line(true);
        labels.setPadding(dp(20), 0, dp(6), 0);
        labels.addView(text(getString(title), 16, TEXT, true));
        TextView detail = text("", 13, DIM, false);
        detail.setSingleLine(true);
        detail.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        labels.addView(detail, space(MATCH_PARENT, WRAP_CONTENT, 5));
        row.addView(labels, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        row.addView(icon(R.drawable.next, DIM), dp(20), dp(20));
        list.addView(row, MATCH_PARENT, WRAP_CONTENT);
        return detail;
    }

    private void place(View view, int x, int y, int width, int height) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(width, Math.max(1, height));
        p.leftMargin = x;
        p.topMargin = y;
        view.setLayoutParams(p);
    }

    private void layout() {
        int w = root.getWidth()-root.getPaddingLeft()-root.getPaddingRight();
        int h = root.getHeight()-root.getPaddingTop()-root.getPaddingBottom();
        if (w <= 0 || h <= 0) return;
        int m = dp(20), btn = dp(57);
        if (full) {
            place(preview, 0, 0, w, h);
        } else if (w > h && w >= dp(560)) {
            int right = Math.min(dp(360), (int)(w*.43f));
            int left = w - right - 3*m;
            int ph = Math.min(h - dp(83), left * 9/16);
            place(header, m, 0, left, dp(64));
            place(preview, m, (h + dp(50) - ph)/2, left, ph);
            place(scroll, w-right-m, dp(6), right, h-btn-dp(36));
            place(action, w-right-m, h-btn-dp(14), right, btn);
        } else {
            int content = Math.min(w - 2*m, dp(620));
            int x = (w-content)/2, top = h < dp(580) ? dp(56) : dp(76);
            int ph = Math.min(content*9/16, h/3);
            place(header, x, 0, content, top);
            place(preview, x, top, content, ph);
            int y = top + ph + dp(13);
            place(scroll, x, y, content, h-y-btn-dp(34));
            place(action, x, h-btn-m, content, btn);
        }
    }

    private void fit() {
        int w = preview.getWidth(), h = preview.getHeight();
        if (w <= 0 || h <= 0) return;
        if (w > h*aspect) w = Math.round(h*aspect);
        else h = Math.round(w/aspect);
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) video.getLayoutParams();
        if (p.width == w && p.height == h) return;
        p.width = w;
        p.height = h;
        video.setLayoutParams(p);
    }

    private void render() {
        int status = live ? R.string.live : running ? (retries > 0 ? R.string.retry : R.string.connecting)
            : failed ? R.string.failed : wifi == null ? R.string.no_wifi : R.string.idle;
        badge.setText(getString(R.string.status_text, live ? "●  " : "", getString(status)));
        badge.setTextColor(failed || wifi == null ? AMBER : MINT);
        badge.setBackground(shape(live ? 0xca08141a : Color.TRANSPARENT, 10));
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT,
            live ? Gravity.TOP | Gravity.START : Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        int edge = dp(live ? 12 : 8);
        bp.setMargins(edge, edge, edge, edge);
        badge.setLayoutParams(bp);
        badge.setVisibility(full && live ? View.GONE : View.VISIBLE);
        finder.setVisibility(live ? View.GONE : View.VISIBLE);
        expand.setVisibility(live || full ? View.VISIBLE : View.GONE);
        rotateFull.setVisibility(full ? View.VISIBLE : View.GONE);
        settingsFull.setVisibility(full ? View.VISIBLE : View.GONE);
        cameraButton.setText(live ? Uri.parse(currentUrl).getHost() : getString(R.string.need_video));
        expand.setImageResource(full ? R.drawable.collapse : R.drawable.expand);
        expand.setContentDescription(getString(full ? R.string.exit_full : R.string.full));
        wifiState.setText(wifi == null ? getString(R.string.no_wifi) :
            localIp.isEmpty() ? getString(R.string.wifi_ok) : localIp);
        wifiState.setTextColor(wifi == null ? AMBER : DIM);
        String name = manual.isEmpty() ? (live ? Uri.parse(currentUrl).getHost() : getString(R.string.auto))
            : manual.substring(7);
        source.setText(getString(R.string.pair_text, name, tcp ? "TCP" : "UDP"));
        hint.setText(live ? R.string.active : running ? R.string.waiting :
            failed && wifi != null ? R.string.trouble : R.string.hint);
        hint.setTextColor(failed ? AMBER : DIM);
        info.setText(live ? (resolution.isEmpty() ? "" : resolution + "  ·  ") + Uri.parse(currentUrl).getPath() :
            running ? (index + 1) + "/" + urls.length + "   " + Uri.parse(currentUrl).getHost() : "");
        button(action, running && !showingSettings ? 0xff293742 : MINT, 17);
        actionIcon.setVisibility(showingSettings ? View.GONE : View.VISIBLE);
        actionIcon.setImageResource(running ? R.drawable.stop : R.drawable.play);
        actionIcon.setColorFilter(running ? TEXT : BG);
        actionText.setTextColor(running && !showingSettings ? TEXT : BG);
        actionText.setText(showingSettings ? R.string.close_panel : running ? (live ? R.string.disconnect : R.string.stop) : wifi == null ?
            R.string.wifi_settings : failed ? R.string.again : R.string.connect);
        root.setKeepScreenOn(running);
    }

    private void fullscreen(boolean enabled) {
        full = enabled;
        for (View v : new View[]{header, scroll, action}) v.setVisibility(full ? View.GONE : View.VISIBLE);
        root.setBackgroundColor(full ? Color.BLACK : BG);
        preview.setClipToOutline(!full);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController control = getWindow().getInsetsController();
            if (control != null) {
                control.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                if (full) control.hide(WindowInsets.Type.systemBars());
                else control.show(WindowInsets.Type.systemBars());
            }
        } else {
            int flags = View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
            int current = root.getSystemUiVisibility();
            root.setSystemUiVisibility(full ? current | flags : current & ~flags);
        }
        render();
        layout();
    }

    private void back() {
        if (full) fullscreen(false);
        else if (showingSettings) showSettings(false);
        else finish();
    }

    // Only Android 12 and earlier use this fallback. Android 13+ registers OnBackInvoked above.
    @android.annotation.SuppressLint("GestureBackNavigation")
    @Override public void onBackPressed() { back(); }

    @Override public void onConfigurationChanged(Configuration next) {
        super.onConfigurationChanged(next);
        if (live && !showingSettings) fullscreen(next.orientation == Configuration.ORIENTATION_LANDSCAPE);
        root.post(this::layout);
    }

    private void openWifi() {
        startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
    }

    private RadioButton option(RadioGroup group, String label) {
        RadioButton b = new RadioButton(this);
        b.setId(View.generateViewId());
        b.setText(label);
        b.setTextSize(15);
        b.setMinHeight(dp(44));
        group.addView(b);
        return b;
    }

    private void settings() {
        LinearLayout form = line(true);
        form.setPadding(dp(21), dp(12), dp(21), dp(4));
        RadioGroup modes = new RadioGroup(this);
        RadioButton auto = option(modes, getString(R.string.auto));
        RadioButton custom = option(modes, getString(R.string.custom));
        form.addView(modes, MATCH_PARENT, WRAP_CONTENT);
        EditText url = new EditText(this);
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI |
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        url.setTextSize(15);
        url.setHint(R.string.address);
        url.setSingleLine(true);
        url.setText(prefs.getString("custom", Streams.DEFAULT));
        url.setSelectAllOnFocus(true);
        url.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        form.addView(url, MATCH_PARENT, WRAP_CONTENT);
        modes.setOnCheckedChangeListener((group, id) -> {
            url.setVisibility(custom.isChecked() ? View.VISIBLE : View.GONE);
            url.setError(null);
        });
        modes.check(manual.isEmpty() ? auto.getId() : custom.getId());
        form.addView(text(getString(R.string.transport), 14, DIM, true), space(MATCH_PARENT, WRAP_CONTENT, 17));
        RadioGroup transports = new RadioGroup(this);
        transports.setOrientation(RadioGroup.HORIZONTAL);
        RadioButton t = option(transports, "TCP");
        t.setPadding(0, 0, dp(18), 0);
        RadioButton u = option(transports, "UDP");
        transports.check(tcp ? t.getId() : u.getId());
        form.addView(transports);
        if (running) form.addView(text(getString(R.string.switch_source), 14, DIM, false));
        ScrollView body = new ScrollView(this);
        body.addView(form);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.source)
            .setView(body).setPositiveButton(R.string.save, null).setNegativeButton(R.string.cancel, null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String next = custom.isChecked() ? url.getText().toString().trim() : "";
            if (custom.isChecked() && !Streams.valid(next)) {
                url.setError(getString(R.string.invalid));
                url.requestFocus();
                return;
            }
            boolean play = running;
            stop(false);
            manual = next;
            tcp = t.isChecked();
            SharedPreferences.Editor edit = prefs.edit().putString("url", manual).putBoolean("tcp", tcp);
            if (!manual.isEmpty()) edit.putString("custom", manual);
            edit.apply();
            dialog.dismiss();
            if (play) connect();
            else render();
        });
    }

    private final ConnectivityManager.NetworkCallback network = new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(Network n) {
            if (!resumed) return;
            wifi = n;
            localIp = "";
            if (reconnect) connect();
            else render();
        }

        @Override public void onLinkPropertiesChanged(Network n, LinkProperties props) {
            if (!n.equals(wifi)) return;
            localIp = "";
            for (LinkAddress a : props.getLinkAddresses())
                if (a.getAddress() instanceof Inet4Address) localIp = a.getAddress().getHostAddress();
            render();
        }

        @Override public void onLost(Network n) {
            if (!n.equals(wifi)) return;
            wifi = null;
            boolean pending = running;
            stop(pending);
            reconnect = pending;
        }
    };

    boolean canUpdate() {
        return resumed && !running && !reconnect;
    }

    @Override protected void onResume() {
        super.onResume();
        if (updates != null) updates.resume();
    }

    @Override protected void onPause() {
        if (updates != null) updates.pause();
        super.onPause();
    }

    @Override protected void onStart() {
        super.onStart();
        resumed = true;
        NetworkRequest request = new NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build();
        cm.registerNetworkCallback(request, network, main);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("resume", running || reconnect);
        super.onSaveInstanceState(state);
    }

    @Override protected void onStop() {
        resumed = false;
        cm.unregisterNetworkCallback(network);
        wifi = null;
        boolean pending = running || reconnect;
        stop(false);
        reconnect = pending;
        super.onStop();
    }

    @Override protected void onDestroy() {
        if (updates != null) updates.destroy();
        player.release();
        super.onDestroy();
    }

    private void connect() {
        if (!resumed || wifi == null) return;
        if (!cm.bindProcessToNetwork(wifi)) {
            stop(true);
            return;
        }
        reconnect = failed = live = false;
        running = true;
        retries = index = 0;
        urls = Streams.candidates(manual, prefs.getString("last", ""));
        attempt();
    }

    private void attempt() {
        if (!running) return;
        currentUrl = urls[index];
        resolution = "";
        render();
        player.start(currentUrl, tcp);
    }

    private final Runnable nextAttempt = this::attempt;

    private void stop(boolean error) {
        if (camera != null) camera.dismiss();
        main.removeCallbacks(nextAttempt);
        player.stop();
        cm.bindProcessToNetwork(null);
        reconnect = running = live = false;
        failed = error;
        if (full) fullscreen(false);
        else render();
    }

    @Override public void onVideoSize(int width, int height, float ratio) {
        resolution = width + " × " + height;
        aspect = ratio;
        fit();
        render();
    }

    @Override public void onFrame() {
        live = true;
        retries = 0;
        if (manual.isEmpty()) prefs.edit().putString("last", currentUrl).apply();
        if (!showingSettings && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE)
            fullscreen(true);
        else render();
    }

    @Override public void onFailure() {
        player.stop();
        if (live || retries > 0) {
            live = false;
            if (++retries > 3) { stop(true); return; }
        } else if (++index >= urls.length) {
            stop(true);
            return;
        }
        render();
        main.postDelayed(nextAttempt, retries > 0 ? retries*800L : 150);
    }
}
