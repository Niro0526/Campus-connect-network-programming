package com.campusconnect.server.tcp;

import com.campusconnect.security.tls.TlsServerSocketFactory;

import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

/** Concurrent TCP chat server; pass --tls to accept the same protocol over TLS. */
public final class TcpChatServer {
    public static final int DEFAULT_PORT = 5000;
    private static final int THREAD_POOL_SIZE = 20;
    private static final Set<ClientHandler> CLIENTS = ConcurrentHashMap.newKeySet();
    private static final Map<String, ClientHandler> ACTIVE_CLIENTS = new ConcurrentHashMap<>();

    private TcpChatServer() { }

    public static void main(String[] args) {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : DEFAULT_PORT;
        boolean tls = args.length > 1 && "--tls".equalsIgnoreCase(args[1]);
        try {
            ServerSocket server = tls
                    ? TlsServerSocketFactory.createServerSocket(port,
                            Path.of(args.length > 2 ? args[2] : "certs/server.keystore.p12"),
                            args.length > 3 ? args[3] : "changeit")
                    : new ServerSocket(port);
            serve(server);
        } catch (IOException error) {
            System.err.println("Chat server error: " + error.getMessage());
        }
    }

    public static void serve(ServerSocket serverSocket) throws IOException {
        ExecutorService clientPool = Executors.newFixedThreadPool(THREAD_POOL_SIZE);
        String mode = serverSocket instanceof SSLServerSocket ? "TLS" : "TCP";
        System.out.println("Campus Connect " + mode + " chat server listening on " + serverSocket.getLocalPort());
        try (serverSocket) {
            while (!serverSocket.isClosed()) {
                try {
                    Socket socket = serverSocket.accept();
                    if (socket instanceof SSLSocket sslSocket) sslSocket.startHandshake();
                    System.out.println("Connection received: " + socket.getRemoteSocketAddress());
                    ClientHandler handler = new ClientHandler(socket);
                    CLIENTS.add(handler);
                    clientPool.execute(handler);
                } catch (IOException error) {
                    if (!serverSocket.isClosed()) System.err.println("Rejected connection: " + error.getMessage());
                }
            }
        } finally {
            clientPool.shutdown();
        }
    }

    public static boolean registerStudentId(String studentId, ClientHandler client) {
        return ACTIVE_CLIENTS.putIfAbsent(studentId, client) == null;
    }
    public static void unregisterStudentId(String studentId, ClientHandler client) {
        if (studentId != null) ACTIVE_CLIENTS.remove(studentId, client);
    }
    public static ClientHandler getClientByStudentId(String studentId) { return ACTIVE_CLIENTS.get(studentId); }
    public static void removeClient(ClientHandler client) { CLIENTS.remove(client); }
    public static int getConnectedClientCount() { return CLIENTS.size(); }

    public static String getOnlineUsers() {
        return CLIENTS.stream()
                .filter(client -> client.getStudentId() != null && client.getUsername() != null)
                .map(client -> client.getStudentId() + " - " + client.getUsername())
                .sorted().collect(Collectors.joining("\n"));
    }
}
