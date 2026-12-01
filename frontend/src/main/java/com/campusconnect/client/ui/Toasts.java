package com.campusconnect.client.ui;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/** Small non-blocking notifications stacked in the bottom-right corner of a window. */
final class Toasts {
    enum Kind { INFO, SUCCESS, ERROR }

    private static final int MAX_VISIBLE = 3;
    private final JRootPane root;
    private final List<JComponent> visible = new ArrayList<>();

    Toasts(JRootPane root) { this.root = root; }

    void info(String text) { show(text, Kind.INFO); }
    void success(String text) { show(text, Kind.SUCCESS); }
    void error(String text) { show(text, Kind.ERROR); }

    void show(String text, Kind kind) {
        boolean infoOnDark = kind == Kind.INFO && Theme.isDark();
        Color background = switch (kind) {
            case INFO -> infoOnDark ? Theme.LIGHT_TEAL : Theme.NAVY;
            case SUCCESS -> Theme.TEAL;
            case ERROR -> Theme.ERROR;
        };
        Color ink = infoOnDark ? Theme.NAVY : Theme.LIGHT_GREY;
        JPanel toast = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(background);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
                g2.dispose();
            }
        };
        toast.setOpaque(false);
        toast.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        JLabel label = new JLabel("<html><div style='width:260px'>" + Html.escape(text) + "</div></html>");
        label.setForeground(ink);
        label.setFont(Theme.font(Font.PLAIN, 13f));
        toast.add(label);
        toast.setSize(toast.getPreferredSize());

        JLayeredPane layers = root.getLayeredPane();
        layers.add(toast, JLayeredPane.POPUP_LAYER);
        visible.add(0, toast);
        while (visible.size() > MAX_VISIBLE) remove(visible.get(visible.size() - 1));
        layout();
        Timer timer = new Timer(kind == Kind.ERROR ? 6_000 : 3_500, e -> remove(toast));
        timer.setRepeats(false);
        timer.start();
        toast.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) { remove(toast); }
        });
    }

    private void remove(JComponent toast) {
        if (!visible.remove(toast)) return;
        JLayeredPane layers = root.getLayeredPane();
        layers.remove(toast);
        layers.repaint();
        layout();
    }

    private void layout() {
        JLayeredPane layers = root.getLayeredPane();
        int y = layers.getHeight() - 84; // stay above the message composer and its Send button
        for (JComponent toast : visible) {
            Dimension size = toast.getSize();
            y -= size.height;
            toast.setLocation(layers.getWidth() - size.width - 20, y);
            y -= 10;
        }
        layers.repaint();
    }
}
