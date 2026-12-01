package com.campusconnect.client.ui;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** Right-hand panel: send a file to a classmate (with progress) and browse files you have received. */
final class FilesPanel extends JPanel {
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ENGLISH);
    private static final long MAX_BYTES = 25L * 1024 * 1024;

    private final AppSession session;
    private final Toasts toasts;
    private final JLabel chosen = Theme.label("No file chosen", Font.PLAIN, 13f, Theme.mutedText());
    private final JComboBox<String> recipient = new JComboBox<>();
    private final JTextField port = new JTextField(String.valueOf(LocalServers.FILE_PORT), 5);
    private final JProgressBar progress = new JProgressBar();
    private final JButton send = Theme.primary("Send file");
    private final DefaultListModel<Path> received = new DefaultListModel<>();
    private final JList<Path> receivedList = new JList<>(received);
    private final JLabel receivingStatus = Theme.label("", Font.PLAIN, 12f, Theme.mutedText());
    private final JCheckBox accept = new JCheckBox("Accept incoming files");
    private Path file;
    private boolean sending;

    FilesPanel(AppSession session, Toasts toasts, Runnable onClose) {
        super(new BorderLayout());
        this.session = session;
        this.toasts = toasts;
        setBackground(Theme.background());
        setPreferredSize(new Dimension(330, 0));
        setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, Theme.border()));

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.border()),
                BorderFactory.createEmptyBorder(14, 18, 14, 10)));
        header.add(Theme.label("Files", Font.BOLD, 17f, Theme.text()), BorderLayout.WEST);
        JButton close = Theme.secondary("Close");
        close.putClientProperty("JButton.buttonType", "borderless");
        close.addActionListener(e -> onClose.run());
        header.add(close, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setBorder(BorderFactory.createEmptyBorder(14, 18, 14, 18));

        body.add(section("Send a file"));
        body.add(dropZone());
        body.add(gap(10));
        body.add(left(Theme.label("Send to", Font.BOLD, 12f, Theme.text())));
        body.add(gap(4));
        recipient.setEditable(true);
        recipient.setToolTipText("Pick someone online, or type an IP address");
        JPanel to = new JPanel(new BorderLayout(6, 0));
        to.setOpaque(false);
        to.add(recipient, BorderLayout.CENTER);
        port.setToolTipText("Their receiving port (usually " + LocalServers.FILE_PORT + ")");
        to.add(port, BorderLayout.EAST);
        body.add(left(to));
        body.add(gap(10));
        progress.setStringPainted(true);
        progress.setString("");
        progress.setPreferredSize(new Dimension(0, 18));
        progress.setVisible(false);
        body.add(left(progress));
        body.add(gap(10));
        send.addActionListener(e -> sendFile());
        body.add(left(send));

        body.add(gap(22));
        body.add(section("Received files"));
        accept.setSelected(true);
        accept.setOpaque(false);
        accept.addActionListener(e -> toggleReceiving());
        body.add(left(accept));
        body.add(left(receivingStatus));
        body.add(gap(6));
        receivedList.setCellRenderer((list, path, index, selected, focus) -> receivedRow(path, selected));
        receivedList.setBackground(Theme.background());
        receivedList.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) { if (e.getClickCount() == 2) open(receivedList.getSelectedValue()); }
        });
        JScrollPane receivedScroll = new JScrollPane(receivedList);
        receivedScroll.setBorder(BorderFactory.createLineBorder(Theme.border()));
        receivedScroll.setPreferredSize(new Dimension(0, 200));
        body.add(left(receivedScroll));
        body.add(gap(8));
        JPanel actions = new JPanel(new GridLayout(1, 2, 8, 0));
        actions.setOpaque(false);
        JButton openButton = Theme.secondary("Open");
        openButton.addActionListener(e -> open(receivedList.getSelectedValue()));
        JButton folderButton = Theme.secondary("Show folder");
        folderButton.addActionListener(e -> openFolder());
        actions.add(openButton);
        actions.add(folderButton);
        body.add(left(actions));

        JScrollPane scroll = new JScrollPane(body);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(Theme.background());
        add(scroll, BorderLayout.CENTER);
        refreshReceived();
        updateReceivingStatus();
    }

    private JComponent dropZone() {
        JPanel zone = new JPanel(new BorderLayout(0, 6)) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Theme.isDark() ? Theme.NAVY : Theme.LIGHT_GREY);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
                g2.setColor(Theme.TEAL);
                g2.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[] { 6f, 5f }, 0f));
                g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 14, 14);
                g2.dispose();
            }
        };
        zone.setOpaque(false);
        zone.setBorder(BorderFactory.createEmptyBorder(16, 14, 16, 14));
        JLabel prompt = Theme.label("Drop a file here", Font.BOLD, 14f, Theme.text());
        prompt.setHorizontalAlignment(SwingConstants.CENTER);
        JButton browse = Theme.secondary("Browse…");
        JPanel center = new JPanel(new FlowLayout(FlowLayout.CENTER));
        center.setOpaque(false);
        center.add(browse);
        chosen.setHorizontalAlignment(SwingConstants.CENTER);
        chosen.putClientProperty("html.disable", Boolean.TRUE);
        zone.add(prompt, BorderLayout.NORTH);
        zone.add(center, BorderLayout.CENTER);
        zone.add(chosen, BorderLayout.SOUTH);
        browse.addActionListener(e -> browse());
        zone.setTransferHandler(new TransferHandler() {
            @Override public boolean canImport(TransferSupport support) { return support.isDataFlavorSupported(DataFlavor.javaFileListFlavor); }
            @Override public boolean importData(TransferSupport support) {
                try {
                    @SuppressWarnings("unchecked")
                    List<File> files = (List<File>) support.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                    if (!files.isEmpty()) choose(files.get(0).toPath());
                    return true;
                } catch (Exception error) {
                    return false;
                }
            }
        });
        zone.setAlignmentX(LEFT_ALIGNMENT);
        zone.setMaximumSize(new Dimension(Integer.MAX_VALUE, 130));
        return zone;
    }

    /** Prepares the panel to send to a particular person (from a private chat). */
    void prepareFor(AppSession.Person person) {
        if (person != null && person.ip() != null) recipient.setSelectedItem(label(person));
    }

    void setPeople(List<AppSession.Person> people) {
        Object typed = recipient.getEditor().getItem();
        recipient.removeAllItems();
        for (AppSession.Person person : people) if (person.ip() != null) recipient.addItem(label(person));
        if (typed != null && !typed.toString().isBlank()) recipient.setSelectedItem(typed);
    }

    void browse() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Choose a file to send");
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) choose(chooser.getSelectedFile().toPath());
    }

    void refreshReceived() {
        Path selected = receivedList.getSelectedValue();
        received.clear();
        AppSession.receivedFiles().forEach(received::addElement);
        if (selected != null) receivedList.setSelectedValue(selected, true);
    }

    void updateReceivingStatus() {
        int p = session.filePort();
        accept.setSelected(p > 0);
        receivingStatus.setText(p > 0 ? "Others can send to you on port " + p + "." : "You're not receiving files.");
    }

    private void choose(Path path) {
        try {
            long size = Files.size(path);
            if (!Files.isRegularFile(path)) { toasts.error("That isn't a file."); return; }
            if (size > MAX_BYTES) { toasts.error("Files can be up to 25 MB. \"" + path.getFileName() + "\" is " + humanSize(size) + "."); return; }
            file = path;
            chosen.setText(path.getFileName() + "  ·  " + humanSize(size));
            chosen.setForeground(Theme.text());
            progress.setVisible(false);
        } catch (IOException error) {
            toasts.error("Can't read that file: " + error.getMessage());
        }
    }

    private void sendFile() {
        if (sending) return;
        if (file == null) { toasts.error("Choose a file to send first."); return; }
        String target = recipient.getEditor().getItem() == null ? "" : recipient.getEditor().getItem().toString().trim();
        String host = target.contains("—") ? target.substring(target.lastIndexOf('—') + 1).trim() : target;
        if (host.isEmpty()) { toasts.error("Choose who to send to, or type their IP address."); return; }
        int targetPort;
        try { targetPort = Validation.port(port.getText()); }
        catch (IllegalArgumentException error) { toasts.error(error.getMessage()); return; }
        long size;
        try { size = Files.size(file); } catch (IOException error) { toasts.error("Can't read the file any more."); return; }

        sending = true;
        send.setEnabled(false);
        send.setText("Sending…");
        progress.setMaximum(1000);
        progress.setValue(0);
        progress.setString("0%");
        progress.setVisible(true);
        Path sendingFile = file;
        session.sendFile(sendingFile, host, targetPort,
                bytes -> {
                    int permille = size == 0 ? 1000 : (int) (bytes * 1000 / size);
                    progress.setValue(permille);
                    progress.setString((permille / 10) + "%");
                },
                problem -> {
                    sending = false;
                    send.setEnabled(true);
                    send.setText("Send file");
                    if (problem == null) {
                        progress.setValue(1000);
                        progress.setString("Sent");
                        toasts.success("Sent " + sendingFile.getFileName() + ".");
                    } else {
                        progress.setString("Failed");
                        toasts.error(problem);
                    }
                });
    }

    private void toggleReceiving() {
        if (accept.isSelected()) session.startFileReceiver(); else session.stopFileReceiver();
        updateReceivingStatus();
    }

    private void open(Path path) {
        if (path == null) { toasts.info("Select a received file first."); return; }
        try { Desktop.getDesktop().open(path.toFile()); }
        catch (Exception error) { toasts.error("Couldn't open " + path.getFileName() + "."); }
    }

    private void openFolder() {
        try {
            Files.createDirectories(LocalServers.RECEIVED_FILES);
            Desktop.getDesktop().open(LocalServers.RECEIVED_FILES.toAbsolutePath().toFile());
        } catch (Exception error) {
            toasts.error("Couldn't open the received-files folder.");
        }
    }

    private JComponent receivedRow(Path path, boolean selected) {
        JPanel row = new JPanel(new GridLayout(2, 1));
        row.setBackground(selected ? Theme.LIGHT_TEAL : Theme.background());
        row.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        Color ink = selected ? Theme.NAVY : Theme.text();
        JLabel name = new JLabel();
        name.putClientProperty("html.disable", Boolean.TRUE);
        name.setText(path.getFileName().toString());
        name.setFont(Theme.font(Font.BOLD, 13f));
        name.setForeground(ink);
        String detail;
        try {
            detail = humanSize(Files.size(path)) + "  ·  "
                    + WHEN.format(Instant.ofEpochMilli(Files.getLastModifiedTime(path).toMillis()).atZone(ZoneId.systemDefault()));
        } catch (IOException error) {
            detail = "";
        }
        JLabel info = Theme.label(detail, Font.PLAIN, 11f, selected ? Theme.NAVY : Theme.mutedText());
        row.add(name);
        row.add(info);
        return row;
    }

    private static String label(AppSession.Person person) { return person.name() + " — " + person.ip(); }

    static String humanSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.ENGLISH, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.ENGLISH, "%.1f MB", bytes / (1024.0 * 1024));
    }

    private static JComponent section(String text) {
        JLabel label = Theme.label(text, Font.BOLD, 14f, Theme.text());
        label.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));
        return left(label);
    }

    private static JComponent left(JComponent component) {
        component.setAlignmentX(LEFT_ALIGNMENT);
        if (!(component instanceof JLabel)) {
            component.setMaximumSize(new Dimension(Integer.MAX_VALUE, component.getPreferredSize().height));
        }
        return component;
    }

    private static Component gap(int height) { return Box.createVerticalStrut(height); }
}
