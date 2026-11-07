/*
 * HTTP server on 127.0.0.1 only, for the Pebble app: POST with text, text response.
 * Up to 8 connections at once, each with fixed limits for header, body and time.
 * Answers the hello itself (RequestAuth), everything else only with a valid signature.
 * Sets language (I18n) and watch app options (RequestOptions) per request.
 */

package de.uaparit.voicecommand;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.Semaphore;
import java.util.function.Consumer;

public final class LocalHttpServer {

    public interface Handler {
        Response handle(String path, String body);
    }

    public static final class Response {
        final int status;
        final String text;

        public Response(int status, String text) {
            this.status = status;
            this.text = text;
        }
    }

    // From 32768 on Android assigns ports for outgoing connections
    public static final int MIN_PORT = 1024;
    public static final int MAX_PORT = 32767;
    private static final int MAX_HEADER_BYTES = 8192;
    private static final int MAX_BODY_BYTES = 4096;
    private static final int READ_TIMEOUT_MS = 5000;
    private static final int MAX_CLIENTS = 8;
    private static final InetAddress LOOPBACK_V4;

    static {
        try {
            LOOPBACK_V4 = InetAddress.getByAddress(new byte[] {127, 0, 0, 1});
        } catch (java.net.UnknownHostException e) {
            throw new AssertionError(e);
        }
    }

    private final Handler handler;
    private final RequestAuth auth;
    private final Consumer<String> onHello;
    private final Semaphore clients = new Semaphore(MAX_CLIENTS);
    private ServerSocket socket;

    public LocalHttpServer(Handler handler, RequestAuth auth) {
        this(handler, auth, prefix -> { });
    }

    /**
     * onHello: after every answered hello, even if no command follows. Gets the start of the
     * watch app's key ("" without a key), null if the hello has no key line.
     */
    public LocalHttpServer(Handler handler, RequestAuth auth, Consumer<String> onHello) {
        this.handler = handler;
        this.auth = auth;
        this.onHello = onHello;
    }

