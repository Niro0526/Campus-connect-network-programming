package com.campusconnect.client.ui;

/** Input checks shared by the UI. They mirror the server's own rules so errors appear before connecting. */
final class Validation {
    private Validation() { }

    /** Returns an error message, or {@code null} when the student ID is valid. */
    static String studentIdError(String value) {
        String v = value == null ? "" : value.trim();
        if (v.isEmpty()) return "Enter your student ID.";
        if (!v.matches("[a-zA-Z0-9_-]{2,20}")) return "Use 2–20 letters, numbers, _ or -.";
        return null;
    }

    static String nameError(String value) {
        String v = value == null ? "" : value.trim();
        if (v.isEmpty()) return "Enter the name others will see.";
        if (!v.matches("[a-zA-Z0-9 _-]{2,30}")) return "Use 2–30 letters, numbers, spaces, _ or -.";
        return null;
    }

    static String hostError(String value) {
        String v = value == null ? "" : value.trim();
        if (v.isEmpty()) return "Enter the server address, e.g. 192.168.1.20.";
        if (v.contains(" ")) return "The address can't contain spaces.";
        return null;
    }

    static String roomError(String value) {
        String v = value == null ? "" : value.trim();
        if (!v.matches("[a-zA-Z0-9_-]{1,30}")) return "Room names use 1–30 letters, numbers, _ or -.";
        return null;
    }

    /** Parses a port, or throws with a friendly message. */
    static int port(String text) {
        try {
            int value = Integer.parseInt(text.trim());
            if (value >= 1 && value <= 65_535) return value;
        } catch (NumberFormatException | NullPointerException ignored) { }
        throw new IllegalArgumentException("Enter a port number from 1 to 65535.");
    }
}
