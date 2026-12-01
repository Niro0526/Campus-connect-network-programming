package com.campusconnect.client.tcp;

import com.campusconnect.server.tcp.TcpChatServer;
import com.campusconnect.security.tls.TlsClientSocketFactory;
import com.campusconnect.security.tls.TlsServerSocketFactory;
import org.junit.jupiter.api.Test;

import java.net.ServerSocket;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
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
        CountDownLatch bobInLobby = new CountDownLatch(1);
        AtomicReference<ChatMessage> message = new AtomicReference<>();
        TcpChatClient alice = new TcpChatClient("127.0.0.1", listener.getLocalPort());
        TcpChatClient bob = new TcpChatClient("127.0.0.1", listener.getLocalPort(), new ChatClientListener() {
            @Override public void onMessage(ChatMessage chatMessage) {
                message.set(chatMessage);
                received.countDown();
            }
            @Override public void onRoomJoined(String room, String text) {
                if ("lobby".equals(room)) bobInLobby.countDown();
            }
        });
        try {
            alice.connect();
            alice.identify("alice01", "Alice", "lobby");
            bob.connect();
            bob.identify("bob0001", "Bob", "lobby");
            // Identification is asynchronous: only broadcast once the server has put Bob in the lobby.
            assertTrue(bobInLobby.await(5, TimeUnit.SECONDS), "Bob should be confirmed in the lobby");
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
    void privateMessagesRoomSwitchingAndUserListUseStructuredCallbacks() throws Exception {
        ServerSocket listener = new ServerSocket(0);
        Thread server = new Thread(() -> {
            try { TcpChatServer.serve(listener); }
            catch (Exception error) { throw new RuntimeException(error); }
        }, "tcp-chat-structured-test-server");
        server.setDaemon(true);
        server.start();

        CountDownLatch privateReceived = new CountDownLatch(1);
        CountDownLatch roomJoined = new CountDownLatch(1);
        CountDownLatch usersListed = new CountDownLatch(1);
        AtomicReference<String> privateFrom = new AtomicReference<>();
        AtomicReference<String> privateText = new AtomicReference<>();
        AtomicReference<String> joinedRoom = new AtomicReference<>();
        AtomicReference<Map<String, String>> users = new AtomicReference<>();

        TcpChatClient carol = new TcpChatClient("127.0.0.1", listener.getLocalPort(), new ChatClientListener() {
            @Override public void onRoomJoined(String room, String message) {
                if ("study-group".equals(room)) { joinedRoom.set(room); roomJoined.countDown(); }
            }
            @Override public void onUserList(Map<String, String> list, String raw) { users.set(list); usersListed.countDown(); }
        });
        CountDownLatch daveInLobby = new CountDownLatch(1);
        TcpChatClient dave = new TcpChatClient("127.0.0.1", listener.getLocalPort(), new ChatClientListener() {
            @Override public void onPrivateMessage(String fromId, String fromName, String text) {
                privateFrom.set(fromId);
                privateText.set(text);
                privateReceived.countDown();
            }
            @Override public void onRoomJoined(String room, String text) {
                if ("lobby".equals(room)) daveInLobby.countDown();
            }
        });
        try {
            carol.connect();
            carol.identify("carol01", "Carol", "lobby");
            dave.connect();
            dave.identify("dave001", "Dave", "lobby");
            assertTrue(daveInLobby.await(5, TimeUnit.SECONDS), "Dave should be identified before receiving messages");

            carol.sendPrivate("dave001", "See you at the lab");
            assertTrue(privateReceived.await(5, TimeUnit.SECONDS), "Dave should receive Carol's private message");
            assertEquals("carol01", privateFrom.get());
            assertEquals("See you at the lab", privateText.get());

            carol.switchRoom("study-group");
            assertTrue(roomJoined.await(5, TimeUnit.SECONDS), "Carol should be confirmed in the new room");
            assertEquals("study-group", carol.currentRoom());

            carol.listUsers();
            assertTrue(usersListed.await(5, TimeUnit.SECONDS), "Carol should receive the user list");
            assertEquals("Carol", users.get().get("carol01"));
            assertEquals("Dave", users.get().get("dave001"));
        } finally {
            carol.disconnect();
            dave.disconnect();
            listener.close();
        }
    }

    @Test
    void userAndRoomListsAreParsed() {
        assertEquals(Map.of("a01", "Ann Lee", "b02", "Ben"), TcpChatClient.parseUsers("a01 - Ann Lee\nb02 - Ben"));
        assertTrue(TcpChatClient.parseUsers("No users are currently online.").isEmpty());
        assertEquals(List.of("lobby", "lab"), TcpChatClient.parseRooms("lobby: 2, lab: 1"));
        assertTrue(TcpChatClient.parseRooms("No active rooms.").isEmpty());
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