    public static int parsePort(String text) {
        try {
            int p = Integer.parseInt(text.trim());
            return p >= MIN_PORT && p <= MAX_PORT ? p : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Opens the port briefly like start(); false if someone already uses it. Not on the main thread. */
    public static boolean isFree(int port) {
        try (ServerSocket s = new ServerSocket()) {
            s.setReuseAddress(true);
            s.bind(new InetSocketAddress(LOOPBACK_V4, port), 1);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    public synchronized void start(int port) throws IOException {
        stop();
        ServerSocket s = new ServerSocket();
        try {
            s.setReuseAddress(true);
            // IPv4 only: getLoopbackAddress() is ::1 on Android, the Pebble app calls 127.0.0.1
            s.bind(new InetSocketAddress(LOOPBACK_V4, port), 8);
        } catch (IOException e) {
            s.close();
            throw e;
        }
        socket = s;
        daemon(() -> acceptLoop(s), "voicecommand-http").start();
    }

    public synchronized void stop() {
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
            socket = null;
        }
    }

    public synchronized String boundAddress() {
        return socket == null ? "" : socket.getInetAddress().toString();
    }

    public synchronized boolean isRunning() {
        return socket != null && !socket.isClosed();
    }

    private static Thread daemon(Runnable r, String name) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        return t;
    }

    private void acceptLoop(ServerSocket s) {
        while (!s.isClosed()) {
            try {
                Socket client = s.accept();
                if (clients.tryAcquire()) {
                    daemon(() -> serve(client), "voicecommand-client").start();
                } else {
                    client.close();
                }
            } catch (IOException ignored) {
                // closed by stop(), or a failed accept: the loop condition decides
            }
        }
    }

    private void serve(Socket socket) {
        try (Socket client = socket) {
            write(client.getOutputStream(), answer(client));
        } catch (IOException ignored) {
            // client went away
        } finally {
            clients.release();
        }
    }

    private Response answer(Socket client) throws IOException {
        long deadline = System.currentTimeMillis() + READ_TIMEOUT_MS;
        InputStream in = client.getInputStream();
        String head = readHead(client, in, deadline);
        if (head == null) {
            return new Response(400, "Bad Request");
        }
        String[] lines = head.split("\r\n");
        String[] request = lines[0].split(" ");
        int length = 0;
        String signature = "";
        String language = null;
        String options = null;
        for (int i = 1; i < lines.length; i++) {
            String line = lines[i].toLowerCase(Locale.ROOT);
            if (line.startsWith("content-length:")) {
                length = parseLength(line.substring(15).trim());
            } else if (line.startsWith("authorization:")) {
                signature = lines[i].substring(14).trim();
            } else if (line.startsWith("accept-language:")) {
                language = line.substring(16).trim();
            } else if (line.startsWith(RequestOptions.HEADER + ":")) {
                options = line.substring(RequestOptions.HEADER.length() + 1);
            }
        }
        if (request.length < 2) {
            return new Response(400, "Bad Request");
        }
        if (!request[0].equals("POST")) {
            return new Response(405, "POST only");
        }
        if (length < 0 || length > MAX_BODY_BYTES) {
            return new Response(413, "Too long");
        }
        byte[] body = readBody(client, in, length, deadline);
        if (body == null) {
            return new Response(400, "Incomplete");
        }
        if (request[1].equals(RequestAuth.HELLO_PATH)) {
            // "id" or "id\nkey start"
            String[] parts = new String(body, StandardCharsets.UTF_8).split("\n", 2);
            String hello = auth.hello(parts[0].trim());
            if (hello == null) {
                return new Response(400, "Bad Request");
            }
            onHello.accept(parts.length < 2 ? null : keyPrefix(parts[1].trim()));
            return new Response(200, hello);
        }
        if (!auth.verify(signature, request[1], body)) {
            return new Response(401, "Wrong key");
        }
        I18n.setRequest(language);
        RequestOptions.set(RequestOptions.parse(options));
        try {
            return handler.handle(request[1], new String(body, StandardCharsets.UTF_8).trim());
        } catch (RuntimeException e) {
            return new Response(500, "Internal error");
        } finally {
            I18n.setRequest(null);
            RequestOptions.set(null);
        }
    }

    static String keyPrefix(String text) {
        return text.matches("[a-z0-9]{0," + RequestAuth.KEY_PREFIX + "}") ? text : null;
    }

    private static int parseLength(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    // Total time per request, not per byte
    private static void limit(Socket client, long deadline) throws IOException {
        long left = deadline - System.currentTimeMillis();
        if (left <= 0) {
            throw new SocketTimeoutException();
        }
        client.setSoTimeout((int) left);
    }

    private static String readHead(Socket client, InputStream in, long deadline) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        int matched = 0;  // Progress in "\r\n\r\n"
        while (buf.size() < MAX_HEADER_BYTES) {
            limit(client, deadline);
            int b = in.read();
            if (b < 0) {
                return null;
            }
            buf.write(b);
            matched = (b == (matched % 2 == 0 ? '\r' : '\n')) ? matched + 1 : (b == '\r' ? 1 : 0);
            if (matched == 4) {
                String head = buf.toString("ISO-8859-1");
                return head.substring(0, head.length() - 4);
            }
        }
        return null;
    }

    /** InputStream.readAllBytes only exists from Android 13. */
    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[1024];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static byte[] readBody(Socket client, InputStream in, int length, long deadline) throws IOException {
        byte[] body = new byte[length];
        int pos = 0;
        while (pos < length) {
            limit(client, deadline);
            int n = in.read(body, pos, length - pos);
            if (n < 0) {
                return null;
            }
            pos += n;
        }
        return body;
    }

    private static void write(OutputStream out, Response r) throws IOException {
        byte[] body = r.text.getBytes(StandardCharsets.UTF_8);
        String head = "HTTP/1.1 " + r.status + " " + reason(r.status) + "\r\n"
                + "Content-Type: text/plain; charset=utf-8\r\n"
                + "Content-Length: " + body.length + "\r\n"
                + "Connection: close\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.ISO_8859_1));
        out.write(body);
        out.flush();
    }

    private static String reason(int status) {
        switch (status) {
            case 200: return "OK";
            case 202: return "Accepted";
            case 400: return "Bad Request";
            case 401: return "Unauthorized";
            case 404: return "Not Found";
            case 405: return "Method Not Allowed";
            case 413: return "Payload Too Large";
            case 422: return "Unprocessable Entity";
            default: return "Error";
        }
    }
}
