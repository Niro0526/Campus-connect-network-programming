package com.campusconnect.presence.udp;

/** Public, non-sensitive online-presence information learned over UDP. */
public record PresencePeer(String username, String address, long lastSeenEpochMillis) { }
