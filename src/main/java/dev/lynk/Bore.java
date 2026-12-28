package dev.lynk;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Minimal client for the bore tunnel protocol (github.com/ekzhang/bore): null-terminated JSON over TCP. */
public final class Bore implements Closeable {
    private final String host;
    private final int controlPort, localPort;
    private final Set<Socket> sockets = ConcurrentHashMap.newKeySet();
    private volatile boolean closed;

    public Bore(String host, int controlPort, int localPort) {
        this.host = host;
        this.controlPort = controlPort;
        this.localPort = localPort;
    }

    public void start(Consumer<String> onAddress, Consumer<String> onError) {
        daemon(() -> {
            try (Socket control = connect(host, controlPort)) {
                control.setSoTimeout(15_000); // the server sends heartbeats constantly
                send(control, "{\"Hello\":0}");
                InputStream in = new BufferedInputStream(control.getInputStream());
                String msg;
                while (!closed && (msg = read(in)) != null) {
                    if (msg.startsWith("{\"Hello\":")) {
                        onAddress.accept(host + ":" + msg.replaceAll("\\D", ""));
                    } else if (msg.startsWith("{\"Connection\":")) {
                        String id = msg.split("\"")[3];
                        daemon(() -> accept(id));
                    } else if (msg.startsWith("{\"Error\":") || msg.startsWith("{\"Challenge\":")) {
                        throw new IOException(msg);
                    }
                }
                if (!closed) throw new EOFException("server closed the connection");
            } catch (IOException e) {
                if (!closed) onError.accept(e.toString());
            } finally {
                close();
            }
        });
    }

    private void accept(String id) {
        try (Socket remote = connect(host, controlPort); Socket local = connect("127.0.0.1", localPort)) {
            send(remote, "{\"Accept\":\"" + id + "\"}");
            Thread up = daemon(() -> pipe(local, remote));
            pipe(remote, local);
            up.join();
        } catch (IOException | InterruptedException ignored) {
            // one player's connection failed; the tunnel stays up
        }
    }

    private Socket connect(String h, int p) throws IOException {
        Socket s = new Socket();
        sockets.add(s);
        s.connect(new InetSocketAddress(h, p), 5_000);
        s.setTcpNoDelay(true);
        if (closed) s.close();
        return s;
    }

    private static void pipe(Socket from, Socket to) {
        try {
            from.getInputStream().transferTo(to.getOutputStream());
        } catch (IOException ignored) {
        } finally {
            try { from.close(); to.close(); } catch (IOException ignored) { }
        }
    }

    private static void send(Socket s, String json) throws IOException {
        s.getOutputStream().write((json + "\0").getBytes(StandardCharsets.UTF_8));
        s.getOutputStream().flush();
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) > 0) {
            if (buf.size() > 1024) throw new IOException("message too long");
            buf.write(b);
        }
        return b < 0 ? null : buf.toString(StandardCharsets.UTF_8);
    }

    private static Thread daemon(Runnable r) {
        Thread t = new Thread(r, "Lynk");
        t.setDaemon(true);
        t.start();
        return t;
    }

    @Override
    public void close() {
        closed = true;
        for (Socket s : sockets) {
            try { s.close(); } catch (IOException ignored) { }
        }
        sockets.clear();
    }
}
