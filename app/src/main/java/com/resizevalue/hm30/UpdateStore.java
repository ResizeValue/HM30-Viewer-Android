package com.resizevalue.hm30;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;

import java.io.*;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.PublicKey;
import java.security.cert.CertificateFactory;
import javax.net.ssl.HttpsURLConnection;

final class UpdateStore {
    private static final String RELEASES = "https://github.com/ResizeValue/HM30-Viewer-Android/releases/";
    private final Context app;
    private final PackageManager packages;
    private final ConnectivityManager connectivity;
    private final File dir;
    private final File manifest;
    final File apk;

    UpdateStore(Context context) {
        app = context.getApplicationContext();
        packages = app.getPackageManager();
        connectivity = app.getSystemService(ConnectivityManager.class);
        dir = new File(app.getCacheDir(), "verified-updates");
        apk = new File(dir, ReleaseInfo.APK);
        manifest = new File(dir, ReleaseInfo.MANIFEST);
    }

    private static int flags() {
        return Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
    }

    private static Signature signer(PackageInfo info) {
        Signature[] signers = Build.VERSION.SDK_INT >= 28 ?
            info.signingInfo.getApkContentsSigners() : info.signatures;
        if (signers == null || signers.length != 1) throw new SecurityException();
        return signers[0];
    }

    private static long version(PackageInfo info) {
        return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }

    private static void fetch(Network network, String path, long limit, OutputStream out) throws IOException {
        URL url = new URL(RELEASES + path);
        for (int redirects = 0; redirects < 5; redirects++) {
            String host = url.getHost();
            if (!url.getProtocol().equals("https") || url.getUserInfo() != null ||
                (url.getPort() != -1 && url.getPort() != 443) ||
                !(host.equals("github.com") || host.equals("release-assets.githubusercontent.com") ||
                    host.equals("objects.githubusercontent.com"))) throw new IOException();
            HttpsURLConnection http = (HttpsURLConnection) network.openConnection(url);
            try {
                http.setInstanceFollowRedirects(false);
                http.setUseCaches(false);
                http.setConnectTimeout(8000);
                http.setReadTimeout(20000);
                http.setRequestProperty("Accept-Encoding", "identity");
                int code = http.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String next = http.getHeaderField("Location");
                    if (next == null) throw new IOException();
                    url = new URL(url, next);
                    continue;
                }
                if (code != 200 || http.getContentLengthLong() > limit) throw new IOException();
                try (InputStream in = http.getInputStream()) {
                    byte[] buf = new byte[65536];
                    int n;
                    long count = 0;
                    while ((n = in.read(buf)) != -1) {
                        if ((count += n) > limit || Thread.currentThread().isInterrupted())
                            throw new IOException();
                        out.write(buf, 0, n);
                    }
                }
                return;
            } finally {
                http.disconnect();
            }
        }
        throw new IOException();
    }

    private void verifyApk(File candidate, PackageInfo installed, ReleaseInfo release) throws Exception {
        if (!release.matches(candidate)) throw new SecurityException();
        PackageInfo archive = packages.getPackageArchiveInfo(candidate.getAbsolutePath(), flags());
        if (archive == null || !installed.packageName.equals(archive.packageName) ||
            version(archive) != release.code || release.code <= version(installed) ||
            !release.version.equals(archive.versionName) || !signer(installed).equals(signer(archive)))
            throw new SecurityException();
    }

    static final class Result {
        final ReleaseInfo release;
        final boolean ready;
        Result(ReleaseInfo release, boolean ready) { this.release = release; this.ready = ready; }
    }

    Result check(boolean allowMetered, boolean localOnly, Runnable downloading) throws Exception {
        PackageInfo installed = packages.getPackageInfo(app.getPackageName(), flags());
        if (!installed.packageName.equals(ReleaseInfo.PACKAGE)) throw new SecurityException();
        PublicKey key = CertificateFactory.getInstance("X.509")
            .generateCertificate(new ByteArrayInputStream(signer(installed).toByteArray())).getPublicKey();
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException();
        File partial = new File(dir, "partial.apk");
        Files.deleteIfExists(partial.toPath());
        if (manifest.isFile() && apk.isFile()) {
            try {
                if (manifest.length() > 4096) throw new IOException();
                ReleaseInfo cached = ReleaseInfo.verify(Files.readAllBytes(manifest.toPath()), key);
                verifyApk(apk, installed, cached);
                return new Result(cached, true);
            } catch (Exception stale) {
                Files.deleteIfExists(manifest.toPath());
                Files.deleteIfExists(apk.toPath());
            }
        }
        if (localOnly) throw new IOException();
        Network network = connectivity.getActiveNetwork();
        NetworkCapabilities caps = network == null ? null : connectivity.getNetworkCapabilities(network);
        if (caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
            throw new IOException();
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        fetch(network, "latest/download/" + ReleaseInfo.MANIFEST, 4096, buffer);
        byte[] data = buffer.toByteArray();
        ReleaseInfo latest = ReleaseInfo.verify(data, key);
        if (latest.code <= version(installed)) return new Result(null, false);
        if (!allowMetered && !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
            return new Result(latest, false);
        downloading.run();
        try {
            try (OutputStream out = new FileOutputStream(partial)) {
                fetch(network, "download/v" + latest.version + "/" + ReleaseInfo.APK, latest.size, out);
            }
            verifyApk(partial, installed, latest);
            Files.move(partial.toPath(), apk.toPath(), StandardCopyOption.REPLACE_EXISTING);
            Files.write(manifest.toPath(), data);
            return new Result(latest, true);
        } finally {
            Files.deleteIfExists(partial.toPath());
        }
    }
}
