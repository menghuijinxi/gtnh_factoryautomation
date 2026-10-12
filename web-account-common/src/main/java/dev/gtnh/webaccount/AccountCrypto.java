package dev.gtnh.webaccount;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.Base64;
import java.util.Locale;

import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** RFC 5802/7677 SCRAM-SHA-256, with a world-specific password derivation before SCRAM. */
public final class AccountCrypto {

    public static final int WORLD_ITERATIONS = 100000;
    public static final int ACCOUNT_ITERATIONS = 600000;
    public static final String PROTOCOL = "world-scram-sha256-v1";
    private static final SecureRandom RANDOM = new SecureRandom();

    private AccountCrypto() {}

    public static String random() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return base64(bytes);
    }

    public static String username(String value) {
        String name = value.trim()
            .toLowerCase(Locale.ROOT);
        if (!name.matches("[a-z0-9_.-]{3,32}")) throw new IllegalArgumentException("invalid_username");
        return name;
    }

    public static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    public static String base64(byte[] bytes) {
        return Base64.getEncoder()
            .encodeToString(bytes);
    }

    public static byte[] decode(String value) {
        byte[] decoded = Base64.getDecoder()
            .decode(value);
        if (decoded.length != 32 || !base64(decoded).equals(value)) throw new IllegalArgumentException("invalid_key");
        return decoded;
    }

    public static byte[] hash(byte[] value) throws Exception {
        return MessageDigest.getInstance("SHA-256")
            .digest(value);
    }

    public static byte[] hmac(byte[] key, String value) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return mac.doFinal(bytes(value));
    }

    public static byte[] derive(char[] password, String salt, int iterations) throws Exception {
        if (iterations < 4096 || iterations > 1000000) throw new IllegalArgumentException("invalid_iterations");
        PBEKeySpec spec = new PBEKeySpec(password, decode(salt), iterations, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec)
                .getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    public static char[] credential(char[] password, String worldSalt) throws Exception {
        String normalized = Normalizer.normalize(new String(password), Normalizer.Form.NFKC);
        if (normalized.length() < 8 || normalized.length() > 128
            || normalized.codePoints()
                .anyMatch(c -> c < 32 || c == 127 || (c >= 0xD800 && c <= 0xDFFF)))
            throw new IllegalArgumentException("invalid_password");
        char[] chars = normalized.toCharArray();
        byte[] result;
        try {
            result = derive(chars, worldSalt, WORLD_ITERATIONS);
        } finally {
            Arrays.fill(chars, '\0');
        }
        try {
            return base64(result).toCharArray();
        } finally {
            Arrays.fill(result, (byte) 0);
        }
    }

    public static final class Keys {

        public final byte[] clientKey;
        public final byte[] storedKey;
        public final byte[] serverKey;

        private Keys(byte[] salted) throws Exception {
            clientKey = hmac(salted, "Client Key");
            storedKey = hash(clientKey);
            serverKey = hmac(salted, "Server Key");
        }

        public void clear() {
            Arrays.fill(clientKey, (byte) 0);
            Arrays.fill(storedKey, (byte) 0);
            Arrays.fill(serverKey, (byte) 0);
        }
    }

    public static Keys keys(char[] password, String worldSalt, String accountSalt, int iterations) throws Exception {
        char[] credential = credential(password, worldSalt);
        byte[] salted = null;
        try {
            salted = derive(credential, accountSalt, iterations);
            return new Keys(salted);
        } finally {
            Arrays.fill(credential, '\0');
            if (salted != null) Arrays.fill(salted, (byte) 0);
        }
    }

    public static Keys scramKeys(byte[] saltedPassword) throws Exception {
        if (saltedPassword.length != 32) throw new IllegalArgumentException("invalid_key");
        return new Keys(saltedPassword);
    }

    public static String first(String username, String nonce) {
        if (nonce == null || !nonce.matches("[A-Za-z0-9+/=_-]{20,100}"))
            throw new IllegalArgumentException("invalid_nonce");
        return "n=" + username(username) + ",r=" + nonce;
    }

    public static String serverFirst(String first, String salt, int iterations) {
        String[] fields = first.split(",", -1);
        if (fields.length != 2 || !fields[0].startsWith("n=")
            || !fields[1].startsWith("r=")
            || !first.equals(first(fields[0].substring(2), fields[1].substring(2))))
            throw new IllegalArgumentException("invalid_scram");
        decode(salt);
        return fields[1] + random() + ",s=" + salt + ",i=" + iterations;
    }

    public static String finalMessage(String serverFirst) {
        return "c=biws," + serverFirst.split(",", 2)[0];
    }

    public static String authMessage(String first, String serverFirst) {
        return first + "," + serverFirst + "," + finalMessage(serverFirst);
    }

    public static String proof(Keys keys, String first, String serverFirst) throws Exception {
        byte[] signature = hmac(keys.storedKey, authMessage(first, serverFirst));
        for (int i = 0; i < 32; i++) signature[i] ^= keys.clientKey[i];
        return base64(signature);
    }

    public static boolean verify(byte[] storedKey, String first, String serverFirst, String proof) throws Exception {
        byte[] clientKey = decode(proof);
        byte[] signature = hmac(storedKey, authMessage(first, serverFirst));
        for (int i = 0; i < 32; i++) clientKey[i] ^= signature[i];
        boolean result = MessageDigest.isEqual(hash(clientKey), storedKey);
        Arrays.fill(clientKey, (byte) 0);
        return result;
    }

    public static String serverProof(byte[] serverKey, String first, String serverFirst) throws Exception {
        return base64(hmac(serverKey, authMessage(first, serverFirst)));
    }
}
