package C.client;

import D.filetransfer.FileReceiver;
import D.filetransfer.FileSender;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.Closeable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;

// Role C: Swing layout and interaction with the chat and file clients.
public final class ChatClient {
    private static final Color BACKGROUND = new Color(18, 29, 34);
    private static final Color PANEL = new Color(27, 42, 49);
    private static final Color INPUT = new Color(35, 52, 60);
    private static final Color TEXT = new Color(232, 242, 242);
    private static final Color MUTED = new Color(168, 193, 195);
    private static final Color ACCENT = new Color(125, 232, 206);

    private final JFrame window = new JFrame("채널 메신저");
    private final JTextField host = field("127.0.0.1", 11);
    private final JTextField chatPort = field("5000", 4);
    private final JTextField nickname = field("", 8);
    private final JTextField filePort = field("5001", 4);
    private final JButton connect = button("접속");
    private final JLabel status = label("연결 안 됨", MUTED);
    private final DefaultListModel<String> roomModel = new DefaultListModel<>();
    private final JList<String> rooms = list(roomModel);
    private final JTextField roomName = field("", 9);
    private final JButton join = button("입장");
    private final JButton part = button("퇴장");
    private final DefaultListModel<String> memberModel = new DefaultListModel<>();
    private final JList<String> members = list(memberModel);
    private final JButton refresh = button("새로고침");
    private final JLabel currentRoom = label("메시지", TEXT);
    private final JTextArea transcript = new JTextArea();
    private final JCheckBox whisper = new JCheckBox("귓속말");
    private final JTextField recipient = field("", 9);
    private final JLabel recipientLabel = label("받는 닉네임", MUTED);
    private final JTextField message = field("", 14);
    private final JButton send = button("보내기");
    private final JButton sendFileButton = button("파일 보내기");
    private final JButton receiveFileButton = button("파일 받기");

