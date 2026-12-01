package com.campusconnect.client.ui;

import com.campusconnect.files.nio.TransferMetadata;

import javax.swing.*;
import javax.swing.event.MenuEvent;
import javax.swing.event.MenuListener;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.prefs.Preferences;

/**
 * The main Campus Connect window. Holds the conversation state and wires the session's network
 * events to the sidebar, the chat view and the files panel. All methods run on the event thread.
 */
final class MainWindow implements AppSession.Listener {
    private static final Preferences PREFS = Preferences.userNodeForPackage(MainWindow.class);

    private final JFrame frame = new JFrame("Campus Connect");
    private final LocalServers servers = new LocalServers();
    private final AppSession session = new AppSession(servers, this);
    private final NetworkLogWindow networkLog = new NetworkLogWindow();
    private final Toasts toasts = new Toasts(frame.getRootPane());

    private final Map<String, List<ChatView.Msg>> conversations = new LinkedHashMap<>();
    private final Map<String, Integer> unread = new HashMap<>();
    private final Set<String> rooms = new LinkedHashSet<>(List.of("lobby"));
    private final Map<String, AppSession.Person> peopleById = new LinkedHashMap<>();
    private final Map<String, String> dmNames = new HashMap<>();
    private List<AppSession.Person> people = List.of();
    private String currentKey = "room:lobby";
    private String currentRoom = "lobby";
    private AppSession.State state = AppSession.State.OFFLINE;
    private String stateText = "Offline";

    private Sidebar sidebar;
    private ChatView chatView;
    private FilesPanel filesPanel;
    private JPanel content;
    private boolean filesVisible;

