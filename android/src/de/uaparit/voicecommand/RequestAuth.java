/*
 * Login of the watch app without sending the key: first the service proves that it
 * knows it (POST HELLO_PATH), then the watch app signs every request with a one-time
 * id (HMAC-SHA256). Counterpart: watch-app/src/pkjs/hmac.js.
 */

package de.uaparit.voicecommand;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public final class RequestAuth {
    public static final String HELLO_PATH = CommandProcessor.PATH + "/hello";
    /** This many characters of the key are sent by the watch app for troubleshooting (like the display in the service). */
    public static final int KEY_PREFIX = 3;
    private static final String SCHEME = "VoiceCommand";
    private static final int NONCE_BYTES = 16;
    private static final int MAX_NONCE_CHARS = 64;
    private static final int MAX_OPEN = 32;
    private static final long NONCE_VALID_MS = 10_000;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final Supplier<String> key;
    private final Supplier<Long> clock;
    private final Map<String, Long> open = new LinkedHashMap<>();

    public RequestAuth(Supplier<String> key, Supplier<Long> clock) {
        this.key = key;
        this.clock = clock;
    }

    public String hello(String clientNonce) {
        String k = key.get();
        if (k.isEmpty() || !clientNonce.matches("[0-9a-f]{1," + MAX_NONCE_CHARS + "}")) {
            return null;
        }
        String nonce = newNonce();
        synchronized (open) {
            removeExpired();
            if (open.size() >= MAX_OPEN) {
                Iterator<String> oldest = open.keySet().iterator();
                oldest.next();
                oldest.remove();
            }
            open.put(nonce, clock.get() + NONCE_VALID_MS);
        }
        return nonce + "\n" + proof(k, clientNonce, nonce);
    }

    public boolean verify(String header, String path, byte[] body) {
        String k = key.get();
        String[] parts = header.split(" ");
        if (k.isEmpty() || parts.length != 3 || !parts[0].equals(SCHEME) || !take(parts[1])) {
            return false;
        }
        return MessageDigest.isEqual(parts[2].getBytes(StandardCharsets.UTF_8),
                signature(k, parts[1], path, body).getBytes(StandardCharsets.UTF_8));
    }

    private boolean take(String nonce) {
        synchronized (open) {
            removeExpired();
            return open.remove(nonce) != null;
        }
    }

    private void removeExpired() {
        long now = clock.get();
        open.values().removeIf(expires -> expires < now);
    }

    public static String newNonce() {
        byte[] bytes = new byte[NONCE_BYTES];
        RANDOM.nextBytes(bytes);
        return hex(bytes);
    }

    public static String proof(String key, String clientNonce, String nonce) {
        return hmac(key, ("server|" + clientNonce + "|" + nonce).getBytes(StandardCharsets.UTF_8));
    }

    public static String signature(String key, String nonce, String path, byte[] body) {
        ByteArrayOutputStream message = new ByteArrayOutputStream();
        byte[] head = ("client|" + nonce + "|" + path + "|").getBytes(StandardCharsets.UTF_8);
        message.write(head, 0, head.length);
        message.write(body, 0, body.length);
        return hmac(key, message.toByteArray());
    }

    public static String header(String key, String nonce, String path, byte[] body) {
        return SCHEME + " " + nonce + " " + signature(key, nonce, path, body);
    }

    static String hmac(String key, byte[] message) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return hex(mac.doFinal(message));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}