    private ChatConnection connection;
    private Closeable fileResource;
    private SwingWorker<String, Void> fileTask;
    private boolean online;
    private long connectionAttempt;

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new ChatClient().window.setVisible(true));
    }

    private ChatClient() {
        JPanel content = panel(new BorderLayout(12, 12), BACKGROUND);
        content.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        content.add(connectionBar(), BorderLayout.NORTH);
        content.add(roomPanel(), BorderLayout.WEST);
        content.add(chatPanel(), BorderLayout.CENTER);
        content.add(memberPanel(), BorderLayout.EAST);
        window.setContentPane(content);
        window.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        window.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                disconnect();
            }
        });
        window.setMinimumSize(new Dimension(920, 510));
        window.setSize(1030, 650);
        window.setLocationByPlatform(true);
        window.getRootPane().setDefaultButton(connect);
        connect.addActionListener(event -> {
            if (connection == null) {
                connect();
            } else {
                disconnect();
            }
        });
        join.addActionListener(event -> joinRoom());
        roomName.addActionListener(event -> joinRoom());
        part.addActionListener(event -> leaveRoom());
        refresh.addActionListener(event -> requestMembers());
        rooms.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                showRoom();
                requestMembers();
            }
        });
        whisper.addActionListener(event -> updateControls());
        send.addActionListener(event -> sendMessage());
        message.addActionListener(event -> sendMessage());
        sendFileButton.addActionListener(event -> sendFile());
        receiveFileButton.addActionListener(event -> receiveFile());
        updateControls();
    }

    private JPanel connectionBar() {
        JPanel bar = panel(new BorderLayout(12, 4), BACKGROUND);
        JPanel title = panel(new BorderLayout(0, 4), BACKGROUND);
        JLabel titleLabel = label("채널 메신저", TEXT);
        titleLabel.setFont(titleLabel.getFont().deriveFont(Font.BOLD, 20f));
        title.add(titleLabel, BorderLayout.NORTH);
        title.add(status, BorderLayout.SOUTH);
        bar.add(title, BorderLayout.WEST);

        JPanel options = flow(BACKGROUND);
        options.add(labeled("서버 주소", host));
        options.add(labeled("채팅 포트", chatPort));
        options.add(labeled("닉네임", nickname));
        options.add(labeled("내 수신 포트", filePort));
        options.add(connect);
        bar.add(options, BorderLayout.EAST);
        return bar;
    }

    private JPanel roomPanel() {
        JPanel sidebar = panel(new BorderLayout(0, 10), PANEL);
        sidebar.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        sidebar.setPreferredSize(new Dimension(195, 0));
        sidebar.add(label("채팅방", TEXT), BorderLayout.NORTH);
        sidebar.add(scroll(rooms), BorderLayout.CENTER);
        JPanel actions = panel(new BorderLayout(0, 6), PANEL);
        actions.add(labeled("방 이름", roomName), BorderLayout.NORTH);
        JPanel buttons = panel(new GridLayout(1, 2, 6, 0), PANEL);
        buttons.add(join);
        buttons.add(part);
        actions.add(buttons, BorderLayout.SOUTH);
        sidebar.add(actions, BorderLayout.SOUTH);
        return sidebar;
    }

    private JPanel chatPanel() {
        JPanel center = panel(new BorderLayout(0, 10), PANEL);
        center.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        currentRoom.setFont(currentRoom.getFont().deriveFont(Font.BOLD, 17f));
        center.add(currentRoom, BorderLayout.NORTH);
        transcript.setEditable(false);
        transcript.setLineWrap(true);
        transcript.setWrapStyleWord(true);
        transcript.setFont(new Font(Font.DIALOG, Font.PLAIN, 15));
        transcript.setBackground(INPUT);
        transcript.setForeground(TEXT);
        transcript.setCaretColor(TEXT);
        transcript.setMargin(new java.awt.Insets(10, 12, 10, 12));
        center.add(scroll(transcript), BorderLayout.CENTER);

        JPanel composer = panel(new BorderLayout(0, 6), PANEL);
        JPanel controls = flow(PANEL);
        whisper.setBackground(PANEL);
        whisper.setForeground(TEXT);
        controls.add(whisper);
        controls.add(recipientLabel);
        controls.add(recipient);
        controls.add(sendFileButton);
        controls.add(receiveFileButton);
        composer.add(controls, BorderLayout.NORTH);

        JPanel entry = panel(new BorderLayout(8, 0), PANEL);
        entry.add(labeled("메시지", message), BorderLayout.CENTER);
        send.setBackground(ACCENT);
        send.setForeground(BACKGROUND);
        entry.add(send, BorderLayout.EAST);
        composer.add(entry, BorderLayout.SOUTH);
        center.add(composer, BorderLayout.SOUTH);
        return center;
    }

    private JPanel memberPanel() {
        JPanel sidebar = panel(new BorderLayout(0, 10), PANEL);
        sidebar.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        sidebar.setPreferredSize(new Dimension(153, 0));
        sidebar.add(label("참여자", TEXT), BorderLayout.NORTH);
        sidebar.add(scroll(members), BorderLayout.CENTER);
        sidebar.add(refresh, BorderLayout.SOUTH);
        return sidebar;
    }

    private void connect() {
        try {
            String address = host.getText().strip();
            String name = nickname.getText().strip();
            if (address.isEmpty()) {
                throw new IllegalArgumentException("서버 주소를 입력해 주세요.");
            }
            validateName(name, "닉네임");
            int port = parsePort(chatPort.getText().strip());
            clearRoomState();
            transcript.setText("");
            long attempt = ++connectionAttempt;
            connection = new ChatConnection(
                    assigned -> onSession(attempt, () -> {
                        online = true;
                        status.setText(assigned + " · 접속 중");
                        append("[접속] " + assigned);
                        updateControls();
                        roomName.requestFocusInWindow();
                    }),
                    packet -> onSession(attempt, () -> showPacket(packet)),
                    reason -> onSession(attempt, () -> {
                        boolean loggedIn = online;
                        disconnect();
                        append((loggedIn ? "[연결 종료] " : "[접속 실패] ") + reason);
                    }));
            status.setText("접속 중…");
            updateControls();
            connection.start(address, port, name);
        } catch (NumberFormatException e) {
            append("[입력 오류] 포트는 숫자로 입력해 주세요.");
        } catch (IllegalArgumentException e) {
            append("[입력 오류] " + e.getMessage());
        }
    }

    private void onSession(long attempt, Runnable action) {
        SwingUtilities.invokeLater(() -> {
            if (attempt == connectionAttempt) {
                action.run();
            }
        });
    }

    private void disconnect() {
        ++connectionAttempt;
        online = false;
        cancelFileTransfer();
        if (connection != null) {
            connection.close();
            connection = null;
        }
        clearRoomState();
        status.setText("연결 안 됨");
        updateControls();
    }

    private void clearRoomState() {
        roomModel.clear();
        memberModel.clear();
        showRoom();
    }

    private void updateControls() {
        boolean ready = connection == null;
        for (JTextField field : new JTextField[] {host, chatPort, nickname}) {
            field.setEnabled(ready);
        }
        connect.setText(ready ? "접속" : (online ? "연결 끊기" : "취소"));
        roomName.setEnabled(online);
        join.setEnabled(online);
        rooms.setEnabled(online);
        boolean hasRoom = online && rooms.getSelectedValue() != null;
        part.setEnabled(hasRoom);
        refresh.setEnabled(hasRoom);
        whisper.setEnabled(online);
        recipient.setEnabled(online && whisper.isSelected());
        boolean canSend = online && (hasRoom || whisper.isSelected());
        message.setEnabled(canSend);
        send.setEnabled(canSend);
        filePort.setEnabled(fileTask == null);
        sendFileButton.setEnabled(online && fileTask == null);
        receiveFileButton.setEnabled(sendFileButton.isEnabled());
    }

    private void joinRoom() {
        String name = roomName.getText().strip();
        try {
            validateName(name, "방 이름");
            if (!roomModel.contains(name) && queue("JOIN|" + name)) {
                roomModel.addElement(name);
            }
            rooms.setSelectedValue(name, true);
            if (roomModel.contains(name)) {
                roomName.setText("");
                message.requestFocusInWindow();
            }
        } catch (IllegalArgumentException e) {
            append("[입력 오류] " + e.getMessage());
        }
    }

    private void leaveRoom() {
        String room = rooms.getSelectedValue();
        if (room != null && queue("PART|" + room)) {
            roomModel.removeElement(room);
            if (!roomModel.isEmpty()) {
                rooms.setSelectedIndex(0);
            }
        }
    }

    private void showRoom() {
        String room = rooms.getSelectedValue();
        currentRoom.setText(room == null ? "메시지" : "메시지  /  보낼 방 #" + room);
        memberModel.clear();
        updateControls();
    }

    private void requestMembers() {
        String room = rooms.getSelectedValue();
        if (online && room != null) {
            queue("NAMES|" + room);
        }
    }

    private void sendMessage() {
        boolean direct = whisper.isSelected();
        String target = direct ? recipient.getText().strip() : rooms.getSelectedValue();
        String body = message.getText();
        if (target == null || body.isBlank()) {
            return;
        }

        try {
            String packet = messagePacket(direct ? "PRIVMSG" : "MSG",
                    direct ? "닉네임" : "방 이름", target, body);
            if (queue(packet)) {
                message.setText("");
            }
        } catch (IllegalArgumentException e) {
            append("[입력 오류] " + e.getMessage());
        }
    }

    private boolean queue(String packet) {
        if (online && connection.send(packet)) {
            return true;
        }
        append("[오류] 연결 상태를 확인해 주세요.");
        return false;
    }

    private void showPacket(String packet) {
        try {
            String[] fields = packet.split("\\|", -1);
            String room = rooms.getSelectedValue();
            if (fields[0].equals("USERS")) {
                if (fields.length != 3) {
                    throw new IllegalArgumentException("잘못된 참여자 목록");
                }
                if (fields[1].equals(room)) {
                    memberModel.clear();
                    if (!fields[2].isEmpty()) {
                        for (String member : fields[2].split(",")) {
                            memberModel.addElement(member);
                        }
                    }
                }
            } else {
                append(formatMessage(fields));
                if (fields[0].equals("SYS") && fields[1].equals(room)) {
                    requestMembers();
                }
            }
        } catch (IllegalArgumentException e) {
            append("[수신 오류] 서버 메시지 형식이 올바르지 않습니다.");
        }
    }

    private void sendFile() {
        JFileChooser dialog = new JFileChooser();
        if (dialog.showOpenDialog(window) != JFileChooser.APPROVE_OPTION || !online || fileTask != null) {
            return;
        }

        JTextField receiverHost = new JTextField("127.0.0.1", 12);
        JTextField receiverPort = new JTextField("5001", 5);
        JPanel destination = new JPanel(new GridLayout(2, 2, 6, 6));
        destination.add(new JLabel("상대 IP 주소"));
        destination.add(receiverHost);
        destination.add(new JLabel("상대 수신 포트"));
        destination.add(receiverPort);
        int action = JOptionPane.showConfirmDialog(window, destination, "파일 보내기",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (action != JOptionPane.OK_OPTION || !online || fileTask != null) {
            return;
        }

        try {
            String address = receiverHost.getText().strip();
            if (address.isEmpty()) {
                throw new IllegalArgumentException("상대 IP 주소를 입력해 주세요.");
            }
            int port = parsePort(receiverPort.getText().strip());
            Path file = dialog.getSelectedFile().toPath();
            FileSender sender = new FileSender();
            transfer(sender, "[파일] 상대에게 연결하는 중…", () ->
                    "[파일 송신] " + file.getFileName() + " (" + sender.send(address, port, file) + " bytes)");
        } catch (IllegalArgumentException e) {
            append("[파일 오류] " + e.getMessage());
        }
    }

    private void receiveFile() {
        try {
            int port = parsePort(filePort.getText().strip());
            FileReceiver receiver = new FileReceiver(port);
            transfer(receiver, "[파일] 포트 " + receiver.port() + "에서 수신 대기 중…",
                    () -> "[파일 수신] " + receiver.receive(Path.of("received")));
        } catch (IOException | IllegalArgumentException e) {
            append("[파일 오류] " + e.getMessage());
        }
    }

    private void cancelFileTransfer() {
        if (fileTask == null) {
            return;
        }
        SwingWorker<String, Void> task = fileTask;
        fileTask = null;
        try {
            fileResource.close();
        } catch (IOException e) {
            append("[파일 오류] " + e.getMessage());
        } finally {
            fileResource = null;
            task.cancel(true);
        }
    }

    private void transfer(Closeable resource, String progress, Callable<String> operation) {
        fileResource = resource;
        append(progress);
        fileTask = new SwingWorker<>() {
            @Override
            protected String doInBackground() throws Exception {
                try (resource) {
                    return operation.call();
                }
            }

            @Override
            protected void done() {
                if (fileTask != this) {
                    return;
                }
                try {
                    append(get());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    append("[파일 오류] " + e.getCause().getMessage());
                } finally {
                    fileTask = null;
                    fileResource = null;
                    updateControls();
                }
            }
        };
        updateControls();
        fileTask.execute();
    }

    private void append(String text) {
        transcript.append(text + "\n");
        transcript.setCaretPosition(transcript.getDocument().getLength());
    }

    private static int parsePort(String value) {
        int port = Integer.parseInt(value);
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("포트는 1~65535로 입력해 주세요.");
        }
        return port;
    }

    private static void validateName(String name, String label) {
        if (!ChatConnection.validName(name)) {
            throw new IllegalArgumentException(label + "에는 영문, 숫자, 한글만 사용할 수 있습니다.");
        }
    }

    private static String messagePacket(String command, String targetName, String target, String message) {
        validateName(target, targetName);
        String encoded = Base64.getEncoder().encodeToString(message.getBytes(StandardCharsets.UTF_8));
        return command + "|" + target + "|" + encoded;
    }

    private static String formatMessage(String[] fields) {
        switch (fields[0]) {
            case "CHAT":
                if (fields.length == 4) {
                    return "[" + fields[1] + "] " + fields[2] + ": " + ChatConnection.decode(fields[3]);
                }
                break;
            case "WHISPER":
                if (fields.length == 3) {
                    return "[귓속말] " + fields[1] + ": " + ChatConnection.decode(fields[2]);
                }
                break;
            case "SYS":
                if (fields.length == 3) {
                    return "[알림] " + fields[1] + ": " + ChatConnection.decode(fields[2]);
                }
                break;
            case "ERR":
                if (fields.length == 2) {
                    return "[오류] " + ChatConnection.decode(fields[1]);
                }
                break;
            default:
                break;
        }
        throw new IllegalArgumentException("알 수 없거나 잘못된 서버 패킷");
    }

    private static JPanel panel(java.awt.LayoutManager layout, Color background) {
        JPanel panel = new JPanel(layout);
        panel.setBackground(background);
        return panel;
    }

    private static JPanel flow(Color background) {
        return panel(new FlowLayout(FlowLayout.LEADING, 6, 3), background);
    }

    private static JPanel labeled(String text, JTextField field) {
        JPanel group = new JPanel();
        group.setLayout(new BoxLayout(group, BoxLayout.PAGE_AXIS));
        group.setOpaque(false);
        JLabel label = label(text, MUTED);
        label.setLabelFor(field);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        field.setAlignmentX(Component.LEFT_ALIGNMENT);
        group.add(label);
        group.add(Box.createVerticalStrut(4));
        group.add(field);
        return group;
    }

    private static JLabel label(String text, Color foreground) {
        JLabel label = new JLabel(text);
        label.setForeground(foreground);
        return label;
    }

    private static JTextField field(String text, int columns) {
        JTextField field = new JTextField(text, columns);
        field.setBackground(INPUT);
        field.setForeground(TEXT);
        field.setCaretColor(TEXT);
        field.setDisabledTextColor(MUTED);
        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(MUTED.darker()),
                BorderFactory.createEmptyBorder(6, 7, 6, 7)));
        return field;
    }

    private static JButton button(String text) {
        JButton button = new JButton(text);
        button.setBackground(INPUT);
        button.setForeground(TEXT);
        return button;
    }

    private static JList<String> list(DefaultListModel<String> items) {
        JList<String> list = new JList<>(items);
        list.setBackground(INPUT);
        list.setForeground(TEXT);
        list.setSelectionBackground(ACCENT);
        list.setSelectionForeground(BACKGROUND);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setFixedCellHeight(26);
        return list;
    }

    private static JScrollPane scroll(Component view) {
        JScrollPane scroll = new JScrollPane(view);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        return scroll;
    }
}

