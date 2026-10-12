package dev.gtnh.portprobe.cert;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.Arrays;
import java.util.Base64;

import com.google.gson.JsonObject;

/** RSA/JWS and a single DNS-name PKCS#10 CSR, using only standard JCA cryptography. */
final class CertificateKeys {

    static void atomicWrite(Path file, byte[] bytes) throws IOException {
        Files.createDirectories(file.getParent());
        privateMode(file.getParent(), true);
        Path temporary = Files.createTempFile(file.getParent(), ".acme-", ".tmp");
        try {
            privateMode(temporary, false);
            Files.write(temporary, bytes);
            // Do not silently fall back to a non-atomic replacement of private keys or a keystore.
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static void privateMode(Path path, boolean directory) throws IOException {
        if (Files.getFileStore(path)
            .supportsFileAttributeView("posix"))
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString(directory ? "rwx------" : "rw-------"));
    }

    static KeyPair persistent(Path file) throws Exception {
        if (!Files.exists(file)) {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair pair = generator.generateKeyPair();
            atomicWrite(
                file,
                pair.getPrivate()
                    .getEncoded());
            return pair;
        }
        RSAPrivateCrtKey key = (RSAPrivateCrtKey) KeyFactory.getInstance("RSA")
            .generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(file)));
        return new KeyPair(
            KeyFactory.getInstance("RSA")
                .generatePublic(new RSAPublicKeySpec(key.getModulus(), key.getPublicExponent())),
            key);
    }

    static String base64(byte[] bytes) {
        return Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(bytes);
    }

    static byte[] unsigned(java.math.BigInteger value) {
        byte[] bytes = value.toByteArray();
        return bytes[0] == 0 ? Arrays.copyOfRange(bytes, 1, bytes.length) : bytes;
    }

    static JsonObject jwk(KeyPair pair) {
        RSAPublicKey key = (RSAPublicKey) pair.getPublic();
        JsonObject object = new JsonObject();
        // RFC 7638 requires this lexicographic member order for the thumbprint.
        object.addProperty("e", base64(unsigned(key.getPublicExponent())));
        object.addProperty("kty", "RSA");
        object.addProperty("n", base64(unsigned(key.getModulus())));
        return object;
    }

    static byte[] sign(KeyPair pair, byte[] bytes) throws Exception {
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(pair.getPrivate());
        signature.update(bytes);
        return signature.sign();
    }

    static byte[] hash(byte[] bytes) throws Exception {
        return MessageDigest.getInstance("SHA-256")
            .digest(bytes);
    }

    static byte[] csr(KeyPair pair, String domain) throws Exception {
        byte[] subject = der(
            0x30,
            der(0x31, der(0x30, der(6, new byte[] { 0x55, 4, 3 }), der(12, domain.getBytes(StandardCharsets.UTF_8)))));
        byte[] san = der(
            0x30,
            der(
                0x30,
                der(6, new byte[] { 0x55, 0x1d, 0x11 }),
                der(4, der(0x30, der(0x82, domain.getBytes(StandardCharsets.US_ASCII))))));
        byte[] attributes = der(
            0xa0,
            der(
                0x30,
                der(6, new byte[] { 0x2a, (byte) 0x86, 0x48, (byte) 0x86, (byte) 0xf7, 0x0d, 1, 9, 0x0e }),
                der(0x31, san)));
        byte[] info = der(
            0x30,
            der(2, new byte[] { 0 }),
            subject,
            pair.getPublic()
                .getEncoded(),
            attributes);
        byte[] algorithm = der(
            0x30,
            der(6, new byte[] { 0x2a, (byte) 0x86, 0x48, (byte) 0x86, (byte) 0xf7, 0x0d, 1, 1, 0x0b }),
            der(5, new byte[0]));
        return der(0x30, info, algorithm, der(3, new byte[] { 0 }, sign(pair, info)));
    }

    static byte[] der(int tag, byte[]... parts) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        int length = 0;
        for (byte[] part : parts) length += part.length;
        output.write(tag);
        if (length < 128) output.write(length);
        else {
            int size = length > 65535 ? 3 : length > 255 ? 2 : 1;
            output.write(0x80 | size);
            for (int shift = (size - 1) * 8; shift >= 0; shift -= 8) output.write(length >> shift);
        }
        for (byte[] part : parts) output.write(part, 0, part.length);
        return output.toByteArray();
    }

    /** Read a small definite-length DER value; used only for the standard X.509 AKI extension. */
    static byte[] value(byte[] der, int[] offset, int expectedTag) throws IOException {
        if (offset[0] >= der.length || (der[offset[0]++] & 255) != expectedTag)
            throw new IOException("invalid_der_tag");
        if (offset[0] >= der.length) throw new IOException("invalid_der_length");
        int length = der[offset[0]++] & 255;
        if ((length & 128) != 0) {
            int count = length & 127;
            if (count < 1 || count > 3 || offset[0] + count > der.length) throw new IOException("invalid_der_length");
            length = 0;
            for (int i = 0; i < count; i++) length = (length << 8) | (der[offset[0]++] & 255);
        }
        if (length > der.length - offset[0]) throw new IOException("invalid_der_length");
        byte[] result = Arrays.copyOfRange(der, offset[0], offset[0] + length);
        offset[0] += length;
        return result;
    }

    private CertificateKeys() {}
}
