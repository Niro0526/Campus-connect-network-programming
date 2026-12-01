package com.campusconnect.client.ui;

import javax.swing.*;
import java.awt.*;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Consumer;

/** The centre of the main window: conversation header, message bubbles and the message composer. */
final class ChatView extends JPanel {
    enum Kind { OWN, OTHER, SYSTEM }
    record Msg(Kind kind, String sender, String text, LocalTime time) { }

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final int MAX_BUBBLE_TEXT_WIDTH = 420;

    private final JPanel messages = new JPanel();
    private final JScrollPane scroll;
    private final JLabel title = new JLabel();
    private final JLabel subtitle = new JLabel();
    private final JLabel secureBadge = new JLabel();
    private final JLabel statePill = new JLabel();
    private final JTextField input = new JTextField();
    private final JButton send = Theme.primary("Send");
    private final JButton attach = new JButton(Icons.plus(Theme.TEAL, 16));
    private final JButton filesToggle = Theme.secondary("Files");
    private final JPanel emptyState = new JPanel(new GridBagLayout());

    ChatView(Consumer<String> onSend, Runnable onAttach, Runnable onToggleFiles) {
        super(new BorderLayout());
        setBackground(Theme.background());

        add(header(), BorderLayout.NORTH);

        messages.setLayout(new BoxLayout(messages, BoxLayout.Y_AXIS));
        messages.setBackground(Theme.background());
        messages.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
        JPanel holder = new JPanel(new BorderLayout());
        holder.setBackground(Theme.background());
        holder.add(messages, BorderLayout.NORTH);
        scroll = new JScrollPane(holder);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        scroll.getViewport().setBackground(Theme.background());
        add(scroll, BorderLayout.CENTER);

        add(composer(onSend, onAttach), BorderLayout.SOUTH);
        filesToggle.addActionListener(e -> onToggleFiles.run());

        JLabel hint = Theme.label("No messages yet — say hello!", Font.PLAIN, 14f, Theme.mutedText());
        emptyState.setOpaque(false);
        emptyState.add(hint);
    }

