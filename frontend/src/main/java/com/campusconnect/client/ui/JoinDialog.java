package com.campusconnect.client.ui;

import com.campusconnect.presence.udp.UdpPresenceClient;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.net.InetSocketAddress;
import java.util.Optional;
import java.util.prefs.Preferences;

/** First screen: who you are and where the campus server is. Remembers the last values. */
final class JoinDialog extends JDialog {
    private static final Preferences PREFS = Preferences.userNodeForPackage(JoinDialog.class);

    private final JTextField studentId = field(PREFS.get("studentId", ""));
    private final JTextField name = field(PREFS.get("name", ""));
    private final JTextField host = field(PREFS.get("host", "127.0.0.1"));
    private final JCheckBox tls = new JCheckBox("Secure connection (TLS)", PREFS.getBoolean("tls", false));
    private final JCheckBox hostServers = new JCheckBox("Host the campus server on this computer", PREFS.getBoolean("hostServers", true));
    private final JLabel idError = error();
    private final JLabel nameError = error();
    private final JLabel hostError = error();
    private final JLabel formError = error();
    private final JButton join = Theme.primary("Join Campus Connect");
    private final JButton findOnLan = Theme.secondary("Find on LAN");
    private final AppSession session;
    private boolean joined;

    JoinDialog(Frame owner, AppSession session) {
        super(owner, "Campus Connect", true);
        this.session = session;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(false);
        Theme.navyTitleBar(getRootPane());

        JPanel root = new JPanel(new BorderLayout());
        root.add(brandPanel(), BorderLayout.WEST);
        root.add(formPanel(), BorderLayout.CENTER);
        setContentPane(root);
        getRootPane().setDefaultButton(join);
        pack();
        setLocationRelativeTo(owner);

        DocumentListener revalidate = new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { validateFields(false); }
            @Override public void removeUpdate(DocumentEvent e) { validateFields(false); }
            @Override public void changedUpdate(DocumentEvent e) { validateFields(false); }
        };
        studentId.getDocument().addDocumentListener(revalidate);
        name.getDocument().addDocumentListener(revalidate);
        host.getDocument().addDocumentListener(revalidate);
        hostServers.addActionListener(e -> { if (hostServers.isSelected()) host.setText("127.0.0.1"); });
        join.addActionListener(e -> attemptJoin());
        findOnLan.addActionListener(e -> findServer());
    }

    /** Shows the dialog and returns true once the user is connected. */
    boolean showAndJoin() {
        setVisible(true);
        return joined;
    }

    private JPanel brandPanel() {
        JPanel brand = new JPanel(new GridBagLayout());
        brand.setBackground(Theme.NAVY);
        brand.setPreferredSize(new Dimension(300, 0));
        JPanel inner = new JPanel();
        inner.setOpaque(false);
        inner.setLayout(new BoxLayout(inner, BoxLayout.Y_AXIS));
        JLabel logo = new JLabel(Icons.logo(56));
        JLabel title = Theme.label("Campus Connect", Font.BOLD, 26f, Theme.LIGHT_GREY);
        JLabel tagline = Theme.label("<html>Chat, see who's online and<br>share files with classmates.</html>",
                Font.PLAIN, 14f, Theme.LIGHT_TEAL);
        for (JComponent c : new JComponent[] { logo, title, tagline }) c.setAlignmentX(LEFT_ALIGNMENT);
        inner.add(logo);
        inner.add(Box.createVerticalStrut(18));
        inner.add(title);
        inner.add(Box.createVerticalStrut(8));
        inner.add(tagline);
        brand.add(inner);
        return brand;
    }

    private JPanel formPanel() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(32, 36, 28, 36));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0; c.fill = GridBagConstraints.HORIZONTAL; c.weightx = 1; c.anchor = GridBagConstraints.WEST;

        c.gridy = 0; c.insets = new Insets(0, 0, 4, 0);
        form.add(Theme.label("Join your campus", Font.BOLD, 20f, Theme.text()), c);
        c.gridy++; c.insets = new Insets(0, 0, 18, 0);
        form.add(Theme.label("Your details are only shared with people on this server.", Font.PLAIN, 13f, Theme.mutedText()), c);

        addField(form, c, "Student ID", studentId, idError, "e.g. 234211K");
        addField(form, c, "Display name", name, nameError, "How classmates will see you");

        c.gridy++; c.insets = new Insets(6, 0, 4, 0);
        form.add(Theme.label("Server address", Font.BOLD, 13f, Theme.text()), c);
        JPanel hostRow = new JPanel(new BorderLayout(8, 0));
        hostRow.setOpaque(false);
        host.putClientProperty("JTextField.placeholderText", "IP address of the computer hosting the server");
        hostRow.add(host, BorderLayout.CENTER);
        findOnLan.setToolTipText("Search this network for a Campus Connect server");
        hostRow.add(findOnLan, BorderLayout.EAST);
        c.gridy++; c.insets = new Insets(0, 0, 2, 0);
        form.add(hostRow, c);
        c.gridy++; c.insets = new Insets(0, 0, 8, 0);
        form.add(hostError, c);

        tls.setToolTipText("Encrypts chat messages and checks the server's certificate");
        hostServers.setToolTipText("Starts the chat, presence and file services here so others can join you");
        c.gridy++; c.insets = new Insets(2, 0, 2, 0);
        form.add(hostServers, c);
        c.gridy++;
        form.add(tls, c);

        c.gridy++; c.insets = new Insets(10, 0, 6, 0);
        form.add(formError, c);
        join.setPreferredSize(new Dimension(0, 42));
        c.gridy++; c.insets = new Insets(0, 0, 0, 0);
        form.add(join, c);
        form.setPreferredSize(new Dimension(440, form.getPreferredSize().height));
        return form;
    }

    private static void addField(JPanel form, GridBagConstraints c, String label, JTextField field, JLabel error, String hint) {
        c.gridy++; c.insets = new Insets(6, 0, 4, 0);
        form.add(Theme.label(label, Font.BOLD, 13f, Theme.text()), c);
        field.putClientProperty("JTextField.placeholderText", hint);
        c.gridy++; c.insets = new Insets(0, 0, 2, 0);
        form.add(field, c);
        c.gridy++; c.insets = new Insets(0, 0, 8, 0);
        form.add(error, c);
    }

    private boolean validateFields(boolean showAll) {
        String idProblem = Validation.studentIdError(studentId.getText());
        String nameProblem = Validation.nameError(name.getText());
        String hostProblem = Validation.hostError(host.getText());
        show(idError, studentId, idProblem, showAll || !studentId.getText().isEmpty());
        show(nameError, name, nameProblem, showAll || !name.getText().isEmpty());
        show(hostError, host, hostProblem, showAll || !host.getText().isEmpty());
        formError.setText(" ");
        return idProblem == null && nameProblem == null && hostProblem == null;
    }

    private static void show(JLabel label, JTextField field, String problem, boolean visible) {
        boolean bad = problem != null && visible;
        label.setText(bad ? problem : " ");
        field.putClientProperty("JComponent.outline", bad ? "error" : null);
    }

    private void attemptJoin() {
        if (!validateFields(true)) return;
        setBusy(true, "Connecting…");
        AppSession.Profile profile = new AppSession.Profile(studentId.getText().trim(), name.getText().trim(),
                host.getText().trim(), tls.isSelected(), hostServers.isSelected());
        session.connect(profile, problem -> {
            if (problem == null) {
                PREFS.put("studentId", profile.studentId());
                PREFS.put("name", profile.name());
                PREFS.put("host", profile.host());
                PREFS.putBoolean("tls", profile.tls());
                PREFS.putBoolean("hostServers", profile.hostServers());
                joined = true;
                dispose();
            } else {
                setBusy(false, "Join Campus Connect");
                formError.setText("<html>" + problem + "</html>");
            }
        });
    }

    private void findServer() {
        findOnLan.setEnabled(false);
        findOnLan.setText("Searching…");
        new SwingWorker<Optional<InetSocketAddress>, Void>() {
            @Override protected Optional<InetSocketAddress> doInBackground() throws Exception {
                return UdpPresenceClient.discover(LocalServers.PRESENCE_PORT, 1_500);
            }
            @Override protected void done() {
                findOnLan.setEnabled(true);
                findOnLan.setText("Find on LAN");
                try {
                    Optional<InetSocketAddress> found = get();
                    if (found.isPresent()) {
                        host.setText(found.get().getAddress().getHostAddress());
                        hostServers.setSelected(false);
                        formError.setForeground(Theme.TEAL);
                        formError.setText("Found a server at " + host.getText() + ".");
                    } else {
                        formError.setForeground(Theme.ERROR);
                        formError.setText("No server found on this network. Ask the host for their IP address.");
                    }
                } catch (Exception error) {
                    formError.setForeground(Theme.ERROR);
                    formError.setText("No server found on this network. Ask the host for their IP address.");
                }
            }
        }.execute();
    }

    private void setBusy(boolean busy, String buttonText) {
        join.setEnabled(!busy);
        join.setText(buttonText);
        for (JComponent c : new JComponent[] { studentId, name, host, tls, hostServers, findOnLan }) c.setEnabled(!busy);
        formError.setForeground(Theme.ERROR);
    }

    private static JTextField field(String value) {
        JTextField field = new JTextField(value, 24);
        field.setPreferredSize(new Dimension(0, 36));
        return field;
    }

    private static JLabel error() {
        JLabel label = Theme.label(" ", Font.PLAIN, 12f, Theme.ERROR);
        return label;
    }
}
