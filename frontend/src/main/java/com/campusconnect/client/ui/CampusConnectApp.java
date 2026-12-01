package com.campusconnect.client.ui;

import com.campusconnect.client.tcp.ChatClientListener;
import com.campusconnect.client.tcp.ChatMessage;
import com.campusconnect.client.tcp.TcpChatClient;
import com.campusconnect.files.nio.NioFileTransferClient;
import com.campusconnect.files.nio.NioFileTransferServer;
import com.campusconnect.presence.udp.PresenceHeartbeat;
import com.campusconnect.presence.udp.UdpPresenceClient;
import com.campusconnect.presence.udp.UdpPresenceServer;
import com.campusconnect.security.tls.TlsClientSocketFactory;
import com.campusconnect.security.tls.TlsServerSocketFactory;
import com.campusconnect.server.tcp.TcpChatServer;

import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.ExecutionException;

/** One small demonstration UI for the semester's five networking contributions. */
public final class CampusConnectApp {
    private final JFrame frame = new JFrame("Campus Connect | Network Programming Demo");
    private TcpChatClient chatClient;
    private UdpPresenceServer presenceServer;

    private final JTextField chatHost = new JTextField("127.0.0.1", 12);
    private final JTextField chatPort = new JTextField("5000", 5);
    private final JTextField studentId = new JTextField("student01", 10);
    private final JTextField username = new JTextField("Student One", 10);
    private final JTextField room = new JTextField("lobby", 10);
    private final JCheckBox tlsEnabled = new JCheckBox("Connect using TLS");
    private final JTextField truststore = new JTextField("certs/server.truststore.p12", 22);
    private final JTextArea chatLog = new JTextArea();
    private final JTextField chatInput = new JTextField();
    private final JButton connectButton = new JButton("Connect");
    private final JButton sendButton = new JButton("Send");
    private final JLabel chatStatus = new JLabel("Start a local server or enter another computer's address.");

    private final JTextField presenceHost = new JTextField("127.0.0.1", 12);
    private final JTextField presencePort = new JTextField("5051", 6);
    private final JTextField presenceName = new JTextField("student01", 12);
    private final JCheckBox stayOnline = new JCheckBox("Stay online");
    private final JButton discoverPresenceButton = new JButton("Find server on LAN");
    private final JTextArea presenceLog = new JTextArea();
    private PresenceHeartbeat presenceHeartbeat;
    private Timer presenceTimer;

    private final JTextField transferHost = new JTextField("127.0.0.1", 12);
    private final JTextField transferPort = new JTextField("5050", 6);
    private final JLabel selectedFileLabel = new JLabel("No file selected");
    private final JLabel transferStatus = new JLabel("Start a receiver here or on another computer.");
    private File selectedFile;