    MainWindow() {
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.setMinimumSize(new Dimension(940, 620));
        frame.setSize(1180, 760);
        frame.setLocationRelativeTo(null);
        frame.setIconImage(iconImage());
        frame.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { quit(); }
        });
        frame.getRootPane().addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) { frame.getRootPane().getLayeredPane().repaint(); }
        });
        Theme.navyTitleBar(frame.getRootPane());
        buildUi();
        frame.setJMenuBar(menuBar());
        KeyStroke toggleFiles = KeyStroke.getKeyStroke(KeyEvent.VK_F, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx());
        frame.getRootPane().registerKeyboardAction(e -> toggleFiles(), toggleFiles, JComponent.WHEN_IN_FOCUSED_WINDOW);
    }

    /** Shows the join screen, then the main window. Exits if the user closes the join screen. */
    void start() {
        if (!new JoinDialog(frame, session).showAndJoin()) {
            session.shutdown();
            frame.dispose();
            System.exit(0);
            return;
        }
        applyProfile();
        frame.setVisible(true);
        toasts.success("Welcome, " + session.profile().name() + "! You're in #lobby.");
    }

    // ------------------------------------------------------------------ layout

    private void buildUi() {
        sidebar = new Sidebar(this::openRoom, this::openPrivate, this::askJoinRoom);
        chatView = new ChatView(this::sendMessage, this::attachFile, this::toggleFiles);
        filesPanel = new FilesPanel(session, toasts, this::toggleFiles);
        content = new JPanel(new BorderLayout());
        content.setBackground(Theme.background());
        content.add(sidebar, BorderLayout.WEST);
        content.add(chatView, BorderLayout.CENTER);
        if (filesVisible) content.add(filesPanel, BorderLayout.EAST);
        frame.setContentPane(content);

        if (session.profile() != null) applyProfile();
        sidebar.setRooms(new ArrayList<>(rooms));
        sidebar.setPeople(people);
        filesPanel.setPeople(people);
        chatView.setConnection(state, stateText, tlsTooltip());
        sidebar.setOnline(state == AppSession.State.CONNECTED, stateText);
        show(currentKey);
        frame.revalidate();
        frame.repaint();
    }

    private void applyProfile() {
        AppSession.Profile profile = session.profile();
        sidebar.setProfile(profile.name(), profile.studentId());
        frame.setTitle("Campus Connect — " + profile.name() + (servers.isChatRunning() ? "  (hosting)" : ""));
    }

    private void toggleFiles() {
        filesVisible = !filesVisible;
        if (filesVisible) {
            filesPanel.refreshReceived();
            filesPanel.updateReceivingStatus();
            content.add(filesPanel, BorderLayout.EAST);
        } else {
            content.remove(filesPanel);
        }
        content.revalidate();
        content.repaint();
    }

    private void attachFile() {
        if (!filesVisible) toggleFiles();
        if (currentKey.startsWith("dm:")) filesPanel.prepareFor(peopleById.get(currentKey.substring(3)));
        filesPanel.browse();
    }

    // ------------------------------------------------------------------ conversations

    private void openRoom(String room) {
        if (room.equals(currentRoom)) { show("room:" + room); return; }
        session.joinRoom(room);
    }

    private void openPrivate(AppSession.Person person) {
        dmNames.put(person.studentId(), person.name());
        show("dm:" + person.studentId());
    }

    private void askJoinRoom() {
        String room = (String) JOptionPane.showInputDialog(frame,
                "Enter a room name. If nobody is in it yet, it will be created.\nLetters, numbers, _ and - only.",
                "Join a room", JOptionPane.PLAIN_MESSAGE, null, null, "");
        if (room == null) return;
        room = room.trim().toLowerCase();
        String problem = Validation.roomError(room);
        if (problem != null) { toasts.error(problem); return; }
        openRoom(room);
    }

    private void show(String key) {
        currentKey = key;
        unread.remove(key);
        List<ChatView.Msg> history = conversations.computeIfAbsent(key, k -> new ArrayList<>());
        if (key.startsWith("room:")) {
            String room = key.substring(5);
            chatView.showConversation("# " + room, "Room · everyone here sees your messages", "Message #" + room, history);
        } else {
            String id = key.substring(3);
            String name = dmNames.getOrDefault(id, id);
            AppSession.Person person = peopleById.get(id);
            String detail = "Private chat · " + id + (person == null ? " · offline" : "");
            chatView.showConversation(name, detail, "Message " + name + " privately", history);
        }
        sidebar.setActive(key, Map.copyOf(unread));
    }

    private void sendMessage(String text) {
        if (text.length() > 2000) { toasts.error("Messages can be up to 2000 characters."); return; }
        if (state != AppSession.State.CONNECTED) { toasts.error("You're offline. Use Connection → Reconnect."); return; }
        if (currentKey.startsWith("room:")) session.sendRoomMessage(text);
        else session.sendPrivate(currentKey.substring(3), text);
        add(currentKey, new ChatView.Msg(ChatView.Kind.OWN, session.profile().name(), text, LocalTime.now()));
    }

    private void add(String key, ChatView.Msg msg) {
        conversations.computeIfAbsent(key, k -> new ArrayList<>()).add(msg);
        if (key.equals(currentKey)) {
            chatView.append(msg);
        } else if (msg.kind() != ChatView.Kind.SYSTEM) {
            unread.merge(key, 1, Integer::sum);
            sidebar.setActive(currentKey, Map.copyOf(unread));
        }
    }

    // ------------------------------------------------------------------ session events

    @Override public void onState(AppSession.State newState, String detail) {
        state = newState;
        stateText = switch (newState) {
            case CONNECTED -> session.tlsInfo() != null ? "Online · secure" : "Online";
            case CONNECTING -> "Connecting…";
            case OFFLINE -> "Offline";
        };
        chatView.setConnection(newState, stateText, tlsTooltip());
        sidebar.setOnline(newState == AppSession.State.CONNECTED, stateText);
        if (newState == AppSession.State.OFFLINE) {
            people = List.of();
            peopleById.clear();
            sidebar.setPeople(people);
        }
    }

    @Override public void onRoomMessage(String room, String senderName, String text, LocalTime time) {
        rooms.add(room);
        add("room:" + room, new ChatView.Msg(ChatView.Kind.OTHER, senderName, text, time));
    }

    @Override public void onPrivateMessage(String fromId, String fromName, String text, LocalTime time) {
        dmNames.put(fromId, fromName);
        String key = "dm:" + fromId;
        add(key, new ChatView.Msg(ChatView.Kind.OTHER, fromName, text, time));
        if (!key.equals(currentKey)) toasts.info(fromName + ": " + (text.length() > 80 ? text.substring(0, 80) + "…" : text));
    }

    @Override public void onSystem(String room, String text) {
        if (room == null) return;
        add("room:" + room, new ChatView.Msg(ChatView.Kind.SYSTEM, "", text, LocalTime.now()));
    }

    @Override public void onRoomJoined(String room) {
        currentRoom = room;
        rooms.add(room);
        sidebar.setRooms(new ArrayList<>(rooms));
        show("room:" + room);
    }

    @Override public void onPeople(List<AppSession.Person> online) {
        String me = session.profile() == null ? "" : session.profile().studentId();
        List<AppSession.Person> others = new ArrayList<>();
        peopleById.clear();
        for (AppSession.Person person : online) {
            if (person.studentId().equals(me)) continue;
            others.add(person);
            peopleById.put(person.studentId(), person);
            dmNames.put(person.studentId(), person.name());
        }
        people = others;
        sidebar.setPeople(people);
        filesPanel.setPeople(people);
    }

    @Override public void onRooms(List<String> active) {
        Set<String> merged = new LinkedHashSet<>(List.of("lobby"));
        merged.addAll(active);
        merged.add(currentRoom);
        merged.addAll(rooms);
        if (!merged.equals(rooms)) {
            rooms.clear();
            rooms.addAll(merged);
            sidebar.setRooms(new ArrayList<>(rooms));
        }
    }

    @Override public void onFileReceived(TransferMetadata metadata) {
        toasts.success("Received " + metadata.fileName() + " (" + FilesPanel.humanSize(metadata.fileSize()) + "). Open it from Files.");
        filesPanel.refreshReceived();
    }

    @Override public void onProblem(String friendlyMessage) { toasts.error(friendlyMessage); }

    @Override public void onLog(String line) { networkLog.append(line); }

    // ------------------------------------------------------------------ menus

    private JMenuBar menuBar() {
        JMenuBar bar = new JMenuBar();

        JMenu connection = new JMenu("Connection");
        JMenuItem disconnect = new JMenuItem("Disconnect");
        disconnect.addActionListener(e -> { session.disconnect(); toasts.info("You're now offline."); });
        JMenuItem reconnect = new JMenuItem("Reconnect…");
        reconnect.addActionListener(e -> reconnect());
        JMenuItem quit = new JMenuItem("Quit");
        quit.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_Q, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx()));
        quit.addActionListener(e -> quit());
        connection.add(reconnect);
        connection.add(disconnect);
        connection.addSeparator();
        connection.add(quit);
        connection.addMenuListener(onOpen(() -> {
            disconnect.setEnabled(state == AppSession.State.CONNECTED);
            reconnect.setEnabled(state == AppSession.State.OFFLINE);
        }));

        JMenu view = new JMenu("View");
        JCheckBoxMenuItem dark = new JCheckBoxMenuItem("Dark theme", Theme.isDark());
        dark.addActionListener(e -> switchTheme(dark.isSelected()));
        JMenuItem files = new JMenuItem("Files panel");
        files.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_F, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx()));
        files.addActionListener(e -> toggleFiles());
        JMenuItem details = new JMenuItem("Network details…");
        details.addActionListener(e -> networkLog.show(frame));
        view.add(dark);
        view.add(files);
        view.addSeparator();
        view.add(details);

        JMenu host = new JMenu("Server");
        JCheckBoxMenuItem chat = new JCheckBoxMenuItem("Host chat server (TCP " + LocalServers.CHAT_PORT + ")");
        JCheckBoxMenuItem presence = new JCheckBoxMenuItem("Host presence service (UDP " + LocalServers.PRESENCE_PORT + ")");
        JCheckBoxMenuItem receive = new JCheckBoxMenuItem("Receive files (NIO)");
        chat.addActionListener(e -> toggleServer(chat.isSelected(), () -> servers.startChat(session.profile() != null && session.profile().tls(), this::onLog), servers::stopChat, "Chat server"));
        presence.addActionListener(e -> toggleServer(presence.isSelected(), () -> servers.startPresence(this::onLog), servers::stopPresence, "Presence service"));
        receive.addActionListener(e -> {
            if (receive.isSelected()) session.startFileReceiver(); else session.stopFileReceiver();
            filesPanel.updateReceivingStatus();
            toasts.info(receive.isSelected() ? "Receiving files on port " + session.filePort() + "." : "Stopped receiving files.");
        });
        JMenuItem howTo = new JMenuItem("How others can join…");
        howTo.addActionListener(e -> showJoinHelp());
        host.add(chat);
        host.add(presence);
        host.add(receive);
        host.addSeparator();
        host.add(howTo);
        host.addMenuListener(onOpen(() -> {
            chat.setSelected(servers.isChatRunning());
            chat.setText("Host chat server (" + (servers.isChatTls() ? "TLS" : "TCP") + " " + LocalServers.CHAT_PORT + ")");
            presence.setSelected(servers.isPresenceRunning());
            receive.setSelected(servers.isFilesRunning());
        }));

        JMenu help = new JMenu("Help");
        JMenuItem guide = new JMenuItem("Getting started");
        guide.addActionListener(e -> showGettingStarted());
        JMenuItem about = new JMenuItem("About Campus Connect");
        about.addActionListener(e -> JOptionPane.showMessageDialog(frame,
                "Campus Connect\nNetwork Programming group project\n\nTCP chat · concurrent server · UDP presence · NIO file transfer · TLS",
                "About", JOptionPane.PLAIN_MESSAGE, Icons.logo(48)));
        help.add(guide);
        help.add(about);

        bar.add(connection);
        bar.add(view);
        bar.add(host);
        bar.add(help);
        Theme.navyMenuBar(bar);
        return bar;
    }

    private interface ServerAction { void run() throws IOException; }

    private void toggleServer(boolean start, ServerAction starter, Runnable stopper, String name) {
        if (!start) { stopper.run(); toasts.info(name + " stopped."); applyProfileIfAny(); return; }
        try { starter.run(); toasts.success(name + " started."); }
        catch (IOException error) { toasts.error(name + " couldn't start: " + AppSession.friendly(error, "this computer", 0)); }
        applyProfileIfAny();
    }

    private void applyProfileIfAny() { if (session.profile() != null) applyProfile(); }

    private void reconnect() {
        if (new JoinDialog(frame, session).showAndJoin()) {
            conversations.clear();
            unread.clear();
            currentRoom = "lobby";
            currentKey = "room:lobby";
            applyProfile();
            show(currentKey);
            toasts.success("Reconnected as " + session.profile().name() + ".");
        }
    }

    private void switchTheme(boolean dark) {
        PREFS.putBoolean("dark", dark);
        Theme.switchTo(dark);
        JMenuBar bar = menuBar();
        buildUi();
        frame.setJMenuBar(bar);
        SwingUtilities.updateComponentTreeUI(frame);
        Theme.navyMenuBar(bar);
        Theme.navyTitleBar(frame.getRootPane());
        networkLog.close();
    }

    static boolean prefersDark() { return PREFS.getBoolean("dark", false); }

    private void showGettingStarted() {
        JOptionPane.showMessageDialog(frame, """
                Chat: pick a room on the left, or press + to join or create one.
                Private messages: click a person under Online now.
                Files: press Files (Ctrl+F), drop a file, choose who gets it, then Send.
                Secure chat: tick "Secure connection (TLS)" when you join.
                Network details: View → Network details shows what each protocol is doing.""",
                "Getting started", JOptionPane.PLAIN_MESSAGE);
    }

    private void showJoinHelp() {
        String ips = localAddresses();
        JOptionPane.showMessageDialog(frame,
                "Others on the same Wi-Fi can join this computer at:\n\n" + ips
                        + "\nThey can also press \"Find on LAN\" on the join screen.\n"
                        + "Allow TCP " + LocalServers.CHAT_PORT + ", UDP " + LocalServers.PRESENCE_PORT
                        + " and TCP " + LocalServers.FILE_PORT + " through the firewall.",
                "How others can join", JOptionPane.PLAIN_MESSAGE);
    }

    private static String localAddresses() {
        StringBuilder out = new StringBuilder();
        try {
            for (var nic : java.util.Collections.list(java.net.NetworkInterface.getNetworkInterfaces())) {
                if (!nic.isUp() || nic.isLoopback() || nic.isVirtual()) continue;
                for (var address : java.util.Collections.list(nic.getInetAddresses())) {
                    if (address instanceof java.net.Inet4Address) out.append("   ").append(address.getHostAddress())
                            .append("   (").append(nic.getDisplayName()).append(")\n");
                }
            }
        } catch (java.net.SocketException ignored) { }
        return out.length() == 0 ? "   (no network address found)\n" : out.toString();
    }

    private static MenuListener onOpen(Runnable action) {
        return new MenuListener() {
            @Override public void menuSelected(MenuEvent e) { action.run(); }
            @Override public void menuDeselected(MenuEvent e) { }
            @Override public void menuCanceled(MenuEvent e) { }
        };
    }

    private String tlsTooltip() {
        var info = session.tlsInfo();
        return info == null ? null : "Encrypted with " + info.protocol() + " · " + info.cipherSuite();
    }

    private void quit() {
        session.shutdown();
        networkLog.close();
        frame.dispose();
        System.exit(0);
    }

    private static Image iconImage() {
        int size = 64;
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(size, size, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        Icons.logo(size).paintIcon(null, g, 0, 0);
        g.dispose();
        return image;
    }
}
