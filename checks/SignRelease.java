package com.resizevalue.hm30;

import java.io.*;
import java.nio.file.Files;
import java.security.*;
import java.util.Base64;
import static java.nio.charset.StandardCharsets.US_ASCII;

public final class SignRelease {
    public static void main(String[] args) throws Exception {
        File dir = new File(args[0]);
        File apk = new File(dir, ReleaseInfo.APK);
        ReleaseInfo release = new ReleaseInfo(Integer.parseInt(args[1]), args[2],
            apk.length(), ReleaseInfo.sha256(apk));
        char[] password = System.getenv("HM30_SIGN").toCharArray();
        KeyStore keys = KeyStore.getInstance("PKCS12");
        try (InputStream in = new FileInputStream(args[3])) { keys.load(in, password); }
        Signature signer = Signature.getInstance("SHA256withRSA");
        signer.initSign((PrivateKey) keys.getKey("viewer", password));
        signer.update(release.body().getBytes(US_ASCII));
        String signature = Base64.getEncoder().encodeToString(signer.sign());
        byte[] data = (release.body() + signature + "\n").getBytes(US_ASCII);
        PublicKey key = keys.getCertificate("viewer").getPublicKey();
        if (!ReleaseInfo.verify(data, key).matches(apk)) throw new IOException("APK mismatch");
        Files.write(new File(dir, ReleaseInfo.MANIFEST).toPath(), data);
        System.out.println("Verified signed manifest for " + release.version + " / " + release.digest);
    }
}