    private CampusConnectApp() { build(); }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); } catch (Exception ignored) { }
            new CampusConnectApp().frame.setVisible(true);
        });
    }

    private void build() {
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setMinimumSize(new Dimension(860, 600));
        frame.setLocationByPlatform(true);
        JLabel heading = new JLabel("Campus Connect", SwingConstants.LEFT);
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 22f));
        JLabel subtitle = new JLabel("TCP chat · concurrent server · UDP presence · NIO transfer · TLS security");
        subtitle.setForeground(Color.GRAY);
        JPanel header = new JPanel(new GridLayout(2, 1, 0, 4));
        header.setBorder(BorderFactory.createEmptyBorder(16, 18, 12, 18));
        header.add(heading);
        header.add(subtitle);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("TCP Chat + TLS", buildChatTab());
        tabs.addTab("UDP Presence", buildPresenceTab());
        tabs.addTab("NIO File Transfer", buildTransferTab());
        frame.add(header, BorderLayout.NORTH);
        frame.add(tabs, BorderLayout.CENTER);
        frame.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) {
                closePresenceOnExit();
            }
        });
        frame.setLocationRelativeTo(null);
    }

    private JPanel buildChatTab() {
        JPanel panel = new JPanel(new BorderLayout(10, 10));
        panel.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        JPanel fields = new JPanel(new GridBagLayout());
        GridBagConstraints c = constraints();
        addField(fields, c, 0, 0, "Server host", chatHost);
        addField(fields, c, 2, 0, "Port", chatPort);
        addField(fields, c, 0, 1, "Student ID", studentId);
        addField(fields, c, 2, 1, "Display name", username);
        addField(fields, c, 0, 2, "Room", room);
        c.gridx = 2; c.gridy = 2; c.gridwidth = 2; fields.add(tlsEnabled, c);
        addField(fields, c, 0, 3, "TLS truststore", truststore);
        JButton startServer = new JButton("Start local TCP/TLS server");
        startServer.addActionListener(event -> startChatServer());
        c.gridx = 2; c.gridy = 3; c.gridwidth = 2; fields.add(startServer, c);
        c.gridx = 0; c.gridy = 4; c.gridwidth = 4;
        fields.add(new JLabel("For another PC, use this PC's LAN IP and allow the selected TCP port through the firewall."), c);
        panel.add(fields, BorderLayout.NORTH);

        chatLog.setEditable(false);
        chatLog.setLineWrap(true);
        panel.add(new JScrollPane(chatLog), BorderLayout.CENTER);
        JPanel actions = new JPanel(new BorderLayout(8, 8));
        JPanel sendLine = new JPanel(new BorderLayout(8, 0));
        sendLine.add(chatInput, BorderLayout.CENTER);
        sendLine.add(sendButton, BorderLayout.EAST);
        JPanel connection = new JPanel(new FlowLayout(FlowLayout.LEFT));
        connection.add(connectButton);
        JButton disconnect = new JButton("Disconnect");
        connection.add(disconnect);
        connection.add(chatStatus);
        actions.add(connection, BorderLayout.NORTH);
        actions.add(sendLine, BorderLayout.SOUTH);
        panel.add(actions, BorderLayout.SOUTH);
        connectButton.addActionListener(event -> connectChat());
        sendButton.addActionListener(event -> sendChat());
        chatInput.addActionListener(event -> sendChat());
        disconnect.addActionListener(event -> { if (chatClient != null) chatClient.disconnect(); });
        sendButton.setEnabled(false);
        truststore.setToolTipText("Use certs/server.truststore.p12 for the included development certificate.");
        return panel;
    }

    private JPanel buildPresenceTab() {
        JPanel panel = new JPanel(new BorderLayout(10, 10));
        panel.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));
        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints c = constraints();
        addField(form, c, 0, 0, "Presence server host", presenceHost);
        addField(form, c, 2, 0, "UDP port", presencePort);
        addField(form, c, 0, 1, "Your user ID", presenceName);
        JButton start = new JButton("Start UDP service on this PC");
        start.addActionListener(event -> startPresenceServer());
        c.gridx = 2; c.gridy = 1; c.gridwidth = 2; form.add(start, c);
        JButton announce = new JButton("Announce online + refresh list");
        announce.addActionListener(event -> refreshPresence());
        stayOnline.addActionListener(event -> toggleStayOnline());
        discoverPresenceButton.addActionListener(event -> discoverPresenceServer());
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actions.add(announce);
        actions.add(stayOnline);
        actions.add(discoverPresenceButton);
        c.gridx = 0; c.gridy = 2; c.gridwidth = 4; form.add(actions, c);
        JLabel note = new JLabel("UDP is best-effort: heartbeats expire after 30 s, Stay online sends LEAVE when stopped, and Find server discovers LAN servers. Do not send chat or private data over UDP.");
        c.gridx = 0; c.gridy = 3; c.gridwidth = 4; form.add(note, c);
        panel.add(form, BorderLayout.NORTH);
        presenceLog.setEditable(false);
        presenceLog.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        panel.add(new JScrollPane(presenceLog), BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildTransferTab() {
        JPanel panel = new JPanel(new BorderLayout(10, 10));
        panel.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));
        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints c = constraints();
        addField(form, c, 0, 0, "Receiver host", transferHost);
        addField(form, c, 2, 0, "TCP port", transferPort);
        JButton receiver = new JButton("Start receiver on this PC");
        receiver.addActionListener(event -> startFileReceiver());
        c.gridx = 0; c.gridy = 1; c.gridwidth = 2; form.add(receiver, c);
        JButton choose = new JButton("Choose file…");
        choose.addActionListener(event -> chooseFile());
        c.gridx = 0; c.gridy = 2; c.gridwidth = 1; form.add(choose, c);
        c.gridx = 1; c.gridy = 2; c.gridwidth = 3; form.add(selectedFileLabel, c);
        JButton transfer = new JButton("Send using Java NIO");
        transfer.addActionListener(event -> sendFile());
        c.gridx = 0; c.gridy = 3; c.gridwidth = 2; form.add(transfer, c);
        c.gridx = 0; c.gridy = 4; c.gridwidth = 4;
        form.add(new JLabel("The receiver saves incoming files in received-files/ and rejects unsafe names."), c);
        panel.add(form, BorderLayout.NORTH);
        transferStatus.setBorder(BorderFactory.createEmptyBorder(10, 0, 0, 0));
        panel.add(transferStatus, BorderLayout.CENTER);
        return panel;
    }

    private void connectChat() {
        final String host = chatHost.getText().trim();
        final int port;
        try { port = validPort(chatPort.getText()); }
        catch (IllegalArgumentException error) { showError(error.getMessage()); return; }
        final TcpChatClient client = new TcpChatClient(host, port, new ChatClientListener() {
            @Override public void onConnected() { appendChat("[network] Connected. Identifying…"); }
            @Override public void onMessage(ChatMessage message) { appendChat("[" + message.room() + "] " + message.username() + ": " + message.text()); }
            @Override public void onError(String code, String message) { appendChat("[" + code + "] " + message); }
            @Override public void onStatus(String type, String message) { appendChat("[" + type + "] " + message); }
            @Override public void onDisconnected() { SwingUtilities.invokeLater(() -> { connectButton.setEnabled(true); sendButton.setEnabled(false); chatStatus.setText("Disconnected"); }); }
        });
        chatClient = client;
        setChatBusy(true);
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                if (tlsEnabled.isSelected()) {
                    Path trustPath = Path.of(truststore.getText().trim());
                    client.attachSocket(TlsClientSocketFactory.connect(host, port, trustPath, "changeit"));
                } else client.connect();
                client.identify(studentId.getText().trim(), username.getText().trim(), room.getText().trim());
                return null;
            }
            @Override protected void done() {
                try { get(); chatStatus.setText(tlsEnabled.isSelected() ? "TLS verified" : "TCP connected"); sendButton.setEnabled(true); }
                catch (InterruptedException error) { Thread.currentThread().interrupt(); appendChat("[error] Connection interrupted"); client.disconnect(); }
                catch (ExecutionException error) { Throwable cause = error.getCause(); appendChat("[connect failed] " + cause.getMessage()); client.disconnect(); }
                finally { connectButton.setEnabled(!client.isConnected()); }
            }
        }.execute();
    }

    private void sendChat() {
        String text = chatInput.getText().trim();
        if (text.isEmpty() || chatClient == null) return;
        try { chatClient.sendMessage(text); appendChat("[you] " + text); chatInput.setText(""); }
        catch (IOException | IllegalStateException error) { appendChat("[send failed] " + error.getMessage()); }
    }

    private void startChatServer() {
        final int port;
        try { port = validPort(chatPort.getText()); }
        catch (IllegalArgumentException error) { showError(error.getMessage()); return; }
        try {
            ServerSocket server;
            if (tlsEnabled.isSelected()) {
                server = TlsServerSocketFactory.createServerSocket(port, Path.of("certs/server.keystore.p12"), "changeit");
                appendChat("[server] TLS chat listening on port " + port);
            } else {
                server = new ServerSocket(port);
                appendChat("[server] TCP chat listening on port " + port);
            }
            Thread thread = new Thread(() -> {
                try { TcpChatServer.serve(server); }
                catch (IOException error) { SwingUtilities.invokeLater(() -> appendChat("[server error] " + error.getMessage())); }
            }, "campus-connect-chat-server");
            thread.setDaemon(true);
            thread.start();
        } catch (IOException error) { showError("Cannot start server: " + error.getMessage()); }
    }

    private void startPresenceServer() {
        try {
            if (presenceServer != null) { showError("UDP presence service is already running in this app."); return; }
            presenceServer = new UdpPresenceServer("0.0.0.0", validPort(presencePort.getText()));
            presenceServer.start();
            presenceLog.append("UDP presence service listening on port " + presenceServer.getPort() + "\n");
        } catch (IOException | IllegalArgumentException error) { showError("Cannot start UDP service: " + error.getMessage()); }
    }

    private void refreshPresence() {
        final String host = presenceHost.getText().trim();
        final int port;
        try { port = validPort(presencePort.getText()); }
        catch (IllegalArgumentException error) { showError(error.getMessage()); return; }
        final String name = presenceName.getText().trim();
        new SwingWorker<java.util.List<String>, Void>() {
            @Override protected java.util.List<String> doInBackground() throws Exception {
                UdpPresenceClient.announce(host, port, name);
                Thread.sleep(100);
                return UdpPresenceClient.query(host, port);
            }
            @Override protected void done() {
                try { appendPeerList(host, port, get()); }
                catch (InterruptedException error) { Thread.currentThread().interrupt(); }
                catch (ExecutionException error) { appendPresenceLog("Presence request failed: " + error.getCause().getMessage()); }
            }
        }.execute();
    }

    private void toggleStayOnline() {
        if (stayOnline.isSelected()) {
            final String host = presenceHost.getText().trim();
            final int port;
            final PresenceHeartbeat heartbeat;
            try {
                port = validPort(presencePort.getText());
                heartbeat = new PresenceHeartbeat(host, port, presenceName.getText().trim());
            } catch (IllegalArgumentException error) {
                stayOnline.setSelected(false);
                showError(error.getMessage());
                return;
            }
            stopPresenceTimer();
            closeHeartbeatInBackground(false);
            presenceHeartbeat = heartbeat;
            heartbeat.start();
            appendPresenceLog("Stay online enabled for " + presenceName.getText().trim() + " -> " + host + ":" + port);
            presenceTimer = new Timer(5_000, event -> queryPresence(host, port, 0));
            presenceTimer.setInitialDelay(5_000);
            presenceTimer.start();
            queryPresence(host, port, 100);
        } else {
            stopPresenceTimer();
            closeHeartbeatInBackground(true);
        }
    }

    private void queryPresence(String host, int port, long delayMillis) {
        new SwingWorker<java.util.List<String>, Void>() {
            @Override protected java.util.List<String> doInBackground() throws Exception {
                if (delayMillis > 0) Thread.sleep(delayMillis);
                return UdpPresenceClient.query(host, port);
            }
            @Override protected void done() {
                try { appendPeerList(host, port, get()); }
                catch (InterruptedException error) { Thread.currentThread().interrupt(); }
                catch (ExecutionException error) { appendPresenceLog("Presence refresh failed: " + error.getCause().getMessage()); }
            }
        }.execute();
    }

    private void discoverPresenceServer() {
        final int port;
        try { port = validPort(presencePort.getText()); }
        catch (IllegalArgumentException error) { showError(error.getMessage()); return; }
        discoverPresenceButton.setEnabled(false);
        appendPresenceLog("Searching LAN for UDP presence server on port " + port + "…");
        new SwingWorker<Optional<InetSocketAddress>, Void>() {
            @Override protected Optional<InetSocketAddress> doInBackground() throws Exception {
                return UdpPresenceClient.discover(port, 1_500);
            }
            @Override protected void done() {
                discoverPresenceButton.setEnabled(true);
                try {
                    Optional<InetSocketAddress> found = get();
                    if (found.isPresent()) {
                        String ip = found.get().getAddress().getHostAddress();
                        presenceHost.setText(ip);
                        appendPresenceLog("Found presence server at " + ip + ":" + found.get().getPort());
                    } else {
                        appendPresenceLog("No presence server found");
                    }
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException error) {
                    appendPresenceLog("No presence server found (" + error.getCause().getMessage() + ")");
                }
            }
        }.execute();
    }

    private void stopPresenceTimer() {
        if (presenceTimer != null) {
            presenceTimer.stop();
            presenceTimer = null;
        }
    }

    private void closeHeartbeatInBackground(boolean logStop) {
        PresenceHeartbeat active = presenceHeartbeat;
        presenceHeartbeat = null;
        if (active == null) return;
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() {
                active.close();
                return null;
            }
            @Override protected void done() {
                if (logStop) appendPresenceLog("Stay online stopped (LEAVE sent).");
            }
        }.execute();
    }

    private void closePresenceOnExit() {
        stopPresenceTimer();
        PresenceHeartbeat active = presenceHeartbeat;
        presenceHeartbeat = null;
        if (active != null) {
            Thread leaveThread = new Thread(active::close, "campus-connect-udp-leave");
            leaveThread.start();
            try { leaveThread.join(500); }
            catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
        }
        if (presenceServer != null) {
            presenceServer.close();
            presenceServer = null;
        }
    }

    private void appendPeerList(String host, int port, java.util.List<String> peers) {
        appendPresenceLog("Online peers at " + host + ":" + port + ":");
        if (peers.isEmpty()) appendPresenceLog("  (none yet)");
        else peers.forEach(peer -> appendPresenceLog("  " + peer));
    }

    private void appendPresenceLog(String message) {
        Runnable update = () -> {
            presenceLog.append(message + "\n");
            presenceLog.setCaretPosition(presenceLog.getDocument().getLength());
        };
        if (SwingUtilities.isEventDispatchThread()) update.run();
        else SwingUtilities.invokeLater(update);
    }

    private void startFileReceiver() {
        final int port;
        try { port = validPort(transferPort.getText()); }
        catch (IllegalArgumentException error) { showError(error.getMessage()); return; }
        transferStatus.setText("Starting NIO receiver on port " + port + "…");
        Thread receiver = new Thread(() -> {
            try { NioFileTransferServer.serve("0.0.0.0", port, Path.of("received-files")); }
            catch (IOException error) { SwingUtilities.invokeLater(() -> transferStatus.setText("Receiver stopped: " + error.getMessage())); }
        }, "campus-connect-nio-file-receiver");
        receiver.setDaemon(true);
        receiver.start();
        transferStatus.setText("NIO receiver started. Incoming files save in received-files/.");
    }

    private void chooseFile() {
        JFileChooser chooser = new JFileChooser();
        if (chooser.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) {
            selectedFile = chooser.getSelectedFile();
            selectedFileLabel.setText(selectedFile.getAbsolutePath());
        }
    }

    private void sendFile() {
        if (selectedFile == null || !selectedFile.isFile()) { showError("Choose an existing file first."); return; }
        final int port;
        try { port = validPort(transferPort.getText()); }
        catch (IllegalArgumentException error) { showError(error.getMessage()); return; }
        File file = selectedFile;
        transferStatus.setText("Sending " + file.getName() + "…");
        new SwingWorker<String, Void>() {
            @Override protected String doInBackground() throws Exception {
                var result = NioFileTransferClient.send(file.toPath(), transferHost.getText().trim(), port);
                return "Sent " + result.fileName() + " (" + result.fileSize() + " bytes) · ID " + result.transferId();
            }
            @Override protected void done() {
                try { transferStatus.setText(get()); }
                catch (InterruptedException error) { Thread.currentThread().interrupt(); transferStatus.setText("Transfer interrupted."); }
                catch (ExecutionException error) { transferStatus.setText("Transfer failed: " + error.getCause().getMessage()); }
            }
        }.execute();
    }

    private void appendChat(String message) { SwingUtilities.invokeLater(() -> { chatLog.append(message + "\n"); chatLog.setCaretPosition(chatLog.getDocument().getLength()); }); }
    private void setChatBusy(boolean busy) { connectButton.setEnabled(!busy); chatStatus.setText(busy ? "Connecting…" : "Disconnected"); }
    private void showError(String message) { JOptionPane.showMessageDialog(frame, message, "Campus Connect", JOptionPane.ERROR_MESSAGE); }
    private static int validPort(String text) {
        try { int value = Integer.parseInt(text.trim()); if (value >= 1 && value <= 65_535) return value; }
        catch (NumberFormatException ignored) { }
        throw new IllegalArgumentException("Enter a port number from 1 to 65535.");
    }
    private static GridBagConstraints constraints() {
        GridBagConstraints c = new GridBagConstraints(); c.insets = new Insets(5, 5, 5, 8); c.anchor = GridBagConstraints.WEST; return c;
    }
    private static void addField(JPanel panel, GridBagConstraints c, int x, int y, String label, JComponent field) {
        c.gridx = x; c.gridy = y; c.gridwidth = 1; panel.add(new JLabel(label), c);
        c.gridx = x + 1; c.gridy = y; c.gridwidth = 1; panel.add(field, c);
    }
}
