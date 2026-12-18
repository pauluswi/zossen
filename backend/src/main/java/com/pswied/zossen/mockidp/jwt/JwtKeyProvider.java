package com.pswied.zossen.mockidp.jwt;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.attribute.PosixFilePermission;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

@Component
public class JwtKeyProvider {

    private static final Pattern KEY_ID = Pattern.compile("[A-Za-z0-9_-]{16}");

    private final Path keyDirectory;
    private KeyPair activeKeyPair;
    private String activeKeyId;

    public JwtKeyProvider(@Value("${zossen.security.key-directory:${user.home}/.cache/zossen/keys}") Path keyDirectory)
            throws Exception {
        this.keyDirectory = keyDirectory;
        Files.createDirectories(keyDirectory);
        loadOrCreateKeys();
    }

    public synchronized PrivateKeyWithId getActiveSigningKey() {
        return new PrivateKeyWithId(activeKeyPair.getPrivate(), activeKeyId);
    }

    public synchronized PublicKey getPublicKey(String keyId) {
        if (keyId == null || !KEY_ID.matcher(keyId).matches()) {
            return null;
        }
        Path publicKeyPath = keyDirectory.resolve(keyId + ".pub");
        if (!Files.isRegularFile(publicKeyPath)) {
            return null;
        }
        try {
            byte[] encoded = Files.readAllBytes(publicKeyPath);
            return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(encoded));
        } catch (Exception exception) {
            throw new IllegalStateException("Could not load JWT public key " + keyId, exception);
        }
    }

    public synchronized List<String> getKeyIds() {
        try (var files = Files.list(keyDirectory)) {
            return files.filter(path -> path.getFileName().toString().endsWith(".pub"))
                    .map(path -> path.getFileName().toString().replaceFirst("\\.pub$", ""))
                    .sorted(Comparator.naturalOrder())
                    .toList();
        } catch (IOException exception) {
            throw new IllegalStateException("Could not list JWT public keys", exception);
        }
    }

    public synchronized String rotate() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair newKeyPair = generator.generateKeyPair();
            String newKeyId = createKeyId(newKeyPair.getPublic());
            saveKeyPair(newKeyId, newKeyPair);
            Path activeMarker = keyDirectory.resolve("active");
            Path temporaryMarker = Files.createTempFile(keyDirectory, "active-", ".tmp");
            try {
                Files.writeString(temporaryMarker, newKeyId);
                try {
                    Files.move(temporaryMarker, activeMarker, StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException exception) {
                    Files.move(temporaryMarker, activeMarker, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temporaryMarker);
            }
            activeKeyPair = newKeyPair;
            activeKeyId = newKeyId;
            return newKeyId;
        } catch (Exception exception) {
            throw new IllegalStateException("Could not rotate JWT signing key", exception);
        }
    }

    public synchronized List<JsonWebKey> getPublicJwks() {
        List<JsonWebKey> result = new ArrayList<>();
        for (String keyId : getKeyIds()) {
            PublicKey publicKey = getPublicKey(keyId);
            if (publicKey instanceof RSAPublicKey rsaPublicKey) {
                result.add(new JsonWebKey(keyId, "RSA", "sig", "RS256",
                        Base64.getUrlEncoder().withoutPadding().encodeToString(unsigned(rsaPublicKey.getModulus().toByteArray())),
                        Base64.getUrlEncoder().withoutPadding().encodeToString(unsigned(rsaPublicKey.getPublicExponent().toByteArray()))));
            }
        }
        return result;
    }

    private void loadOrCreateKeys() throws Exception {
        Path activeFile = keyDirectory.resolve("active");
        if (Files.isRegularFile(activeFile)) {
            String keyId = Files.readString(activeFile).trim();
            if (!KEY_ID.matcher(keyId).matches()) {
                throw new IllegalStateException("Active JWT key identifier is invalid");
            }
            Path privateKeyPath = keyDirectory.resolve(keyId + ".pk8");
            Path publicKeyPath = keyDirectory.resolve(keyId + ".pub");
            if (!Files.isRegularFile(privateKeyPath) || !Files.isRegularFile(publicKeyPath)) {
                throw new IllegalStateException("Active JWT key pair is incomplete");
            }
            KeyFactory factory = KeyFactory.getInstance("RSA");
            activeKeyPair = new KeyPair(
                    factory.generatePublic(new X509EncodedKeySpec(Files.readAllBytes(publicKeyPath))),
                    factory.generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(privateKeyPath))));
            activeKeyId = keyId;
            return;
        }
        rotate();
    }

    private void saveKeyPair(String keyId, KeyPair keyPair) throws Exception {
        Path privateKeyPath = keyDirectory.resolve(keyId + ".pk8");
        Path publicKeyPath = keyDirectory.resolve(keyId + ".pub");
        Files.write(privateKeyPath, keyPair.getPrivate().getEncoded());
        Files.write(publicKeyPath, keyPair.getPublic().getEncoded());
        try {
            Files.setPosixFilePermissions(privateKeyPath, Set.of(
                    PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
        } catch (UnsupportedOperationException ignored) {
            // The local filesystem may not support POSIX permissions.
        }
    }

    private static String createKeyId(PublicKey publicKey) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(publicKey.getEncoded());
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest).substring(0, 16);
    }

    private static byte[] unsigned(byte[] value) {
        if (value.length > 1 && value[0] == 0) {
            return java.util.Arrays.copyOfRange(value, 1, value.length);
        }
        return value;
    }

    public record PrivateKeyWithId(java.security.PrivateKey privateKey, String keyId) {
    }

    public record JsonWebKey(String kid, String kty, String use, String alg, String n, String e) {
    }
}
