package com.campusconnect.client.tcp;

import java.util.List;
import java.util.Map;

/**
 * Receives events produced by a {@link TcpChatClient}.
 *
 * <p>The structured callbacks ({@link #onPrivateMessage}, {@link #onRoomJoined}, {@link #onUserList},
 * {@link #onRoomList}) default to the older generic callbacks, so existing listeners keep working.</p>
 */
public interface ChatClientListener {
    default void onConnected() {
    }

    default void onMessage(ChatMessage message) {
    }

    /** A direct message sent to this client by another student. */
    default void onPrivateMessage(String fromStudentId, String fromUsername, String text) {
        onMessage(new ChatMessage("private", fromUsername, text));
    }

    /** The server confirmed that this client is now in {@code room}. */
    default void onRoomJoined(String room, String message) {
        onStatus("ROOM_JOINED", message);
    }

    /** Online users as student ID → display name, in the server's order. */
    default void onUserList(Map<String, String> users, String rawMessage) {
        onStatus("USER_LIST", rawMessage);
    }

    /** Active rooms reported by the server (room names only). */
    default void onRoomList(List<String> rooms, String rawMessage) {
        onStatus("ROOM_LIST", rawMessage);
    }

    default void onError(String code, String message) {
    }

    default void onStatus(String type, String message) {
    }

    default void onDisconnected() {
    }
}
