package com.campusconnect.client.ui;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;

import javax.swing.*;
import java.awt.*;
import java.util.Map;

/**
 * The application's flat colour palette and FlatLaf setup. Only the four palette colours are used
 * for surfaces and text, always as solid fills (no gradients). A single small status red is used for errors.
 */
final class Theme {
    /** Navy: sidebar, top bar, text on light surfaces, dark-theme background. */
    static final Color NAVY = new Color(0x071B2B);
    /** Teal: accent (primary buttons, own bubbles, selection, progress, online dot). */
    static final Color TEAL = new Color(0x167D8D);
    /** Light teal: other people's bubbles, highlights, badges, borders, text on navy. */
    static final Color LIGHT_TEAL = new Color(0xB9E4E8);
    /** Light grey: window and chat background, inputs, text on teal and navy. */
    static final Color LIGHT_GREY = new Color(0xEEEEEE);

    /** Status colour, used sparingly (error toasts, offline pill). */
    static final Color ERROR = new Color(0xC0392B);

    private static boolean dark;

    private Theme() { }

    static boolean isDark() { return dark; }

    /** Installs FlatLaf with the palette. Call on the event-dispatch thread before creating components. */
    static void install(boolean useDark) {
        dark = useDark;
        String bg = useDark ? "#071B2B" : "#EEEEEE";
        String fg = useDark ? "#EEEEEE" : "#071B2B";
        FlatLaf.setGlobalExtraDefaults(Map.of(
                "@accentColor", "#167D8D",
                "@background", bg,
                "@foreground", fg,
                "@selectionBackground", "#167D8D",
                "@selectionForeground", "#EEEEEE",
                "@componentBackground", bg,
                "@buttonBackground", bg,
                "@menuBackground", bg));
        if (useDark) FlatDarkLaf.setup(); else FlatLightLaf.setup();
        Color border = useDark ? TEAL : LIGHT_TEAL;
        UIManager.put("Component.arc", 10);
        UIManager.put("Button.arc", 10);
        UIManager.put("TextComponent.arc", 10);
        UIManager.put("ProgressBar.arc", 10);
        UIManager.put("ScrollBar.thumbArc", 999);
        UIManager.put("ScrollBar.width", 10);
        UIManager.put("ScrollBar.track", background());
        UIManager.put("ScrollBar.thumb", border);
        UIManager.put("Component.focusWidth", 1);
        UIManager.put("Component.borderColor", border);
        UIManager.put("Component.disabledBorderColor", border);
        UIManager.put("Component.focusedBorderColor", TEAL);
        UIManager.put("Component.focusColor", TEAL);
        UIManager.put("Button.borderColor", border);
        UIManager.put("Button.default.background", TEAL);
        UIManager.put("Button.default.foreground", LIGHT_GREY);
        UIManager.put("Button.default.borderColor", TEAL);
        UIManager.put("Button.hoverBackground", LIGHT_TEAL);
        UIManager.put("Button.hoverForeground", NAVY);
        UIManager.put("ProgressBar.foreground", TEAL);
        UIManager.put("ProgressBar.background", border);
        UIManager.put("Separator.foreground", border);
        UIManager.put("TableHeader.background", border);
        UIManager.put("TableHeader.foreground", useDark ? LIGHT_GREY : NAVY);
        UIManager.put("Table.gridColor", border);
        UIManager.put("TabbedPane.underlineColor", TEAL);
        UIManager.put("TabbedPane.hoverColor", LIGHT_TEAL);
        UIManager.put("TabbedPane.focusColor", background());
        UIManager.put("TabbedPane.selectedBackground", background());
        UIManager.put("ToolTip.background", NAVY);
        UIManager.put("ToolTip.foreground", LIGHT_GREY);
        UIManager.put("TitlePane.background", NAVY);
        UIManager.put("TitlePane.inactiveBackground", NAVY);
        UIManager.put("TitlePane.foreground", LIGHT_GREY);
        UIManager.put("TitlePane.inactiveForeground", LIGHT_TEAL);
        UIManager.put("TitlePane.buttonHoverBackground", TEAL);
        UIManager.put("TitlePane.buttonPressedBackground", TEAL);
        UIManager.put("TitlePane.embeddedForeground", LIGHT_GREY);
        UIManager.put("MenuBar.foreground", LIGHT_GREY);
        UIManager.put("MenuBar.hoverBackground", TEAL);
        UIManager.put("MenuBar.selectionBackground", TEAL);
        UIManager.put("MenuBar.selectionForeground", LIGHT_GREY);
        UIManager.put("MenuBar.borderColor", NAVY);
        UIManager.put("MenuItem.selectionBackground", TEAL);
        UIManager.put("Menu.selectionBackground", TEAL);
        UIManager.put("CheckBox.icon.checkmarkColor", LIGHT_GREY);
        UIManager.put("CheckBox.icon.selectedBackground", TEAL);
        UIManager.put("CheckBox.icon.selectedBorderColor", TEAL);
    }

    /** Paints a window's title bar navy, matching the sidebar, with light text. */
    static void navyTitleBar(JRootPane root) {
        root.putClientProperty("JRootPane.titleBarBackground", NAVY);
        root.putClientProperty("JRootPane.titleBarForeground", LIGHT_GREY);
    }

    /** Styles a menu bar that sits on the navy title bar. */
    static void navyMenuBar(JMenuBar bar) {
        bar.setOpaque(false);
        bar.setBorder(BorderFactory.createEmptyBorder());
        for (int i = 0; i < bar.getMenuCount(); i++) {
            JMenu menu = bar.getMenu(i);
            menu.setForeground(LIGHT_GREY);
        }
    }

    /** Re-applies the look to all open windows after switching theme. */
    static void switchTo(boolean useDark) {
        install(useDark);
        FlatLaf.updateUI();
    }

    // ---- surface colours that change with the theme (always one of the four palette colours) ----
    static Color background() { return dark ? NAVY : LIGHT_GREY; }
    static Color text() { return dark ? LIGHT_GREY : NAVY; }
    static Color mutedText() { return dark ? LIGHT_TEAL : TEAL; }
    static Color border() { return dark ? TEAL : LIGHT_TEAL; }

    static Font font(int style, float size) { return UIManager.getFont("Label.font").deriveFont(style, size); }

    /** A primary button: solid teal with light text. */
    static JButton primary(String text) {
        JButton button = new JButton(text);
        button.setBackground(TEAL);
        button.setForeground(LIGHT_GREY);
        button.setFont(font(Font.BOLD, 13f));
        button.setFocusPainted(false);
        button.putClientProperty("JButton.buttonType", "roundRect");
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return button;
    }

    /** A secondary button: outlined, theme background. */
    static JButton secondary(String text) {
        JButton button = new JButton(text);
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return button;
    }

    /** A borderless button used on the navy sidebar and top bar. */
    static JButton onNavy(String text) {
        JButton button = new JButton(text);
        button.putClientProperty("JButton.buttonType", "borderless");
        button.setForeground(LIGHT_TEAL);
        button.setFont(font(Font.BOLD, 13f));
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return button;
    }

    static JLabel label(String text, int style, float size, Color color) {
        JLabel label = new JLabel(text);
        label.setFont(font(style, size));
        label.setForeground(color);
        return label;
    }
}
