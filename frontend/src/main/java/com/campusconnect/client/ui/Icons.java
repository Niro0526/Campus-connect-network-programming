package com.campusconnect.client.ui;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;

/** Small flat icons drawn with the palette, so the app needs no image files. */
final class Icons {
    private Icons() { }

    /** App logo: a teal speech bubble with three light dots. */
    static Icon logo(int size) {
        return new Painted(size, size, (g, w, h) -> {
            g.setColor(Theme.TEAL);
            g.fill(new RoundRectangle2D.Float(0, 0, w, h * 0.78f, w * 0.32f, w * 0.32f));
            g.fillPolygon(new int[] { (int) (w * 0.22), (int) (w * 0.46), (int) (w * 0.22) },
                    new int[] { (int) (h * 0.7), (int) (h * 0.7), h }, 3);
            g.setColor(Theme.LIGHT_GREY);
            int d = Math.max(3, w / 9);
            int y = (int) (h * 0.39) - d / 2;
            for (int i = 0; i < 3; i++) g.fillOval((int) (w * (0.28 + i * 0.22)) - d / 2, y, d, d);
        });
    }

    /** Filled circle used as an online/offline status dot. */
    static Icon dot(Color color, int size) {
        return new Painted(size, size, (g, w, h) -> { g.setColor(color); g.fillOval(0, 0, w, h); });
    }

    /** Round avatar with a person's initials. */
    static Icon avatar(String name, int size, Color background, Color foreground) {
        String initials = initials(name);
        return new Painted(size, size, (g, w, h) -> {
            g.setColor(background);
            g.fillOval(0, 0, w, h);
            g.setColor(foreground);
            g.setFont(Theme.font(Font.BOLD, size * 0.4f));
            FontMetrics m = g.getFontMetrics();
            g.drawString(initials, (w - m.stringWidth(initials)) / 2, (h - m.getHeight()) / 2 + m.getAscent());
        });
    }

    /** Padlock shown next to a secure (TLS) connection. */
    static Icon lock(Color color, int size) {
        return new Painted(size, size, (g, w, h) -> {
            g.setColor(color);
            g.setStroke(new BasicStroke(Math.max(1.6f, w / 9f)));
            int shackle = (int) (w * 0.56);
            g.drawArc((w - shackle) / 2, (int) (h * 0.08), shackle, (int) (h * 0.62), 0, 180);
            g.fillRoundRect((int) (w * 0.12), (int) (h * 0.42), (int) (w * 0.76), (int) (h * 0.54), 4, 4);
        });
    }

    /** Plus glyph for "attach" and "add" buttons. */
    static Icon plus(Color color, int size) {
        return new Painted(size, size, (g, w, h) -> {
            g.setColor(color);
            g.setStroke(new BasicStroke(Math.max(1.6f, w / 8f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.drawLine(w / 2, (int) (h * 0.15), w / 2, (int) (h * 0.85));
            g.drawLine((int) (w * 0.15), h / 2, (int) (w * 0.85), h / 2);
        });
    }

    static String initials(String name) {
        if (name == null || name.isBlank()) return "?";
        String[] parts = name.trim().split("\\s+");
        String first = parts[0].substring(0, 1);
        String second = parts.length > 1 ? parts[parts.length - 1].substring(0, 1)
                : (parts[0].length() > 1 ? parts[0].substring(1, 2) : "");
        return (first + second).toUpperCase();
    }

    private interface Painter { void paint(Graphics2D g, int w, int h); }

    private record Painted(int width, int height, Painter painter) implements Icon {
        @Override public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.translate(x, y);
            painter.paint(g2, width, height);
            g2.dispose();
        }
        @Override public int getIconWidth() { return width; }
        @Override public int getIconHeight() { return height; }
    }
}
