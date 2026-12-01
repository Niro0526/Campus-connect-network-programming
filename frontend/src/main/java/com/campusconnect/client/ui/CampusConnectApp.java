package com.campusconnect.client.ui;

import javax.swing.*;

/**
 * Campus Connect desktop app: room chat, private messages, online presence, file sharing and
 * TLS-secured chat in one window. Networking lives in the backend module; this module is only UI.
 */
public final class CampusConnectApp {
    private CampusConnectApp() { }

    public static void main(String[] args) {
        System.setProperty("flatlaf.menuBarEmbedded", "true");
        SwingUtilities.invokeLater(() -> {
            Theme.install(MainWindow.prefersDark());
            new MainWindow().start();
        });
    }
}
