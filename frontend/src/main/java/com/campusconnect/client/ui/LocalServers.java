package com.campusconnect.client.ui;

import com.campusconnect.files.nio.NioFileTransferServer;
import com.campusconnect.files.nio.TransferMetadata;
import com.campusconnect.presence.udp.UdpPresenceServer;
import com.campusconnect.security.tls.TlsServerSocketFactory;
import com.campusconnect.server.tcp.TcpChatServer;

import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * Starts and stops the services this computer can host: the chat server (plain TCP or TLS),
 * the UDP presence service and the NIO file receiver. Methods are safe to call from any thread.
 */
final class LocalServers {
    static final int CHAT_PORT = TcpChatServer.DEFAULT_PORT;
    static final int PRESENCE_PORT = 5051;
    static final int FILE_PORT = 5050;
    static final Path RECEIVED_FILES = Path.of("received-files");
    private static final String STORE_PASSWORD = "changeit";

    private volatile ServerSocket chatServer;
    private volatile boolean chatTls;
    private volatile UdpPresenceServer presenceServer;
    private volatile NioFileTransferServer.Receiver fileReceiver;

    /** Finds a file under the project's {@code certs} folder whether we run from the root or a module. */
    static Path cert(String name) {
        for (Path base : new Path[] { Path.of("certs"), Path.of("..", "certs") }) {
            Path candidate = base.resolve(name);
            if (Files.isRegularFile(candidate)) return candidate;
        }
        return Path.of("certs", name);
    }

    synchronized void startChat(boolean tls, Consumer<String> log) throws IOException {
        if (isChatRunning()) return;
        ServerSocket server = tls
                ? TlsServerSocketFactory.createServerSocket(CHAT_PORT, cert("server.keystore.p12"), STORE_PASSWORD)
                : new ServerSocket(CHAT_PORT);
        chatServer = server;
        chatTls = tls;
        Thread thread = new Thread(() -> {
            try { TcpChatServer.serve(server); }
            catch (IOException error) { if (!server.isClosed()) log.accept("Chat server stopped: " + error.getMessage()); }
            finally { if (chatServer == server) chatServer = null; }
        }, "campus-connect-chat-server");
        thread.setDaemon(true);
        thread.start();
        log.accept((tls ? "TLS" : "TCP") + " chat server listening on port " + CHAT_PORT);
    }

    synchronized void stopChat() {
        ServerSocket server = chatServer;
        chatServer = null;
        if (server != null) try { server.close(); } catch (IOException ignored) { }
    }

    boolean isChatRunning() { ServerSocket s = chatServer; return s != null && !s.isClosed(); }
    boolean isChatTls() { return isChatRunning() && chatTls; }

    synchronized void startPresence(Consumer<String> log) throws IOException {
        if (presenceServer != null) return;
        UdpPresenceServer server = new UdpPresenceServer("0.0.0.0", PRESENCE_PORT);
        server.start();
        presenceServer = server;
        log.accept("UDP presence service listening on port " + PRESENCE_PORT);
    }

    synchronized void stopPresence() {
        UdpPresenceServer server = presenceServer;
        presenceServer = null;
        if (server != null) server.close();
    }

    boolean isPresenceRunning() { return presenceServer != null; }

    /**
     * Starts receiving files. Tries the standard port first, then the next few, so two copies of
     * the app on one computer can both receive. Returns the port in use.
     */
    synchronized int startFiles(Consumer<TransferMetadata> onReceived, Consumer<String> onRejected,
                                Consumer<String> log) throws IOException {
        if (isFilesRunning()) return fileReceiver.getPort();
        IOException last = null;
        for (int port = FILE_PORT; port < FILE_PORT + 10; port++) {
            if (port == PRESENCE_PORT) continue;
            try {
                fileReceiver = NioFileTransferServer.start("0.0.0.0", port, RECEIVED_FILES, onReceived, onRejected);
                log.accept("NIO file receiver listening on port " + port);
                return port;
            } catch (IOException busy) {
                last = busy;
            }
        }
        throw last;
    }

    synchronized void stopFiles() {
        NioFileTransferServer.Receiver receiver = fileReceiver;
        fileReceiver = null;
        if (receiver != null) try { receiver.close(); } catch (IOException ignored) { }
    }

    boolean isFilesRunning() { NioFileTransferServer.Receiver r = fileReceiver; return r != null && r.isRunning(); }
    int filesPort() { NioFileTransferServer.Receiver r = fileReceiver; return r == null ? -1 : r.getPort(); }

    void stopAll() {
        stopChat();
        stopPresence();
        stopFiles();
    }
}