    private JComponent header() {
        JPanel bar = new JPanel(new BorderLayout(12, 0));
        bar.setBackground(Theme.background());
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.border()),
                BorderFactory.createEmptyBorder(12, 20, 12, 16)));
        title.setFont(Theme.font(Font.BOLD, 17f));
        title.setForeground(Theme.text());
        subtitle.setFont(Theme.font(Font.PLAIN, 12f));
        subtitle.setForeground(Theme.mutedText());
        JPanel titles = new JPanel(new GridLayout(2, 1));
        titles.setOpaque(false);
        titles.add(title);
        titles.add(subtitle);
        bar.add(titles, BorderLayout.CENTER);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        secureBadge.setOpaque(true);
        secureBadge.setBackground(Theme.LIGHT_TEAL);
        secureBadge.setForeground(Theme.NAVY);
        secureBadge.setFont(Theme.font(Font.BOLD, 12f));
        secureBadge.setIcon(Icons.lock(Theme.NAVY, 12));
        secureBadge.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 10));
        secureBadge.setText("Secure");
        secureBadge.setVisible(false);
        statePill.setOpaque(true);
        statePill.setFont(Theme.font(Font.BOLD, 12f));
        statePill.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 10));
        filesToggle.setToolTipText("Send and receive files (Ctrl+F)");
        right.add(secureBadge);
        right.add(statePill);
        right.add(filesToggle);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    private JComponent composer(Consumer<String> onSend, Runnable onAttach) {
        JPanel bar = new JPanel(new BorderLayout(10, 0));
        bar.setBackground(Theme.background());
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.border()),
                BorderFactory.createEmptyBorder(12, 16, 14, 16)));
        attach.setToolTipText("Send a file");
        attach.putClientProperty("JButton.buttonType", "roundRect");
        attach.setPreferredSize(new Dimension(40, 40));
        attach.addActionListener(e -> onAttach.run());
        input.setPreferredSize(new Dimension(0, 40));
        input.setFont(Theme.font(Font.PLAIN, 14f));
        send.setPreferredSize(new Dimension(84, 40));
        Runnable submit = () -> {
            String text = input.getText().trim();
            if (text.isEmpty()) return;
            onSend.accept(text);
            input.setText("");
        };
        send.addActionListener(e -> submit.run());
        input.addActionListener(e -> submit.run());
        bar.add(attach, BorderLayout.WEST);
        bar.add(input, BorderLayout.CENTER);
        bar.add(send, BorderLayout.EAST);
        return bar;
    }

    /** Switches the view to a conversation and shows its history. */
    void showConversation(String heading, String detail, String placeholder, List<Msg> history) {
        title.setText(heading);
        subtitle.setText(detail);
        input.putClientProperty("JTextField.placeholderText", placeholder);
        messages.removeAll();
        if (history.isEmpty()) messages.add(emptyState);
        for (Msg msg : history) messages.add(row(msg));
        messages.revalidate();
        messages.repaint();
        scrollToBottom();
        input.requestFocusInWindow();
    }

    void append(Msg msg) {
        if (messages.getComponentCount() == 1 && messages.getComponent(0) == emptyState) messages.removeAll();
        messages.add(row(msg));
        messages.revalidate();
        scrollToBottom();
    }

    void setConnection(AppSession.State state, String text, String tlsTooltip) {
        statePill.setText(text);
        switch (state) {
            case CONNECTED -> { statePill.setBackground(Theme.TEAL); statePill.setForeground(Theme.LIGHT_GREY); statePill.setIcon(Icons.dot(Theme.LIGHT_GREY, 8)); }
            case CONNECTING -> { statePill.setBackground(Theme.LIGHT_TEAL); statePill.setForeground(Theme.NAVY); statePill.setIcon(Icons.dot(Theme.NAVY, 8)); }
            case OFFLINE -> { statePill.setBackground(Theme.ERROR); statePill.setForeground(Theme.LIGHT_GREY); statePill.setIcon(Icons.dot(Theme.LIGHT_GREY, 8)); }
        }
        secureBadge.setVisible(tlsTooltip != null && state == AppSession.State.CONNECTED);
        secureBadge.setToolTipText(tlsTooltip);
        boolean online = state == AppSession.State.CONNECTED;
        input.setEnabled(online);
        send.setEnabled(online);
    }

    void focusInput() { input.requestFocusInWindow(); }

    private void scrollToBottom() {
        SwingUtilities.invokeLater(() -> {
            JScrollBar bar = scroll.getVerticalScrollBar();
            bar.setValue(bar.getMaximum());
        });
    }

    // ------------------------------------------------------------------ bubbles

    private JComponent row(Msg msg) {
        JPanel row = new JPanel(new FlowLayout(msg.kind() == Kind.OWN ? FlowLayout.RIGHT
                : msg.kind() == Kind.SYSTEM ? FlowLayout.CENTER : FlowLayout.LEFT, 0, 4));
        row.setOpaque(false);
        row.setAlignmentX(LEFT_ALIGNMENT);
        if (msg.kind() == Kind.SYSTEM) {
            JLabel note = Theme.label("", Font.PLAIN, 12f, Theme.mutedText());
            note.setText("<html>" + Html.escape(msg.text()) + " &nbsp;·&nbsp; " + TIME.format(msg.time()) + "</html>");
            row.add(note);
        } else {
            if (msg.kind() == Kind.OTHER) {
                JLabel avatar = new JLabel(Theme.isDark()
                        ? Icons.avatar(msg.sender(), 30, Theme.TEAL, Theme.LIGHT_GREY)
                        : Icons.avatar(msg.sender(), 30, Theme.NAVY, Theme.LIGHT_TEAL));
                avatar.setVerticalAlignment(SwingConstants.TOP);
                avatar.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 8));
                row.add(avatar);
            }
            row.add(new Bubble(msg));
        }
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    /** A solid rounded bubble: teal for your own messages, light teal for others. */
    private static final class Bubble extends JPanel {
        private final Color fill;

        Bubble(Msg msg) {
            super(new BorderLayout(0, 2));
            boolean own = msg.kind() == Kind.OWN;
            fill = own ? Theme.TEAL : Theme.LIGHT_TEAL;
            Color ink = own ? Theme.LIGHT_GREY : Theme.NAVY;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));

            Font bodyFont = Theme.font(Font.PLAIN, 14f);
            int textWidth = getFontMetrics(bodyFont).stringWidth(msg.text());
            String widthStyle = textWidth > MAX_BUBBLE_TEXT_WIDTH ? "width:" + MAX_BUBBLE_TEXT_WIDTH + "px" : "";
            JLabel body = new JLabel("<html><div style='" + widthStyle + "'>" + Html.escape(msg.text()) + "</div></html>");
            body.setFont(bodyFont);
            body.setForeground(ink);

            JLabel meta = new JLabel();
            meta.putClientProperty("html.disable", Boolean.TRUE);
            meta.setText((own ? "" : msg.sender() + "  ·  ") + TIME.format(msg.time()));
            meta.setFont(Theme.font(own ? Font.PLAIN : Font.BOLD, 11f));
            meta.setForeground(ink);
            meta.setHorizontalAlignment(own ? SwingConstants.RIGHT : SwingConstants.LEFT);

            if (own) { add(body, BorderLayout.CENTER); add(meta, BorderLayout.SOUTH); }
            else { add(meta, BorderLayout.NORTH); add(body, BorderLayout.CENTER); }
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(fill);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 16, 16);
            g2.dispose();
        }
    }
}
