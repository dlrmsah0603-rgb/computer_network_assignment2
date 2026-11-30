package server;

import common.PacketUtils;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * Team: 11조 (이연우, 이근모, 이성준, 김승수)
 * Author: 이근모 / 22011816 (Part B - Message Handling & Chat Room)
 *
 * 로그인 완료 후 클라이언트로부터 수신한 한 줄 패킷을 파싱하고
 * 명령어(JOIN, PART, MSG, PRIVMSG, NAMES)에 따라 적절한 처리를 라우팅한다.
 *
 * A 파트 연동 방법:
 *   MessageRouter router = new MessageRouter(roomManager, connectedClients::get);
 *   router.route(clientHandler, rawLine);
 */
public class MessageRouter {

    private final RoomManager roomManager;
    private final Function<String, ? extends ClientSession> userLookup;

    /**
     * @param roomManager 채팅방 매니저
     * @param userLookup  닉네임으로 접속 중인 ClientSession을 조회하는 함수 (예: connectedClients::get)
     */
    public MessageRouter(RoomManager roomManager, Function<String, ? extends ClientSession> userLookup) {
        this.roomManager = Objects.requireNonNull(roomManager, "roomManager must not be null");
        this.userLookup = Objects.requireNonNull(userLookup, "userLookup must not be null");
    }

    /**
     * 수신한 원문 한 줄 패킷을 파싱하여 명령어별 핸들러로 분기한다.
     */
    public void route(ClientSession sender, String rawLine) {
        if (sender == null) {
            return;
        }
        if (sender.getNickname() == null || sender.getNickname().isEmpty()) {
            sender.sendMessage(PacketUtils.buildErr("먼저 로그인해야 합니다."));
            return;
        }
        if (rawLine == null || rawLine.trim().isEmpty()) {
            sender.sendMessage(PacketUtils.buildErr("빈 패킷은 처리할 수 없습니다."));
            return;
        }

        String[] parts = PacketUtils.splitPacket(rawLine);
        String command = parts[0];

        switch (command) {
            case PacketUtils.CMD_JOIN:
                handleJoin(sender, parts);
                break;
            case PacketUtils.CMD_PART:
                handlePart(sender, parts);
                break;
            case PacketUtils.CMD_MSG:
                handleMsg(sender, parts);
                break;
            case PacketUtils.CMD_PRIVMSG:
                handlePrivMsg(sender, parts);
                break;
            case PacketUtils.CMD_NAMES:
                handleNames(sender, parts);
                break;
            default:
                sender.sendMessage(PacketUtils.buildErr("지원하지 않는 명령어입니다: " + command));
                break;
        }
    }

    // JOIN|방이름
    private void handleJoin(ClientSession sender, String[] parts) {
        if (parts.length != 2) {
            sender.sendMessage(PacketUtils.buildErr("형식 오류: JOIN|방이름"));
            return;
        }
        String roomName = parts[1];
        if (!PacketUtils.isValidIdentifier(roomName)) {
            sender.sendMessage(PacketUtils.buildErr("방 이름에는 영문, 숫자, 한글, '_', '-'만 사용할 수 있습니다."));
            return;
        }

        boolean joined = roomManager.joinRoom(roomName, sender);
        if (!joined) {
            sender.sendMessage(PacketUtils.buildErr("이미 입장한 채팅방입니다: " + roomName));
            return;
        }

        sender.sendMessage(PacketUtils.buildSys(roomName, roomName + " 방에 입장했습니다."));
        roomManager.broadcastExcept(
                roomName,
                PacketUtils.buildSys(roomName, "[" + sender.getNickname() + "]님이 입장했습니다."),
                sender
        );
    }

