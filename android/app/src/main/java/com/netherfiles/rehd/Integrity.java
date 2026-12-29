package com.netherfiles.rehd;

import android.app.Activity;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Build;
import android.util.Base64;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Beta 1.0 anti-modification, end to end.
 *
 * At packaging time tools/make-integrity.py hashes every APK entry
 * (dex, native libs, assets, manifest, resources) except META-INF and
 * the integrity file itself, and signs that manifest with the original
 * signing key. Here we verify, before any UI/game code runs:
 *   1. the APK signing certificate is the original one;
 *   2. the signed manifest signature is valid (embedded public key);
 *   3. every entry present matches its signed hash, and no entry is
 *      missing or added.
 * Any mismatch shows the tamper image fullscreen and blocks.
 */
public final class Integrity {
    private static final String CERT_SHA256 =
            "3c19c7c8254df9425c181c8280d00873a121bd22811cbc4b29c71034e69ff0fa";
    private static final String PUBLIC_KEY_B64 =
            "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAzrgLuO07CSoL+gO9RfMXaRbxC5H9ZBekDGknYVX1hYw3fqP9m4yu/LbtsnI/iRNR2eWUEsR0qA4EIZGpX9CJFaPUXajS9zSr/sMESxOM96qSsndILkQVwp2Z9zL28IBZ8hBQZLvYlcZ9W3+58jxqdd/obct065VUlVIt8V6uhfIU/3zVDTJ4t1XfbSOfQUzbRwPbAWyvm/xkR02YFf2UajQoSkvXMmAqcN3ska4Mqos25VWgekkYiMDTgZDL+rhoJXJ10cAoRB2aUrOQrnLR8zh1ye7i+boaadDBQokeO54GthK6L2OoVK5FGOTyIWPtTiwyiLu8yxngaS4xR+m63QIDAQAB";
    private static final String ENTRY = "assets/integrity.bin";
    private static Boolean cached;

    private Integrity() {}

    public static synchronized boolean ok(Activity activity) {
        if (cached != null) return cached;
        boolean result = false;
        try {
            result = verify(activity);
        } catch (Throwable ignored) {
            result = false;
        }
        cached = result;
        Diag.log("integrity vc44 beta1.0 ok=" + result);
        return result;
    }

    private static boolean verify(Activity activity) throws Exception {
        // 1. Signing certificate must be the original.
        PackageManager pm = activity.getPackageManager();
        PackageInfo info;
        if (Build.VERSION.SDK_INT >= 28) {
            info = pm.getPackageInfo(activity.getPackageName(),
                    PackageManager.GET_SIGNING_CERTIFICATES);
            if (info.signingInfo == null) return false;
            android.content.pm.Signature[] sigs = info.signingInfo.getApkContentsSigners();
            if (sigs == null || sigs.length != 1) return false;
            if (!CERT_SHA256.equals(sha256Hex(sigs[0].toByteArray()))) return false;
        } else {
            info = pm.getPackageInfo(activity.getPackageName(),
                    PackageManager.GET_SIGNATURES);
            if (info.signatures == null || info.signatures.length != 1) return false;
            if (!CERT_SHA256.equals(sha256Hex(info.signatures[0].toByteArray()))) return false;
        }

        String apkPath = activity.getApplicationInfo().sourceDir;
        try (ZipFile zip = new ZipFile(apkPath)) {
            ZipEntry integrityEntry = zip.getEntry(ENTRY);
            if (integrityEntry == null) return false;
            byte[] blob = readAll(zip.getInputStream(integrityEntry));
            // Format: 4-byte BE manifest length | manifest | RSA signature.
            if (blob.length < 5) return false;
            int manifestLen = ((blob[0] & 0xff) << 24) | ((blob[1] & 0xff) << 16)
                    | ((blob[2] & 0xff) << 8) | (blob[3] & 0xff);
            if (manifestLen <= 0 || 4 + manifestLen >= blob.length) return false;
            byte[] manifest = new byte[manifestLen];
            System.arraycopy(blob, 4, manifest, 0, manifestLen);
            byte[] signature = new byte[blob.length - 4 - manifestLen];
            System.arraycopy(blob, 4 + manifestLen, signature, 0, signature.length);

            // 2. Manifest must be signed by the original key.
            PublicKey key = KeyFactory.getInstance("RSA").generatePublic(
                    new X509EncodedKeySpec(Base64.decode(PUBLIC_KEY_B64, Base64.DEFAULT)));
            Signature verifier = Signature.getInstance("SHA256withRSA");
            verifier.initVerify(key);
            verifier.update(manifest);
            if (!verifier.verify(signature)) return false;

            Map<String, String> expected = new HashMap<>();
            String text = new String(manifest, "UTF-8");
            for (String line : text.split("\n")) {
                if (line.isEmpty()) continue;
                int sp = line.indexOf(' ');
                if (sp <= 0) return false;
                expected.put(line.substring(sp + 1), line.substring(0, sp));
            }
            if (expected.isEmpty()) return false;

            // 3. Every entry must match; nothing missing, nothing added.
            java.util.Enumeration<? extends ZipEntry> entries = zip.entries();
            int seen = 0;
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (entry.isDirectory() || name.equals(ENTRY)
                        || name.startsWith("META-INF/")) {
                    continue;
                }
                String want = expected.remove(name);
                if (want == null) return false; // added entry
                String got = sha256Hex(zip.getInputStream(entry));
                if (!want.equals(got)) return false; // modified entry
                seen++;
            }
            return seen > 0 && expected.isEmpty();
        }
    }

    /** Fullscreen tamper image; nothing else runs. */
    public static void showBlocked(Activity activity) {
        try {
            FrameLayout frame = new FrameLayout(activity);
            frame.setBackgroundColor(Color.BLACK);
            ImageView image = new ImageView(activity);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            try (InputStream in = activity.getAssets().open("mansion/tamper.jpg")) {
                image.setImageBitmap(BitmapFactory.decodeStream(in));
            } catch (Throwable ignored) {
            }
            frame.addView(image, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            activity.setContentView(frame);
        } catch (Throwable ignored) {
        }
    }

    private static byte[] readAll(InputStream in) throws Exception {
        try (InputStream input = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = input.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    private static String sha256Hex(byte[] data) throws Exception {
        return hex(MessageDigest.getInstance("SHA-256").digest(data));
    }

    private static String sha256Hex(InputStream in) throws Exception {
        try (InputStream input = in) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[65536];
            int n;
            while ((n = input.read(buf)) > 0) digest.update(buf, 0, n);
            return hex(digest.digest());
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b));
        return sb.toString();
    }
}
