package com.campusconnect.presence.udp;

import java.io.Closeable;
import java.io.IOException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Periodically announces UDP presence and sends a LEAVE packet when closed. */
public final class PresenceHeartbeat implements Closeable {
    public static final long DEFAULT_INTERVAL_MILLIS = 10_000L;

    private final String host;
    private final int port;
    private final String username;
    private final long intervalMillis;
    private ScheduledExecutorService scheduler;
    private volatile boolean closed;

    /** Creates a heartbeat using the default 10-second interval. */
    public PresenceHeartbeat(String host, int port, String username) {
        this(host, port, username, DEFAULT_INTERVAL_MILLIS);
    }

    /** Creates a heartbeat sending {@code PRESENCE} packets every {@code intervalMillis}. */
    public PresenceHeartbeat(String host, int port, String username, long intervalMillis) {
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("Presence host must not be blank");
        }
        if (port < 1 || port > 65_535) {
            throw new IllegalArgumentException("Invalid UDP port");
        }
        UdpPresenceClient.validateUsername(username);
        if (intervalMillis <= 0) {
            throw new IllegalArgumentException("Heartbeat interval must be positive");
        }
        this.host = host.trim();
        this.port = port;
        this.username = username;
        this.intervalMillis = intervalMillis;
    }

    /** Starts the daemon heartbeat scheduler; subsequent calls are no-ops until closed. */
    public synchronized void start() {
        if (closed) {
            throw new IllegalStateException("PresenceHeartbeat is already closed");
        }
        if (scheduler != null) {
            return;
        }
        scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "campus-connect-udp-heartbeat");
            thread.setDaemon(true);
            return thread;
        });
        scheduler.scheduleAtFixedRate(this::sendHeartbeat, 0L, intervalMillis, TimeUnit.MILLISECONDS);
    }

    private void sendHeartbeat() {
        if (closed) {
            return;
        }
        try {
            UdpPresenceClient.announce(host, port, username);
        } catch (IOException | RuntimeException error) {
            System.err.println("UDP heartbeat failed for " + username + ": " + error.getMessage());
        }
    }

    /** Stops the heartbeat scheduler and sends a {@code LEAVE} packet. */
    @Override
    public void close() {
        ScheduledExecutorService activeScheduler;
        synchronized (this) {
            if (closed) {
                return;
            }
            closed = true;
            activeScheduler = scheduler;
            scheduler = null;
        }
        if (activeScheduler != null) {
            activeScheduler.shutdownNow();
            try {
                activeScheduler.awaitTermination(500L, TimeUnit.MILLISECONDS);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
        try {
            UdpPresenceClient.leave(host, port, username);
        } catch (IOException error) {
            System.err.println("UDP LEAVE failed for " + username + ": " + error.getMessage());
        }
    }
}
