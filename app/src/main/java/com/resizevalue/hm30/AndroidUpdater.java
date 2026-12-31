package com.resizevalue.hm30;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class AndroidUpdater {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private final ViewerActivity activity;
    private final UpdateStore store;
    private final Button button;
    private boolean foreground, started, permissionPending, busy, manual;
    private AlertDialog dialog;

    AndroidUpdater(ViewerActivity owner, LinearLayout panel) {
        activity = owner;
        store = new UpdateStore(owner);
        button = new Button(owner);
        button.setAllCaps(false);
        button.setText(R.string.update_check);
        button.setTextColor(0xff67e8c3);
        owner.button(button, 0xff1a3035, 14);
        button.setOnClickListener(v -> {
            if (!owner.canUpdate()) toast(R.string.update_idle);
            else if (busy) {
                manual = true;
                toast(button.getText());
            } else check(true, false, false);
        });
        panel.addView(button, owner.space(-1, -2, 12));
    }

    void resume() {
        foreground = true;
        if (permissionPending) {
            permissionPending = false;
            if (activity.getPackageManager().canRequestPackageInstalls()) check(true, false, true);
            else toast(R.string.update_permission);
        } else if (!started) {
            started = true;
            if (activity.canUpdate()) check(false, false, false);
        }
    }

    void pause() { foreground = false; }

    void destroy() {
        foreground = false;
        if (dialog != null) dialog.dismiss();
    }

    private void toast(int text) { toast(activity.getString(text)); }

    private void toast(CharSequence text) {
        Toast.makeText(activity, text, Toast.LENGTH_LONG).show();
    }

    private void check(boolean user, boolean metered, boolean install) {
        if (busy || !activity.canUpdate()) return;
        busy = true;
        manual = user;
        button.setText(R.string.update_checking);
        IO.execute(() -> {
            try {
                UpdateStore.Result result = store.check(metered, install, () ->
                    activity.runOnUiThread(() -> button.setText(R.string.update_downloading)));
                activity.runOnUiThread(() -> finish(result, install));
            } catch (Exception unavailable) {
                activity.runOnUiThread(() -> finish(null, install));
            }
        });
    }

    private void finish(UpdateStore.Result result, boolean install) {
        busy = false;
        button.setText(R.string.update_check);
        if (!foreground || activity.isFinishing() || activity.isDestroyed() || !activity.canUpdate()) return;
        if (result == null || result.release == null) {
            if (manual) toast(result == null ? R.string.update_failed : R.string.update_current);
            return;
        }
        if (install) {
            openInstaller();
            return;
        }
        AlertDialog.Builder prompt = new AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.update_title, result.release.version))
            .setNegativeButton(R.string.update_later, null);
        if (!result.ready) {
            String mb = Long.toString((result.release.size + 999999) / 1000000);
            prompt.setMessage(activity.getString(R.string.update_metered, mb))
                .setPositiveButton(R.string.update_download, (d, w) -> check(true, true, false));
        } else {
            prompt.setMessage(R.string.update_ready).setPositiveButton(R.string.update_install, (d, w) -> {
                if (activity.getPackageManager().canRequestPackageInstalls()) check(true, false, true);
                else askPermission();
            });
        }
        dialog = prompt.show();
    }

    private void askPermission() {
        dialog = new AlertDialog.Builder(activity).setMessage(R.string.update_permission)
            .setNegativeButton(R.string.update_later, null)
            .setPositiveButton(R.string.update_open, (d, w) -> {
                try {
                    permissionPending = true;
                    activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + activity.getPackageName())));
                } catch (ActivityNotFoundException | SecurityException e) {
                    permissionPending = false;
                    toast(R.string.update_error);
                }
            }).show();
    }

    private void openInstaller() {
        try {
            Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".updates", store.apk);
            activity.startActivity(new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (ActivityNotFoundException | SecurityException | IllegalArgumentException e) {
            toast(R.string.update_error);
        }
    }
}
