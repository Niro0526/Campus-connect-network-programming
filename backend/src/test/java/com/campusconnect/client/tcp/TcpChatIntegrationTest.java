package com.campusconnect.client.tcp;

import com.campusconnect.server.tcp.TcpChatServer;
import com.campusconnect.security.tls.TlsClientSocketFactory;
import com.campusconnect.security.tls.TlsServerSocketFactory;
import org.junit.jupiter.api.Test;

import java.net.ServerSocket;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TcpChatIntegrationTest {
    @Test
    void identifiedClientsExchangeChatThroughConcurrentServer() throws Exception {
        ServerSocket listener = new ServerSocket(0);
        Thread server = new Thread(() -> {
            try { TcpChatServer.serve(listener); }
            catch (Exception error) { throw new RuntimeException(error); }
        }, "tcp-chat-integration-test-server");
        server.setDaemon(true);
        server.start();

        CountDownLatch received = new CountDownLatch(1);
        AtomicReference<ChatMessage> message = new AtomicReference<>();
        TcpChatClient alice = new TcpChatClient("127.0.0.1", listener.getLocalPort());
        TcpChatClient bob = new TcpChatClient("127.0.0.1", listener.getLocalPort(), new ChatClientListener() {
            @Override public void onMessage(ChatMessage chatMessage) {
                message.set(chatMessage);
                received.countDown();
            }
        });
        try {
            alice.connect();
            alice.identify("alice01", "Alice", "lobby");
            bob.connect();
            bob.identify("bob0001", "Bob", "lobby");
            alice.sendMessage("Networking works");
            assertTrue(received.await(5, TimeUnit.SECONDS), "Bob should receive Alice's TCP broadcast");
            assertEquals("Networking works", message.get().text());
            assertEquals("Alice", message.get().username());
            assertEquals("lobby", message.get().room());
        } finally {
            alice.disconnect();
            bob.disconnect();
            listener.close();
        }
    }

    @Test
    void tlsClientUsesTheSameChatServerProtocol() throws Exception {
        Path certificates = Path.of("src", "test", "resources", "certs");
        ServerSocket listener = TlsServerSocketFactory.createServerSocket(
                "127.0.0.1", 0, certificates.resolve("server.keystore.p12"), "changeit".toCharArray());
        Thread server = new Thread(() -> {
            try { TcpChatServer.serve(listener); }
            catch (Exception error) { throw new RuntimeException(error); }
        }, "tls-chat-integration-test-server");
        server.setDaemon(true);
        server.start();

        CountDownLatch identified = new CountDownLatch(1);
        TcpChatClient client = new TcpChatClient("127.0.0.1", listener.getLocalPort(), new ChatClientListener() {
            @Override public void onStatus(String type, String message) {
                if ("IDENTIFIED".equals(type)) identified.countDown();
            }
        });
        try {
            client.attachSocket(TlsClientSocketFactory.connect("127.0.0.1", listener.getLocalPort(),
                    certificates.resolve("server.truststore.p12"), "changeit"));
            client.identify("tlsuser1", "TLS User", "lobby");
            assertTrue(identified.await(5, TimeUnit.SECONDS), "TLS client should be identified by the shared chat server");
            client.sendMessage("Encrypted chat protocol works");
        } finally {
            client.disconnect();
            listener.close();
        }
    }
}
