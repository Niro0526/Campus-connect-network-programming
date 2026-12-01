package com.campusconnect.client.ui;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Navy left column: your profile, the rooms you can join, and who is online right now. */
final class Sidebar extends JPanel {
    private final DefaultListModel<String> rooms = new DefaultListModel<>();
    private final DefaultListModel<AppSession.Person> people = new DefaultListModel<>();
    private final JList<String> roomList = new JList<>(rooms);
    private final JList<AppSession.Person> peopleList = new JList<>(people);
    private final JLabel profileName = new JLabel();
    private final JLabel profileStatus = new JLabel();
    private final JLabel avatar = new JLabel();
    private final JLabel onlineHeading = heading("ONLINE NOW");
    private Map<String, Integer> unread = Map.of();
    private String activeKey = "";
    private boolean updating;

    Sidebar(Consumer<String> onRoom, Consumer<AppSession.Person> onPerson, Runnable onJoinRoom) {
        super(new BorderLayout());
        setBackground(Theme.NAVY);
        setPreferredSize(new Dimension(260, 0));

        add(profileCard(), BorderLayout.NORTH);

        JPanel lists = new JPanel();
        lists.setOpaque(false);
        lists.setLayout(new BoxLayout(lists, BoxLayout.Y_AXIS));

        JPanel roomsHeader = new JPanel(new BorderLayout());
        roomsHeader.setOpaque(false);
        roomsHeader.add(heading("ROOMS"), BorderLayout.WEST);
        JButton add = new JButton(Icons.plus(Theme.LIGHT_TEAL, 14));
        add.putClientProperty("JButton.buttonType", "borderless");
        add.setToolTipText("Join or create a room");
        add.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        add.addActionListener(e -> onJoinRoom.run());
        roomsHeader.add(add, BorderLayout.EAST);
        roomsHeader.setBorder(BorderFactory.createEmptyBorder(14, 16, 4, 8));
        roomsHeader.setAlignmentX(LEFT_ALIGNMENT);
        roomsHeader.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        lists.add(roomsHeader);

        style(roomList);
        roomList.setCellRenderer((list, room, index, selected, focus) ->
                entry("# " + room, null, unread.getOrDefault("room:" + room, 0), ("room:" + room).equals(activeKey), null));
        roomList.addListSelectionListener(e -> {
            if (!updating && !e.getValueIsAdjusting() && roomList.getSelectedValue() != null) onRoom.accept(roomList.getSelectedValue());
        });
        lists.add(roomList);

        onlineHeading.setBorder(BorderFactory.createEmptyBorder(18, 16, 4, 8));
        onlineHeading.setAlignmentX(LEFT_ALIGNMENT);
        lists.add(onlineHeading);

        style(peopleList);
        peopleList.setCellRenderer((list, person, index, selected, focus) ->
                entry(person.name(), person.studentId() + (person.ip() == null ? "" : "  ·  " + person.ip()),
                        unread.getOrDefault("dm:" + person.studentId(), 0), ("dm:" + person.studentId()).equals(activeKey),
                        ("dm:" + person.studentId()).equals(activeKey)
                                ? Icons.avatar(person.name(), 28, Theme.LIGHT_TEAL, Theme.NAVY)
                                : Icons.avatar(person.name(), 28, Theme.TEAL, Theme.LIGHT_GREY)));
        peopleList.setToolTipText("Click someone to send them a private message");
        peopleList.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                int index = peopleList.locationToIndex(e.getPoint());
                if (index >= 0 && peopleList.getCellBounds(index, index).contains(e.getPoint())) onPerson.accept(people.get(index));
            }
        });
        lists.add(peopleList);
        lists.add(Box.createVerticalGlue());

        JScrollPane scroll = new JScrollPane(lists);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(Theme.NAVY);
        scroll.setOpaque(false);
        add(scroll, BorderLayout.CENTER);
    }

    private JComponent profileCard() {
        JPanel card = new JPanel(new BorderLayout(12, 0));
        card.setBackground(Theme.NAVY);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.TEAL),
                BorderFactory.createEmptyBorder(18, 16, 16, 16)));
        JPanel brand = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        brand.setOpaque(false);
        brand.add(new JLabel(Icons.logo(22)));
        brand.add(Theme.label("Campus Connect", Font.BOLD, 15f, Theme.LIGHT_GREY));
        brand.setBorder(BorderFactory.createEmptyBorder(0, 0, 14, 0));
        card.add(brand, BorderLayout.NORTH);
        card.add(avatar, BorderLayout.WEST);
        JPanel text = new JPanel(new GridLayout(2, 1));
        text.setOpaque(false);
        profileName.setFont(Theme.font(Font.BOLD, 14f));
        profileName.setForeground(Theme.LIGHT_GREY);
        profileName.putClientProperty("html.disable", Boolean.TRUE);
        profileStatus.setFont(Theme.font(Font.PLAIN, 12f));
        profileStatus.setForeground(Theme.LIGHT_TEAL);
        text.add(profileName);
        text.add(profileStatus);
        card.add(text, BorderLayout.CENTER);
        return card;
    }

    void setProfile(String name, String studentId) {
        profileName.setText(name);
        profileName.setToolTipText("Student ID: " + studentId);
        avatar.setIcon(Icons.avatar(name, 40, Theme.TEAL, Theme.LIGHT_GREY));
    }

    void setOnline(boolean online, String text) {
        profileStatus.setIcon(Icons.dot(online ? Theme.LIGHT_TEAL : Theme.ERROR, 8));
        profileStatus.setText(text);
    }

    void setRooms(List<String> roomNames) {
        updating = true;
        rooms.clear();
        roomNames.forEach(rooms::addElement);
        updating = false;
        resize(roomList);
    }

    void setPeople(List<AppSession.Person> online) {
        people.clear();
        online.forEach(people::addElement);
        onlineHeading.setText("ONLINE NOW  ·  " + online.size());
        resize(peopleList);
    }

    void setActive(String key, Map<String, Integer> unreadCounts) {
        activeKey = key;
        unread = unreadCounts;
        updating = true;
        roomList.clearSelection();
        updating = false;
        roomList.repaint();
        peopleList.repaint();
    }

    // ------------------------------------------------------------------ rendering helpers

    private static JLabel heading(String text) {
        JLabel label = Theme.label(text, Font.BOLD, 11f, Theme.LIGHT_TEAL);
        return label;
    }

    private static void style(JList<?> list) {
        list.setOpaque(false);
        list.setBackground(Theme.NAVY);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setAlignmentX(LEFT_ALIGNMENT);
        list.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    private static void resize(JList<?> list) {
        list.setMaximumSize(new Dimension(Integer.MAX_VALUE, list.getPreferredSize().height));
        list.revalidate();
    }

    private static JComponent entry(String main, String detail, int unreadCount, boolean active, Icon icon) {
        JPanel row = new JPanel(new BorderLayout(10, 0));
        row.setBackground(active ? Theme.TEAL : Theme.NAVY);
        row.setOpaque(true);
        row.setBorder(BorderFactory.createEmptyBorder(detail == null ? 7 : 6, 16, detail == null ? 7 : 6, 12));
        if (icon != null) row.add(new JLabel(icon), BorderLayout.WEST);
        JPanel text = new JPanel(new GridLayout(detail == null ? 1 : 2, 1));
        text.setOpaque(false);
        JLabel mainLabel = new JLabel();
        mainLabel.putClientProperty("html.disable", Boolean.TRUE);
        mainLabel.setText(main);
        mainLabel.setFont(Theme.font(unreadCount > 0 || active ? Font.BOLD : Font.PLAIN, 14f));
        mainLabel.setForeground(Theme.LIGHT_GREY);
        text.add(mainLabel);
        if (detail != null) {
            JLabel detailLabel = new JLabel();
            detailLabel.putClientProperty("html.disable", Boolean.TRUE);
            detailLabel.setText(detail);
            detailLabel.setFont(Theme.font(Font.PLAIN, 11f));
            detailLabel.setForeground(Theme.LIGHT_TEAL);
            text.add(detailLabel);
        }
        row.add(text, BorderLayout.CENTER);
        if (unreadCount > 0) {
            JLabel badge = new JLabel(String.valueOf(unreadCount), SwingConstants.CENTER);
            badge.setOpaque(true);
            badge.setBackground(Theme.LIGHT_TEAL);
            badge.setForeground(Theme.NAVY);
            badge.setFont(Theme.font(Font.BOLD, 11f));
            badge.setBorder(BorderFactory.createEmptyBorder(1, 7, 1, 7));
            JPanel badgeHolder = new JPanel(new GridBagLayout());
            badgeHolder.setOpaque(false);
            badgeHolder.add(badge);
            row.add(badgeHolder, BorderLayout.EAST);
        }
        return row;
    }
}
