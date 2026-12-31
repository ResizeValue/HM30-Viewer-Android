package com.resizevalue.hm30;

import java.io.File;
import java.nio.file.Files;
import java.security.*;
import java.util.Base64;
import static java.nio.charset.StandardCharsets.US_ASCII;

public final class UpdateCheck {
    private static void reject(byte[] data, PublicKey key) throws Exception {
        try {
            ReleaseInfo.verify(data, key);
            throw new AssertionError("Accepted an invalid manifest");
        } catch (GeneralSecurityException | IllegalArgumentException expected) {}
    }

    public static void main(String[] args) throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        KeyPair pair = gen.generateKeyPair();
        File file = File.createTempFile("viewer-check", ".apk");
        try {
            Files.write(file.toPath(), new byte[]{3, 1, 4, 1});
            ReleaseInfo original = new ReleaseInfo(3, "1.2.0", 4, ReleaseInfo.sha256(file));
            Signature signer = Signature.getInstance("SHA256withRSA");
            signer.initSign(pair.getPrivate());
            signer.update(original.body().getBytes(US_ASCII));
            String raw = original.body() + Base64.getEncoder().encodeToString(signer.sign()) + "\n";
            byte[] record = raw.getBytes(US_ASCII);
            ReleaseInfo verified = ReleaseInfo.verify(record, pair.getPublic());
            assert verified.code == 3 && verified.version.equals("1.2.0") && verified.matches(file);
            reject(record, gen.generateKeyPair().getPublic());
            reject(raw.replace("1.2.0", "1.3.0").getBytes(US_ASCII), pair.getPublic());
            reject(raw.replace("hm30", "other").getBytes(US_ASCII), pair.getPublic());
            reject(raw.replace("1.2.0", "../apk").getBytes(US_ASCII), pair.getPublic());
            reject(raw.replace("\n4\n", "\n2147483647\n").getBytes(US_ASCII), pair.getPublic());
            reject((raw + "more").getBytes(US_ASCII), pair.getPublic());
            reject(new byte[4097], pair.getPublic());
            Files.write(file.toPath(), new byte[]{1, 2, 3, 4});
            assert !verified.matches(file);
            Files.write(file.toPath(), new byte[]{1, 2});
            assert !verified.matches(file);
            System.out.println("Signed release, wrong key, manifest tampering, path, size and APK checks passed");
        } finally {
            Files.deleteIfExists(file.toPath());
        }
    }
}
