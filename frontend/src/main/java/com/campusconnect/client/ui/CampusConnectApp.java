package com.campusconnect.client.ui;

import com.campusconnect.client.tcp.ChatClientListener;
import com.campusconnect.client.tcp.ChatMessage;
import com.campusconnect.client.tcp.TcpChatClient;
import com.campusconnect.files.nio.NioFileTransferClient;
import com.campusconnect.files.nio.NioFileTransferServer;
import com.campusconnect.presence.udp.UdpPresenceClient;
import com.campusconnect.presence.udp.UdpPresenceServer;
import com.campusconnect.security.tls.TlsClientSocketFactory;
import com.campusconnect.security.tls.TlsServerSocketFactory;
import com.campusconnect.server.tcp.TcpChatServer;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.text.DateFormat;
import java.util.Date;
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
    private final JTextField truststore = new JTextField("certs/server.truststore.p12", 22);
    private final JTextArea chatLog = new JTextArea();
    private final JTextField chatInput = new JTextField();
    private final JButton connectButton = new JButton("Connect");
    private final JButton sendButton = new JButton("Send");
    private final JLabel chatStatus = new JLabel("Start a local server or enter another computer's address.");

    private final JTextField presenceHost = new JTextField("127.0.0.1", 12);
    private final JTextField presencePort = new JTextField("5051", 6);
    private final JTextField presenceName = new JTextField("student01", 12);
    private final JTextArea presenceLog = new JTextArea();

    private final JTextField transferHost = new JTextField("127.0.0.1", 12);
    private final JTextField transferPort = new JTextField("5050", 6);
    private final JLabel selectedFileLabel = new JLabel("No file selected");
    private final JLabel transferStatus = new JLabel("Ready to transfer files.");
    private final Path receivedDirectory = Path.of("received-files");
    private final DefaultTableModel receivedFilesModel = new DefaultTableModel(
            new Object[]{"File name", "Size", "Received"}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable receivedFilesTable = new JTable(receivedFilesModel);
    private final JButton startReceiverButton = new JButton("Start receiver");
    private Timer receivedFilesRefreshTimer;
    private boolean receiverStartRequested;
    private File selectedFile;

    private final JTextField plainServerPort = new JTextField("5000", 7);
    private final JTextField tlsServerPort = new JTextField("5000", 7);
    private final JLabel serverStatus = new JLabel("TCP server is not running.");
    private final JLabel tlsStatus = new JLabel("TLS server is not running.");
    private final JPanel contentCards = new JPanel(new CardLayout());
    private final JLabel pageTitle = new JLabel("TCP Chat Client");
    private final JLabel pageDescription = new JLabel("Connect to the Campus Connect chat server and exchange messages.");
    private final JPanel[] navigationItems = new JPanel[5];
    private final JLabel[] navigationTitles = new JLabel[5];
    private final JLabel[] navigationDescriptions = new JLabel[5];

    private CampusConnectApp() { build(); }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); } catch (Exception ignored) { }
            new CampusConnectApp().frame.setVisible(true);
        });
    }

    private void build() {
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setMinimumSize(new Dimension(1080, 700));
        frame.setLocationByPlatform(true);

        JPanel root = new JPanel(new BorderLayout());
        root.add(buildSidebar(), BorderLayout.WEST);
        JPanel workspace = new JPanel(new BorderLayout(0, 16));
        workspace.setBorder(new EmptyBorder(28, 32, 28, 32));
        pageTitle.setFont(pageTitle.getFont().deriveFont(Font.BOLD, 25f));
        pageDescription.setForeground(new Color(100, 112, 130));
        JPanel pageHeader = new JPanel(new GridLayout(2, 1, 0, 6));
        pageHeader.setOpaque(false);
        pageHeader.add(pageTitle);
        pageHeader.add(pageDescription);
        workspace.add(pageHeader, BorderLayout.NORTH);

        contentCards.add(buildChatTab(), "task1");
        contentCards.add(buildServerTab(), "task2");
        contentCards.add(buildPresenceTab(), "task3");
        contentCards.add(buildTransferTab(), "task4");
        contentCards.add(buildTlsTab(), "task5");
        workspace.add(contentCards, BorderLayout.CENTER);
        root.add(workspace, BorderLayout.CENTER);
        frame.setContentPane(root);
        selectTask(0);
        frame.setLocationRelativeTo(null);
    }

    private JPanel buildSidebar() {
        JPanel sidebar = new JPanel();
        sidebar.setBackground(new Color(22, 33, 54));
        sidebar.setPreferredSize(new Dimension(255, 0));
        sidebar.setLayout(new BoxLayout(sidebar, BoxLayout.Y_AXIS));
        sidebar.setBorder(new EmptyBorder(28, 18, 22, 18));

        JLabel brand = new JLabel("Campus Connect");
        brand.setForeground(Color.WHITE);
        brand.setFont(brand.getFont().deriveFont(Font.BOLD, 21f));
        JLabel subtitle = new JLabel("NETWORK PROGRAMMING");
        subtitle.setForeground(new Color(151, 168, 195));
        subtitle.setFont(subtitle.getFont().deriveFont(Font.BOLD, 10f));
        sidebar.add(brand);
        sidebar.add(Box.createVerticalStrut(5));
        sidebar.add(subtitle);
        sidebar.add(Box.createVerticalStrut(30));

        String[] titles = {"TCP Chat Client", "Multithreaded Server", "UDP Presence", "NIO File Transfer", "TLS Security"};
        String[] descriptions = {"Reliable messaging", "Concurrent connections", "Online peer discovery", "Send and receive files", "Encrypted TCP chat"};
        for (int i = 0; i < titles.length; i++) {
            final int task = i;
            JPanel item = new JPanel(new BorderLayout(11, 0));
            item.setPreferredSize(new Dimension(220, 58));
            item.setMaximumSize(new Dimension(220, 58));
            item.setBorder(new EmptyBorder(8, 10, 8, 8));
            item.setBackground(new Color(22, 33, 54));
            item.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            JLabel number = new JLabel(String.format("%02d", i + 1), SwingConstants.CENTER);
            number.setForeground(new Color(143, 175, 225));
            number.setFont(number.getFont().deriveFont(Font.BOLD, 12f));
            item.add(number, BorderLayout.WEST);
            JPanel text = new JPanel(new GridLayout(2, 1, 0, 3));
            text.setOpaque(false);
            JLabel title = new JLabel(titles[i]);
            title.setForeground(new Color(225, 232, 243));
            title.setFont(title.getFont().deriveFont(Font.BOLD, 12f));
            JLabel description = new JLabel(descriptions[i]);
            description.setForeground(new Color(159, 174, 196));
            description.setFont(description.getFont().deriveFont(10f));
            text.add(title);
            text.add(description);
            item.add(text, BorderLayout.CENTER);
            MouseAdapter navigate = new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent event) { selectTask(task); }
            };
            item.addMouseListener(navigate);
            number.addMouseListener(navigate);
            title.addMouseListener(navigate);
            description.addMouseListener(navigate);
            navigationItems[i] = item;
            navigationTitles[i] = title;
            navigationDescriptions[i] = description;
            sidebar.add(item);
            sidebar.add(Box.createVerticalStrut(6));
        }
        sidebar.add(Box.createVerticalGlue());
        JLabel footer = new JLabel("JAVA NETWORKING DEMO · 2026");
        footer.setForeground(new Color(151, 168, 195));
        footer.setFont(footer.getFont().deriveFont(9f));
        sidebar.add(footer);
        return sidebar;
    }

    private void selectTask(int task) {
        String[] cards = {"task1", "task2", "task3", "task4", "task5"};
        String[] titles = {"TCP Chat Client", "Multithreaded TCP Server", "UDP Online Presence", "NIO File Transfer", "TLS Secure Chat"};
        String[] descriptions = {
                "Connect to a chat server and exchange reliable TCP messages.",
                "Start the concurrent server that accepts multiple TCP clients.",
                "Announce online status and discover peers with UDP datagrams.",
                "Send files with Java NIO and review files received on this device.",
                "Run the chat protocol over TLS with server certificate verification."
        };
        pageTitle.setText(titles[task]);
        pageDescription.setText(descriptions[task]);
        ((CardLayout) contentCards.getLayout()).show(contentCards, cards[task]);
        for (int i = 0; i < navigationItems.length; i++) {
            boolean selected = i == task;
            navigationItems[i].setBackground(selected ? new Color(50, 91, 157) : new Color(22, 33, 54));
            navigationTitles[i].setForeground(selected ? Color.WHITE : new Color(225, 232, 243));
            navigationDescriptions[i].setForeground(selected ? new Color(224, 234, 248) : new Color(159, 174, 196));
        }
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
        JLabel hint = new JLabel("Use the Multithreaded Server page to start the server. For another PC, enter its LAN IP.");
        hint.setForeground(new Color(100, 112, 130));
        c.gridx = 0; c.gridy = 3; c.gridwidth = 4; fields.add(hint, c);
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
        connectButton.addActionListener(event -> connectChat(false));
        sendButton.addActionListener(event -> sendChat());
        chatInput.addActionListener(event -> sendChat());
        disconnect.addActionListener(event -> { if (chatClient != null) chatClient.disconnect(); });
        sendButton.setEnabled(false);
        return panel;
    }

    private JPanel buildServerTab() {
        JPanel panel = pagePanel();
        JPanel card = titledCard("TCP server", "This server uses a worker pool so multiple chat clients can connect at the same time.");
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 8));
        controls.add(new JLabel("TCP port"));
        controls.add(plainServerPort);
        JButton start = new JButton("Start TCP server");
        start.addActionListener(event -> startChatServer(false));
        controls.add(start);
        card.add(controls, BorderLayout.CENTER);
        JLabel note = new JLabel("Keep one server running on this port. Connect clients from this app or another computer on the LAN.");
        note.setForeground(new Color(100, 112, 130));
        card.add(note, BorderLayout.SOUTH);
        JPanel status = statusCard("SERVER STATUS", serverStatus);
        panel.add(card, BorderLayout.NORTH);
        panel.add(status, BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildTlsTab() {
        JPanel panel = pagePanel();
        JPanel secure = titledCard("Verified TLS connection", "TLS encrypts the existing chat protocol and checks the server certificate before connecting.");
        JPanel fields = new JPanel(new GridBagLayout());
        GridBagConstraints c = constraints();
        addField(fields, c, 0, 0, "Truststore", truststore);
        addField(fields, c, 0, 1, "Server port", tlsServerPort);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        JButton secureConnect = new JButton("Connect securely");
        secureConnect.addActionListener(event -> connectChat(true));
        JButton secureServer = new JButton("Start TLS chat server");
        secureServer.addActionListener(event -> startChatServer(true));
        buttons.add(secureConnect);
        buttons.add(secureServer);
        c.gridx = 0; c.gridy = 2; c.gridwidth = 4; fields.add(buttons, c);
        secure.add(fields, BorderLayout.CENTER);
        JLabel note = new JLabel("Set the same host, ID, username, and room on TCP Chat Client first. Demo certificate is for 127.0.0.1.");
        note.setForeground(new Color(100, 112, 130));
        secure.add(note, BorderLayout.SOUTH);
        panel.add(secure, BorderLayout.NORTH);
        panel.add(statusCard("SECURITY STATUS", tlsStatus), BorderLayout.CENTER);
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
        c.gridx = 0; c.gridy = 2; c.gridwidth = 4; form.add(announce, c);
        JLabel note = new JLabel("UDP is best-effort: heartbeats expire after 30 seconds. Do not send chat or private data over UDP.");
        c.gridx = 0; c.gridy = 3; c.gridwidth = 4; form.add(note, c);
        panel.add(form, BorderLayout.NORTH);
        presenceLog.setEditable(false);
        presenceLog.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        panel.add(new JScrollPane(presenceLog), BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildTransferTab() {
        JPanel panel = pagePanel();
        JPanel actions = new JPanel(new GridLayout(1, 2, 14, 0));
        JPanel receiveCard = titledCard("Receive files", "Run one receiver per port on this computer.");
        JPanel receiveControls = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        receiveControls.add(new JLabel("TCP port"));
        receiveControls.add(transferPort);
        startReceiverButton.addActionListener(event -> startFileReceiver());
        receiveControls.add(startReceiverButton);
        JButton openFolder = new JButton("Open received folder");
        openFolder.addActionListener(event -> openReceivedFolder());
        receiveControls.add(openFolder);
        receiveCard.add(receiveControls, BorderLayout.CENTER);
        actions.add(receiveCard);

        JPanel sendCard = titledCard("Send a file", "Choose a file and send it to the receiver over TCP using Java NIO.");
        JPanel sendControls = new JPanel(new GridBagLayout());
        GridBagConstraints c = constraints();
        addField(sendControls, c, 0, 0, "Receiver host", transferHost);
        JButton choose = new JButton("Choose file…");
        choose.addActionListener(event -> chooseFile());
        c.gridx = 0; c.gridy = 1; c.gridwidth = 1; sendControls.add(choose, c);
        c.gridx = 1; c.gridy = 1; c.gridwidth = 3; sendControls.add(selectedFileLabel, c);
        JButton transfer = new JButton("Send using Java NIO");
        transfer.addActionListener(event -> sendFile());
        c.gridx = 0; c.gridy = 2; c.gridwidth = 2; sendControls.add(transfer, c);
        sendCard.add(sendControls, BorderLayout.CENTER);
        actions.add(sendCard);

        JPanel receivedCard = titledCard("Received on this computer", "New files appear here after a successful transfer. Double-click a file to open it.");
        receivedFilesTable.setFillsViewportHeight(true);
        receivedFilesTable.setRowHeight(28);
        receivedFilesTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        receivedFilesTable.getTableHeader().setReorderingAllowed(false);
        receivedFilesTable.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2) openSelectedReceivedFile();
            }
        });
        receivedCard.add(new JScrollPane(receivedFilesTable), BorderLayout.CENTER);
        JButton refreshFiles = new JButton("Refresh");
        refreshFiles.addActionListener(event -> refreshReceivedFiles());
        JPanel listActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        listActions.add(refreshFiles);
        receivedCard.add(listActions, BorderLayout.SOUTH);

        JPanel center = new JPanel(new BorderLayout(0, 14));
        center.add(actions, BorderLayout.NORTH);
        center.add(receivedCard, BorderLayout.CENTER);
        panel.add(center, BorderLayout.CENTER);
        transferStatus.setBorder(new EmptyBorder(12, 2, 0, 2));
        panel.add(transferStatus, BorderLayout.SOUTH);
        receivedFilesRefreshTimer = new Timer(1500, event -> refreshReceivedFiles());
        receivedFilesRefreshTimer.start();
        refreshReceivedFiles();
        return panel;
    }

    private void connectChat(boolean secure) {
        final String host = chatHost.getText().trim();
        final int port;
        try { port = validPort(secure ? tlsServerPort.getText() : chatPort.getText()); }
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
                if (secure) {
                    Path trustPath = Path.of(truststore.getText().trim());
                    client.attachSocket(TlsClientSocketFactory.connect(host, port, trustPath, "changeit"));
                } else client.connect();
                client.identify(studentId.getText().trim(), username.getText().trim(), room.getText().trim());
                return null;
            }
            @Override protected void done() {
                try {
                    get();
                    chatStatus.setText(secure ? "TLS verified" : "TCP connected");
                    if (secure) tlsStatus.setText("TLS verified · encrypted chat connected to " + host + ":" + port);
                    sendButton.setEnabled(true);
                }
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

    private void startChatServer(boolean secure) {
        final int port;
        try { port = validPort(secure ? tlsServerPort.getText() : plainServerPort.getText()); }
        catch (IllegalArgumentException error) { showError(error.getMessage()); return; }
        try {
            ServerSocket server;
            JLabel status = secure ? tlsStatus : serverStatus;
            if (secure) {
                server = TlsServerSocketFactory.createServerSocket(port, Path.of("certs/server.keystore.p12"), "changeit");
                status.setText("TLS chat server listening on port " + port + ". Use TLS Security → Connect securely.");
            } else {
                server = new ServerSocket(port);
                status.setText("TCP chat server listening on port " + port + ". Clients can connect now.");
            }
            Thread thread = new Thread(() -> {
                try { TcpChatServer.serve(server); }
                catch (IOException error) { SwingUtilities.invokeLater(() -> status.setText("Server stopped: " + error.getMessage())); }
            }, "campus-connect-chat-server");
            thread.setDaemon(true);
            thread.start();
        } catch (IOException error) {
            JLabel status = secure ? tlsStatus : serverStatus;
            status.setText("Could not start on port " + port + ": " + error.getMessage());
            showError("Cannot start server. Port " + port + " may already be in use. " + error.getMessage());
        }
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
                try {
                    presenceLog.append("Online peers at " + host + ":" + port + ":\n");
                    var peers = get();
                    if (peers.isEmpty()) presenceLog.append("  (none yet)\n");
                    else peers.forEach(peer -> presenceLog.append("  " + peer + "\n"));
                } catch (InterruptedException error) { Thread.currentThread().interrupt(); }
                catch (ExecutionException error) { presenceLog.append("Presence request failed: " + error.getCause().getMessage() + "\n"); }
            }
        }.execute();
    }

    private void startFileReceiver() {
        if (receiverStartRequested) {
            transferStatus.setText("Receiver start was already requested in this window; only one receiver can use a port.");
            return;
        }
        final int port;
        try { port = validPort(transferPort.getText()); }
        catch (IllegalArgumentException error) { showError(error.getMessage()); return; }
        receiverStartRequested = true;
        startReceiverButton.setEnabled(false);
        startReceiverButton.setText("Starting…");
        transferStatus.setText("Starting receiver on port " + port + "…");
        Thread receiver = new Thread(() -> {
            try {
                NioFileTransferServer.serve("0.0.0.0", port, receivedDirectory);
            } catch (IOException error) {
                SwingUtilities.invokeLater(() -> {
                    receiverStartRequested = false;
                    startReceiverButton.setEnabled(true);
                    startReceiverButton.setText("Start receiver");
                    transferStatus.setText("Receiver could not start: " + error.getMessage()
                            + ". If another app window is receiving on this port, use that receiver instead.");
                });
            }
        }, "campus-connect-nio-file-receiver");
        receiver.setDaemon(true);
        receiver.start();
    }

    private void chooseFile() {
        JFileChooser chooser = new JFileChooser();
        if (chooser.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) {
            selectedFile = chooser.getSelectedFile();
            selectedFileLabel.setText(selectedFile.getName());
            selectedFileLabel.setToolTipText(selectedFile.getAbsolutePath());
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
                return "Sent " + result.fileName() + " (" + result.fileSize() + " bytes) · Transfer ID " + result.transferId();
            }
            @Override protected void done() {
                try { transferStatus.setText(get()); refreshReceivedFiles(); }
                catch (InterruptedException error) { Thread.currentThread().interrupt(); transferStatus.setText("Transfer interrupted."); }
                catch (ExecutionException error) { transferStatus.setText("Transfer failed: " + error.getCause().getMessage()); }
            }
        }.execute();
    }

    private void refreshReceivedFiles() {
        SwingUtilities.invokeLater(() -> {
            receivedFilesModel.setRowCount(0);
            if (!Files.isDirectory(receivedDirectory)) return;
            try (var files = Files.list(receivedDirectory)) {
                files.filter(Files::isRegularFile)
                        .filter(path -> !path.getFileName().toString().endsWith(".part"))
                        .sorted((left, right) -> {
                            try { return Files.getLastModifiedTime(right).compareTo(Files.getLastModifiedTime(left)); }
                            catch (IOException ignored) { return left.getFileName().toString().compareToIgnoreCase(right.getFileName().toString()); }
                        })
                        .forEach(path -> {
                            try {
                                long bytes = Files.size(path);
                                FileTime modified = Files.getLastModifiedTime(path);
                                receivedFilesModel.addRow(new Object[]{path.getFileName().toString(), readableSize(bytes),
                                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date(modified.toMillis()))});
                            } catch (IOException ignored) {
                                // A file may be in the middle of being written or removed by the user.
                            }
                        });
            } catch (IOException error) {
                transferStatus.setText("Could not refresh received files: " + error.getMessage());
            }
        });
    }

    private void openReceivedFolder() {
        try {
            Files.createDirectories(receivedDirectory);
            if (!Desktop.isDesktopSupported()) throw new IOException("Desktop folder opening is unavailable on this system.");
            Desktop.getDesktop().open(receivedDirectory.toAbsolutePath().normalize().toFile());
        } catch (IOException error) {
            transferStatus.setText("Could not open received folder: " + error.getMessage());
        }
    }

    private void openSelectedReceivedFile() {
        int row = receivedFilesTable.getSelectedRow();
        if (row < 0) return;
        String name = String.valueOf(receivedFilesModel.getValueAt(receivedFilesTable.convertRowIndexToModel(row), 0));
        Path file = receivedDirectory.resolve(name).normalize();
        try {
            if (!file.getParent().equals(receivedDirectory.toAbsolutePath().normalize())
                    && !file.getParent().equals(receivedDirectory.normalize())) {
                throw new IOException("Invalid file path.");
            }
            if (Files.isRegularFile(file) && Desktop.isDesktopSupported()) Desktop.getDesktop().open(file.toFile());
        } catch (IOException error) {
            transferStatus.setText("Could not open file: " + error.getMessage());
        }
    }

    private static String readableSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private static JPanel pagePanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 14));
        panel.setOpaque(false);
        return panel;
    }

    private static JPanel titledCard(String title, String description) {
        JPanel card = new JPanel(new BorderLayout(0, 12));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(218, 225, 235)),
                new EmptyBorder(14, 16, 14, 16)));
        JLabel titleLabel = new JLabel(title);
        titleLabel.setFont(titleLabel.getFont().deriveFont(Font.BOLD, 16f));
        JLabel descriptionLabel = new JLabel(description);
        descriptionLabel.setForeground(new Color(100, 112, 130));
        JPanel heading = new JPanel(new GridLayout(2, 1, 0, 5));
        heading.setOpaque(false);
        heading.add(titleLabel);
        heading.add(descriptionLabel);
        card.add(heading, BorderLayout.NORTH);
        return card;
    }

    private static JPanel statusCard(String eyebrow, JLabel status) {
        JPanel card = titledCard(eyebrow, "");
        status.setBorder(new EmptyBorder(8, 0, 8, 0));
        status.setFont(status.getFont().deriveFont(14f));
        card.add(status, BorderLayout.CENTER);
        return card;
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