    // PART|방이름
    private void handlePart(ClientSession sender, String[] parts) {
        if (parts.length != 2) {
            sender.sendMessage(PacketUtils.buildErr("형식 오류: PART|방이름"));
            return;
        }
        String roomName = parts[1];
        if (!PacketUtils.isValidIdentifier(roomName)) {
            sender.sendMessage(PacketUtils.buildErr("올바르지 않은 방 이름입니다."));
            return;
        }

        boolean removed = roomManager.partRoom(roomName, sender);
        if (!removed) {
            sender.sendMessage(PacketUtils.buildErr("참여 중인 채팅방이 아닙니다: " + roomName));
            return;
        }

        sender.sendMessage(PacketUtils.buildSys(roomName, roomName + " 방에서 퇴장했습니다."));
        roomManager.broadcast(
                roomName,
                PacketUtils.buildSys(roomName, "[" + sender.getNickname() + "]님이 퇴장했습니다.")
        );
    }

    // MSG|방이름|Base64(메시지)
    private void handleMsg(ClientSession sender, String[] parts) {
        if (parts.length != 3) {
            sender.sendMessage(PacketUtils.buildErr("형식 오류: MSG|방이름|Base64(메시지)"));
            return;
        }
        String roomName = parts[1];
        if (!PacketUtils.isValidIdentifier(roomName)) {
            sender.sendMessage(PacketUtils.buildErr("올바르지 않은 방 이름입니다."));
            return;
        }
        if (!roomManager.isMember(roomName, sender)) {
            sender.sendMessage(PacketUtils.buildErr("해당 채팅방에 먼저 입장해야 합니다: " + roomName));
            return;
        }

        String decodedMessage;
        try {
            decodedMessage = PacketUtils.decodeBase64(parts[2]);
        } catch (IllegalArgumentException e) {
            sender.sendMessage(PacketUtils.buildErr("잘못된 Base64 메시지 형식입니다."));
            return;
        }
        if (decodedMessage.isEmpty()) {
            sender.sendMessage(PacketUtils.buildErr("빈 메시지는 전송할 수 없습니다."));
            return;
        }

        String chatPacket = PacketUtils.buildChat(roomName, sender.getNickname(), decodedMessage);
        roomManager.broadcast(roomName, chatPacket);
    }

    // PRIVMSG|대상닉네임|Base64(메시지)
    private void handlePrivMsg(ClientSession sender, String[] parts) {
        if (parts.length != 3) {
            sender.sendMessage(PacketUtils.buildErr("형식 오류: PRIVMSG|대상닉네임|Base64(메시지)"));
            return;
        }
        String targetNickname = parts[1];
        if (!PacketUtils.isValidIdentifier(targetNickname)) {
            sender.sendMessage(PacketUtils.buildErr("올바르지 않은 대상 닉네임입니다."));
            return;
        }

        String decodedMessage;
        try {
            decodedMessage = PacketUtils.decodeBase64(parts[2]);
        } catch (IllegalArgumentException e) {
            sender.sendMessage(PacketUtils.buildErr("잘못된 Base64 메시지 형식입니다."));
            return;
        }
        if (decodedMessage.isEmpty()) {
            sender.sendMessage(PacketUtils.buildErr("빈 귓속말은 전송할 수 없습니다."));
            return;
        }

        ClientSession target = userLookup.apply(targetNickname);
        if (target == null) {
            sender.sendMessage(PacketUtils.buildErr("존재하지 않는 사용자입니다: " + targetNickname));
            return;
        }

        String whisperPacket = PacketUtils.buildWhisper(sender.getNickname(), decodedMessage);
        target.sendMessage(whisperPacket);
    }

    // NAMES|방이름
    private void handleNames(ClientSession sender, String[] parts) {
        if (parts.length != 2) {
            sender.sendMessage(PacketUtils.buildErr("형식 오류: NAMES|방이름"));
            return;
        }
        String roomName = parts[1];
        if (!PacketUtils.isValidIdentifier(roomName)) {
            sender.sendMessage(PacketUtils.buildErr("올바르지 않은 방 이름입니다."));
            return;
        }
        if (!roomManager.roomExists(roomName)) {
            sender.sendMessage(PacketUtils.buildErr("존재하지 않는 채팅방입니다: " + roomName));
            return;
        }

        List<String> nicknames = roomManager.getUserNicknames(roomName);
        sender.sendMessage(PacketUtils.buildUsers(roomName, nicknames));
    }
}
