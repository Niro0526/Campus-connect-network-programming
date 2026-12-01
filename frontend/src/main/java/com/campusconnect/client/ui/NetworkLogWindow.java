package com.campusconnect.client.ui;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/** "Network details": a timestamped log of what each protocol is doing, for demos and troubleshooting. */
final class NetworkLogWindow {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final int MAX_CHARS = 200_000;
    private final StringBuilder lines = new StringBuilder();
    private JDialog dialog;
    private JTextArea area;

    void append(String line) {
        String entry = TIME.format(LocalTime.now()) + "  " + line + "\n";
        lines.append(entry);
        if (lines.length() > MAX_CHARS) lines.delete(0, lines.length() - MAX_CHARS);
        if (area != null) {
            area.append(entry);
            area.setCaretPosition(area.getDocument().getLength());
        }
    }

    void show(Frame owner) {
        if (dialog == null || dialog.getOwner() != owner) {
            dialog = new JDialog(owner, "Network details", false);
            area = new JTextArea();
            area.setEditable(false);
            area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
            area.setMargin(new Insets(10, 12, 10, 12));
            JScrollPane scroll = new JScrollPane(area);
            scroll.setBorder(BorderFactory.createEmptyBorder());
            JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
            JButton copy = Theme.secondary("Copy all");
            copy.addActionListener(e -> Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new StringSelection(lines.toString()), null));
            JButton clear = Theme.secondary("Clear");
            clear.addActionListener(e -> { lines.setLength(0); area.setText(""); });
            buttons.add(copy);
            buttons.add(clear);
            JLabel hint = Theme.label("  TCP chat · TLS · UDP presence · NIO file transfer events",
                    Font.PLAIN, 12f, Theme.mutedText());
            JPanel south = new JPanel(new BorderLayout());
            south.add(hint, BorderLayout.WEST);
            south.add(buttons, BorderLayout.EAST);
            dialog.add(scroll, BorderLayout.CENTER);
            dialog.add(south, BorderLayout.SOUTH);
            dialog.setSize(720, 420);
            dialog.setLocationRelativeTo(owner);
        }
        area.setText(lines.toString());
        area.setCaretPosition(area.getDocument().getLength());
        dialog.setVisible(true);
        dialog.toFront();
    }

    void close() {
        if (dialog != null) dialog.dispose();
        dialog = null;
        area = null;
    }
}
