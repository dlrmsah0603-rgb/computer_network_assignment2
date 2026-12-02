package B.chat;

import java.util.List;
import java.util.function.Function;

/**
 * Team: 11조 (이연우, 이근모, 이성준, 김승수)
 * Author: 이근모 / 22011816 (Part B - Message Handling & Chat Room)
 *
 * 로그인 이후 수신한 한 줄 패킷을 파싱하고
 * 명령어(JOIN, PART, MSG, PRIVMSG, NAMES)별로 라우팅한다.
 */
public class MessageRouter {

    private final RoomManager roomManager;
    private final Function<String, ? extends ClientSession> userLookup;

    public MessageRouter(RoomManager roomManager, Function<String, ? extends ClientSession> userLookup) {
        this.roomManager = roomManager;
        this.userLookup = userLookup;
    }

    /** 수신한 패킷 1줄을 명령어별 핸들러로 분기 */
    public void route(ClientSession sender, String rawLine) {
        if (sender == null || sender.getNickname() == null || rawLine == null || rawLine.isBlank()) {
            return;
        }

        String[] parts = PacketUtils.splitPacket(rawLine);
        switch (parts[0]) {
            case "JOIN" -> handleJoin(sender, parts);
            case "PART" -> handlePart(sender, parts);
            case "MSG" -> handleMsg(sender, parts);
            case "PRIVMSG" -> handlePrivMsg(sender, parts);
            case "NAMES" -> handleNames(sender, parts);
            default -> sender.sendMessage(PacketUtils.buildErr("지원하지 않는 명령어입니다: " + parts[0]));
        }
    }

    // JOIN|방이름
    private void handleJoin(ClientSession sender, String[] parts) {
        if (parts.length != 2 || !PacketUtils.isValidName(parts[1])) {
            sender.sendMessage(PacketUtils.buildErr("올바르지 않은 방 이름입니다."));
            return;
        }
        String room = parts[1];
        if (!roomManager.joinRoom(room, sender)) {
            sender.sendMessage(PacketUtils.buildErr("이미 입장한 채팅방입니다: " + room));
            return;
        }
        sender.sendMessage(PacketUtils.buildSys(room, room + " 방에 입장했습니다."));
        roomManager.broadcastExcept(room, PacketUtils.buildSys(room, "[" + sender.getNickname() + "]님이 입장했습니다."), sender);
    }

    // PART|방이름
    private void handlePart(ClientSession sender, String[] parts) {
        if (parts.length != 2 || !PacketUtils.isValidName(parts[1])) {
            sender.sendMessage(PacketUtils.buildErr("올바르지 않은 방 이름입니다."));
            return;
        }
        String room = parts[1];
        if (!roomManager.partRoom(room, sender)) {
            sender.sendMessage(PacketUtils.buildErr("참여 중인 채팅방이 아닙니다: " + room));
            return;
        }
        sender.sendMessage(PacketUtils.buildSys(room, room + " 방에서 퇴장했습니다."));
        roomManager.broadcast(room, PacketUtils.buildSys(room, "[" + sender.getNickname() + "]님이 퇴장했습니다."));
    }

    // MSG|방이름|Base64(메시지)
    private void handleMsg(ClientSession sender, String[] parts) {
        if (parts.length != 3 || !PacketUtils.isValidName(parts[1])) {
            sender.sendMessage(PacketUtils.buildErr("형식 오류: MSG|방이름|Base64(메시지)"));
            return;
        }
        String room = parts[1];
        if (!roomManager.isMember(room, sender)) {
            sender.sendMessage(PacketUtils.buildErr("먼저 채팅방에 입장해야 합니다: " + room));
            return;
        }
        String message = decodeMessage(sender, parts[2]);
        if (message == null) {
            return;
        }
        roomManager.broadcast(room, PacketUtils.buildChat(room, sender.getNickname(), message));
    }

    // PRIVMSG|대상닉네임|Base64(메시지)
    private void handlePrivMsg(ClientSession sender, String[] parts) {
        if (parts.length != 3 || !PacketUtils.isValidName(parts[1])) {
            sender.sendMessage(PacketUtils.buildErr("형식 오류: PRIVMSG|대상닉네임|Base64(메시지)"));
            return;
        }
        String message = decodeMessage(sender, parts[2]);
        if (message == null) {
            return;
        }
        ClientSession target = userLookup.apply(parts[1]);
        if (target == null) {
            sender.sendMessage(PacketUtils.buildErr("존재하지 않는 사용자입니다: " + parts[1]));
            return;
        }
        target.sendMessage(PacketUtils.buildWhisper(sender.getNickname(), message));
    }

    // NAMES|방이름
    private void handleNames(ClientSession sender, String[] parts) {
        if (parts.length != 2 || !PacketUtils.isValidName(parts[1])) {
            sender.sendMessage(PacketUtils.buildErr("올바르지 않은 방 이름입니다."));
            return;
        }
        List<String> nicknames = roomManager.getUserNicknames(parts[1]);
        sender.sendMessage(PacketUtils.buildUsers(parts[1], nicknames));
    }

    /** Base64 본문을 디코딩하고, 비어 있거나 형식이 잘못되면 ERR 전송 후 null 반환 */
    private String decodeMessage(ClientSession sender, String base64Text) {
        try {
            String decoded = PacketUtils.decodeBase64(base64Text);
            if (decoded.isEmpty()) {
                sender.sendMessage(PacketUtils.buildErr("빈 메시지는 전송할 수 없습니다."));
                return null;
            }
            return decoded;
        } catch (IllegalArgumentException e) {
            sender.sendMessage(PacketUtils.buildErr("잘못된 Base64 메시지 형식입니다."));
            return null;
        }
    }
}
