package org.apwlabs.krypton.crypto;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * .krypto container: MAGIC | ver | ops | mem | salt(16) | iv(12) | AES-256-GCM(payload).
 * Key = Argon2id(passphrase, salt). The whole header is authenticated as AAD.
 * Not tied to a device key, so the file can be restored on another phone with the passphrase.
 */
public final class KryptoFile {
    public static final int MAGIC = 0x4B525950; // "KRYP"
    public static final byte VERSION = 1;
    public static final int MAX_BYTES = 64 << 20;
    private static final int HEADER = 4 + 1 + 4 + 4 + 16, IV = 12, TAG = 16;
    private static final SecureRandom RANDOM = new SecureRandom();

    public static byte[] seal(byte[] pass, byte[] payload) throws GeneralSecurityException {
        byte[] salt = new byte[16], iv = new byte[IV];
        RANDOM.nextBytes(salt);
        RANDOM.nextBytes(iv);
        byte[] header = header(VaultKeys.OPS, VaultKeys.MEM, salt);
        byte[] key = Argon2.derive(pass, salt, VaultKeys.OPS, VaultKeys.MEM);
        if (key == null) throw new GeneralSecurityException("Key derivation failed");
        try {
            Cipher c = Cipher.getInstance(VaultKeys.GCM);
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG * 8, iv));
            c.updateAAD(header);
            byte[] ct = c.doFinal(payload);
            return ByteBuffer.allocate(HEADER + IV + ct.length).put(header).put(iv).put(ct).array();
        } finally {
            Arrays.fill(key, (byte) 0);
        }
    }

    /** AEADBadTagException = wrong passphrase or tampered file; IllegalArgumentException = not a .krypto file. */
    public static byte[] open(byte[] pass, byte[] file) throws GeneralSecurityException {
        if (file.length < HEADER + IV + TAG) throw new IllegalArgumentException("Not a Krypton file");
        ByteBuffer in = ByteBuffer.wrap(file);
        if (in.getInt() != MAGIC || in.get() != VERSION) throw new IllegalArgumentException("Not a Krypton file");
        int ops = in.getInt(), mem = in.getInt();
        if (ops != VaultKeys.OPS || mem != VaultKeys.MEM) throw new IllegalArgumentException("Unsupported file settings");
        byte[] salt = new byte[16];
        in.get(salt);
        byte[] header = Arrays.copyOf(file, HEADER);
        byte[] key = Argon2.derive(pass, salt, ops, mem);
        if (key == null) throw new GeneralSecurityException("Key derivation failed");
        try {
            Cipher c = Cipher.getInstance(VaultKeys.GCM);
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG * 8, file, HEADER, IV));
            c.updateAAD(header);
            return c.doFinal(file, HEADER + IV, file.length - HEADER - IV);
        } finally {
            Arrays.fill(key, (byte) 0);
        }
    }

    private static byte[] header(int ops, int mem, byte[] salt) {
        return ByteBuffer.allocate(HEADER).putInt(MAGIC).put(VERSION).putInt(ops).putInt(mem).put(salt).array();
    }
}
