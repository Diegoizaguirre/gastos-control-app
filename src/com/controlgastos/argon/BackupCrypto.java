package com.controlgastos.argon;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Authenticated encryption for backup files using PBKDF2-HMAC-SHA256 (100,000 iterations)
 * + AES-256-GCM (12-byte random nonce, 128-bit authentication tag).
 * Compatible with Android API 21+ and standard JVM without external dependencies.
 */
public final class BackupCrypto {

    public static final int CRYPTO_VERSION = 1;
    public static final int PBKDF2_ITERATIONS = 100000;
    public static final int SALT_BYTES = 16;
    public static final int IV_BYTES = 12;
    public static final int KEY_BYTES = 32; // 256 bits
    public static final int GCM_TAG_BITS = 128;

    public static final class EncryptedPayload {
        public final int version;
        public final int iterations;
        public final byte[] salt;
        public final byte[] iv;
        public final byte[] ciphertext;

        public EncryptedPayload(int version, int iterations, byte[] salt, byte[] iv, byte[] ciphertext) {
            this.version = version;
            this.iterations = iterations;
            this.salt = salt;
            this.iv = iv;
            this.ciphertext = ciphertext;
        }
    }

    private BackupCrypto() {}

    public static EncryptedPayload encrypt(String plaintextJson, char[] password) throws GeneralSecurityException {
        if (plaintextJson == null) throw new IllegalArgumentException("Contenido vacío.");
        if (password == null || password.length < 4) {
            throw new IllegalArgumentException("La contraseña debe tener al menos 4 caracteres.");
        }

        SecureRandom rng = new SecureRandom();
        byte[] salt = new byte[SALT_BYTES];
        byte[] iv = new byte[IV_BYTES];
        rng.nextBytes(salt);
        rng.nextBytes(iv);

        byte[] keyBytes = deriveKeyPbkdf2HmacSha256(password, salt, PBKDF2_ITERATIONS, KEY_BYTES);
        try {
            SecretKeySpec keySpec = new SecretKeySpec(keyBytes, "AES");
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            GCMParameterSpec gcmSpec = new GCMParameterSpec(GCM_TAG_BITS, iv);
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, gcmSpec);
            byte[] cipherBytes = cipher.doFinal(plaintextJson.getBytes(StandardCharsets.UTF_8));
            return new EncryptedPayload(CRYPTO_VERSION, PBKDF2_ITERATIONS, salt, iv, cipherBytes);
        } finally {
            wipe(keyBytes);
        }
    }

    public static String decrypt(EncryptedPayload payload, char[] password) throws GeneralSecurityException {
        if (payload == null || payload.salt == null || payload.iv == null || payload.ciphertext == null) {
            throw new GeneralSecurityException("Formato de respaldo cifrado inválido.");
        }
        if (password == null || password.length == 0) {
            throw new GeneralSecurityException("Se requiere contraseña para descifrar este respaldo.");
        }
        if (payload.iterations < 10000 || payload.iterations > 1000000) {
            throw new GeneralSecurityException("Parámetros KDF fuera de rango seguro.");
        }

        byte[] keyBytes = deriveKeyPbkdf2HmacSha256(password, payload.salt, payload.iterations, KEY_BYTES);
        try {
            SecretKeySpec keySpec = new SecretKeySpec(keyBytes, "AES");
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            GCMParameterSpec gcmSpec = new GCMParameterSpec(GCM_TAG_BITS, payload.iv);
            cipher.init(Cipher.DECRYPT_MODE, keySpec, gcmSpec);
            byte[] plainBytes = cipher.doFinal(payload.ciphertext);
            return new String(plainBytes, StandardCharsets.UTF_8);
        } finally {
            wipe(keyBytes);
        }
    }

    /**
     * RFC 2898 PBKDF2-HMAC-SHA256 using standard javax.crypto.Mac("HmacSHA256")
     * so it works identically on Android API 21..35 (even before API 26 SecretKeyFactory) and Desktop JVM.
     */
    public static byte[] deriveKeyPbkdf2HmacSha256(char[] password, byte[] salt, int iterations, int dkLen)
            throws GeneralSecurityException {
        byte[] pwdBytes = new String(password).getBytes(StandardCharsets.UTF_8);
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(pwdBytes, "HmacSHA256"));

            int hLen = mac.getMacLength();
            int blocks = (dkLen + hLen - 1) / hLen;
            byte[] derived = new byte[dkLen];
            byte[] blockIndex = new byte[4];

            for (int b = 1; b <= blocks; b++) {
                blockIndex[0] = (byte) (b >>> 24);
                blockIndex[1] = (byte) (b >>> 16);
                blockIndex[2] = (byte) (b >>> 8);
                blockIndex[3] = (byte) b;

                mac.update(salt);
                byte[] u = mac.doFinal(blockIndex);
                byte[] t = u.clone();

                for (int i = 1; i < iterations; i++) {
                    u = mac.doFinal(u);
                    for (int j = 0; j < hLen; j++) {
                        t[j] ^= u[j];
                    }
                }

                int offset = (b - 1) * hLen;
                int copyLen = Math.min(hLen, dkLen - offset);
                System.arraycopy(t, 0, derived, offset, copyLen);
            }
            return derived;
        } finally {
            wipe(pwdBytes);
        }
    }

    public static String toBase64(byte[] data) {
        // Pure RFC 4648 Base64 (no Android framework dependency so unit tests run directly on JVM)
        final char[] table = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();
        StringBuilder sb = new StringBuilder(((data.length + 2) / 3) * 4);
        int i = 0;
        while (i < data.length) {
            int b0 = data[i++] & 0xFF;
            int b1 = (i < data.length) ? (data[i++] & 0xFF) : -1;
            int b2 = (i < data.length) ? (data[i++] & 0xFF) : -1;

            sb.append(table[b0 >>> 2]);
            if (b1 < 0) {
                sb.append(table[(b0 & 0x03) << 4]);
                sb.append("==");
            } else if (b2 < 0) {
                sb.append(table[((b0 & 0x03) << 4) | (b1 >>> 4)]);
                sb.append(table[(b1 & 0x0F) << 2]);
                sb.append('=');
            } else {
                sb.append(table[((b0 & 0x03) << 4) | (b1 >>> 4)]);
                sb.append(table[((b1 & 0x0F) << 2) | (b2 >>> 6)]);
                sb.append(table[b2 & 0x3F]);
            }
        }
        return sb.toString();
    }

    public static byte[] fromBase64(String b64) throws GeneralSecurityException {
        if (b64 == null) throw new GeneralSecurityException("Base64 nulo.");
        String clean = b64.replaceAll("\\s+", "");
        if (clean.length() % 4 != 0) {
            throw new GeneralSecurityException("Longitud Base64 inválida.");
        }
        int pad = 0;
        if (clean.endsWith("==")) pad = 2;
        else if (clean.endsWith("=")) pad = 1;

        int outLen = (clean.length() / 4) * 3 - pad;
        byte[] out = new byte[outLen];
        int outIdx = 0;

        for (int i = 0; i < clean.length(); i += 4) {
            int c0 = b64Val(clean.charAt(i));
            int c1 = b64Val(clean.charAt(i + 1));
            int c2 = clean.charAt(i + 2) == '=' ? 0 : b64Val(clean.charAt(i + 2));
            int c3 = clean.charAt(i + 3) == '=' ? 0 : b64Val(clean.charAt(i + 3));
            if (c0 < 0 || c1 < 0 || c2 < 0 || c3 < 0) {
                throw new GeneralSecurityException("Carácter Base64 inválido.");
            }
            int triple = (c0 << 18) | (c1 << 12) | (c2 << 6) | c3;
            if (outIdx < outLen) out[outIdx++] = (byte) ((triple >>> 16) & 0xFF);
            if (outIdx < outLen) out[outIdx++] = (byte) ((triple >>> 8) & 0xFF);
            if (outIdx < outLen) out[outIdx++] = (byte) (triple & 0xFF);
        }
        return out;
    }

    private static int b64Val(char c) {
        if (c >= 'A' && c <= 'Z') return c - 'A';
        if (c >= 'a' && c <= 'z') return c - 'a' + 26;
        if (c >= '0' && c <= '9') return c - '0' + 52;
        if (c == '+') return 62;
        if (c == '/') return 63;
        return -1;
    }

    private static void wipe(byte[] arr) {
        if (arr != null) {
            for (int i = 0; i < arr.length; i++) arr[i] = 0;
        }
    }
}
