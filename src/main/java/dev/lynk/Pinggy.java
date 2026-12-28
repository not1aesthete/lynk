package dev.lynk;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Runs the system ssh client against pinggy.io and replaces the tunnel before the 60 minute limit. */
final class Pinggy implements Closeable {
    private static final Pattern ADDRESS = Pattern.compile("tcp://([A-Za-z0-9.-]+:\\d+)");
    private final int port;
    private final Set<Process> processes = ConcurrentHashMap.newKeySet();
    private final Thread hook = new Thread(this::kill);
    private volatile boolean closed;
    private Thread loop;

    Pinggy(int port) {
        this.port = port;
    }

    void start(Consumer<String> onAddress, Consumer<String> onError) {
        Runtime.getRuntime().addShutdownHook(hook);
        loop = new Thread(() -> run(onAddress, onError), "Lynk-tunnel");
        loop.setDaemon(true);
        loop.start();
    }

    private void run(Consumer<String> onAddress, Consumer<String> onError) {
        int failures = 0;
        try {
            while (!closed) {
                Process p = new ProcessBuilder("ssh", "-n", "-T", "-p", "443",
                        "-o", "BatchMode=yes", "-o", "StrictHostKeyChecking=accept-new",
                        "-o", "ServerAliveInterval=30", "-o", "ExitOnForwardFailure=yes",
                        "-R0:127.0.0.1:" + port, "tcp@free.pinggy.io")
                        .redirectErrorStream(true).start();
                processes.add(p);
                if (closed) break;
                CountDownLatch answered = new CountDownLatch(1);
                String[] state = {null, "ssh не ответил"}; // address, last output line
                Thread reader = new Thread(() -> {
                    try (var in = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                        for (String line; (line = in.readLine()) != null; ) {
                            if (!line.isBlank()) state[1] = line;
                            var m = ADDRESS.matcher(line);
                            if (state[0] == null && m.find()) {
                                state[0] = m.group(1);
                                if (!closed) onAddress.accept(state[0]);
                                answered.countDown();
                            }
                        }
                    } catch (IOException ignored) {
                    } finally {
                        answered.countDown();
                    }
                }, "Lynk-ssh");
                reader.setDaemon(true);
                reader.start();
                answered.await(30, TimeUnit.SECONDS);
                if (state[0] == null) {
                    p.destroy();
                    reader.join(2000);
                    if (++failures >= 3) {
                        if (!closed) onError.accept(state[1]);
                        break;
                    }
                    Thread.sleep(5000);
                } else {
                    failures = 0;
                    // still alive after 55 minutes: open the next one while this one finishes its hour
                    p.waitFor(55, TimeUnit.MINUTES);
                    if (!p.isAlive()) Thread.sleep(5000);
                }
                processes.removeIf(old -> !old.isAlive());
            }
        } catch (IOException e) {
            if (!closed) onError.accept(e.getMessage());
        } catch (InterruptedException ignored) {
        } finally {
            if (closed) kill();
        }
    }

    private void kill() {
        processes.forEach(Process::destroy);
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        kill();
        if (loop != null && loop != Thread.currentThread()) loop.interrupt();
        try {
            Runtime.getRuntime().removeShutdownHook(hook);
        } catch (IllegalStateException ignored) {
            // the game is already shutting down
        }
    }
}
