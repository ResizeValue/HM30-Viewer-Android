package com.resizevalue.hm30;

import java.io.*;
import java.security.*;
import java.util.Base64;
import static java.nio.charset.StandardCharsets.US_ASCII;

final class ReleaseInfo {
    static final String PACKAGE = "com.resizevalue.hm30";
    static final String APK = "HM30-Viewer-Android.apk";
    static final String MANIFEST = "HM30-Viewer-update.txt";
    static final long LIMIT = 180L * 1024 * 1024;
    final int code;
    final String version;
    final long size;
    final String digest;

    ReleaseInfo(int code, String version, long size, String digest) {
        if (code < 1 || !version.matches("[0-9]{1,6}\\.[0-9]{1,6}\\.[0-9]{1,6}") ||
            size <= 0 || size > LIMIT || !digest.matches("[0-9a-f]{64}"))
            throw new IllegalArgumentException("Invalid release");
        this.code = code;
        this.version = version;
        this.size = size;
        this.digest = digest;
    }

    String body() {
        return PACKAGE + "\n" + code + "\n" + version + "\n" + size + "\n" + digest + "\n";
    }

    static ReleaseInfo verify(byte[] data, PublicKey key) throws GeneralSecurityException {
        if (data.length > 4096) throw new SignatureException();
        String[] lines = new String(data, US_ASCII).split("\n", -1);
        if (lines.length != 7 || !lines[6].isEmpty() || !PACKAGE.equals(lines[0]))
            throw new SignatureException();
        ReleaseInfo info = new ReleaseInfo(Integer.parseInt(lines[1]), lines[2],
            Long.parseLong(lines[3]), lines[4]);
        Signature verifier = Signature.getInstance("SHA256withRSA");
        verifier.initVerify(key);
        verifier.update(info.body().getBytes(US_ASCII));
        if (!verifier.verify(Base64.getDecoder().decode(lines[5]))) throw new SignatureException();
        return info;
    }

    static String sha256(File file) throws IOException, GeneralSecurityException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] block = new byte[65536];
        try (InputStream in = new FileInputStream(file)) {
            int n;
            while ((n = in.read(block)) != -1) digest.update(block, 0, n);
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) hex.append(Integer.toHexString((b & 255) + 256).substring(1));
        return hex.toString();
    }

    boolean matches(File file) throws IOException, GeneralSecurityException {
        return file.isFile() && size == file.length() && digest.equals(sha256(file));
    }
}
