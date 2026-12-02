package common;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collection;
import java.util.regex.Pattern;

/**
 * Team: 11조 (이연우, 이근모, 이성준, 김승수)
 * Author: 이근모 / 22011816 (Part B - Message Handling & Chat Room)
 *
 * 애플리케이션 계층 텍스트 프로토콜 유틸리티.
 * - 프레이밍: 필드 구분자 '|', 패킷 종료 '\n' (BufferedReader.readLine() / PrintWriter.println() 기반)
 * - 구분자 충돌(Delimiter Collision) 방지: 자유 텍스트 페이로드(채팅, 귓속말, 시스템/에러 문구)는
 *   UTF-8 고정 Base64 인코딩을 적용한다.
 */
public final class PacketUtils {

    public static final String DELIMITER = "|";
    private static final String DELIMITER_REGEX = "\\|";

    // Client -> Server commands
    public static final String CMD_LOGIN = "LOGIN";
    public static final String CMD_JOIN = "JOIN";
    public static final String CMD_PART = "PART";
    public static final String CMD_MSG = "MSG";
    public static final String CMD_PRIVMSG = "PRIVMSG";
    public static final String CMD_NAMES = "NAMES";

    // Server -> Client responses
    public static final String RES_OK = "OK";
    public static final String RES_CHAT = "CHAT";
    public static final String RES_WHISPER = "WHISPER";
    public static final String RES_USERS = "USERS";
    public static final String RES_SYS = "SYS";
    public static final String RES_ERR = "ERR";

    // 닉네임/방 이름 허용 규칙: 영문, 숫자, 한글만 허용 (C 파트 ChatConnection.NAME_PATTERN과 동일)
    private static final Pattern IDENTIFIER_PATTERN = Pattern.compile("^[A-Za-z0-9가-힣]+$");

    private PacketUtils() {
    }

    /**
     * 닉네임 또는 채팅방 이름의 유효성을 검사한다.
     * 구분자('|'), 공백, 쉼표(',') 등이 포함되면 false를 반환한다.
     */
    public static boolean isValidIdentifier(String value) {
        return value != null && !value.isEmpty() && IDENTIFIER_PATTERN.matcher(value).matches();
    }

    /**
     * UTF-8 문자열을 Base64 문자열로 인코딩한다.
     */
    public static String encodeBase64(String plainText) {
        if (plainText == null) {
            return "";
        }
        return Base64.getEncoder().encodeToString(plainText.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Base64 문자열을 UTF-8 원문 문자열로 디코딩한다.
     * 형식이 올바르지 않으면 IllegalArgumentException이 발생한다.
     */
    public static String decodeBase64(String base64Text) {
        if (base64Text == null) {
            throw new IllegalArgumentException("Base64 payload is null");
        }
        byte[] decodedBytes = Base64.getDecoder().decode(base64Text);
        return new String(decodedBytes, StandardCharsets.UTF_8);
    }

    /**
     * 개행 문자가 제거된 한 줄 패킷을 '|' 기준으로 분리한다.
     * 빈 trailing 필드도 유지하기 위해 limit = -1을 사용한다.
     */
    public static String[] splitPacket(String rawLine) {
        if (rawLine == null) {
            return new String[0];
        }
        String normalized = rawLine.endsWith("\r")
                ? rawLine.substring(0, rawLine.length() - 1)
                : rawLine;
        return normalized.split(DELIMITER_REGEX, -1);
    }

    // =========================================================================
    // Client -> Server 패킷 빌더 (C 파트 공용)
    // =========================================================================

    public static String buildLogin(String nickname) {
        return CMD_LOGIN + DELIMITER + nickname;
    }

    public static String buildJoin(String roomName) {
        return CMD_JOIN + DELIMITER + roomName;
    }

    public static String buildPart(String roomName) {
        return CMD_PART + DELIMITER + roomName;
    }

    public static String buildMsg(String roomName, String plainMessage) {
        return CMD_MSG + DELIMITER + roomName + DELIMITER + encodeBase64(plainMessage);
    }

    public static String buildPrivMsg(String targetNickname, String plainMessage) {
        return CMD_PRIVMSG + DELIMITER + targetNickname + DELIMITER + encodeBase64(plainMessage);
    }

    public static String buildNames(String roomName) {
        return CMD_NAMES + DELIMITER + roomName;
    }

    // =========================================================================
    // Server -> Client 패킷 빌더 (A, B 파트 공용)
    // =========================================================================

    public static String buildOkLogin(String nickname) {
        return RES_OK + DELIMITER + CMD_LOGIN + DELIMITER + nickname;
    }

    public static String buildChat(String roomName, String sender, String plainMessage) {
        return RES_CHAT + DELIMITER + roomName + DELIMITER + sender + DELIMITER + encodeBase64(plainMessage);
    }

    public static String buildWhisper(String sender, String plainMessage) {
        return RES_WHISPER + DELIMITER + sender + DELIMITER + encodeBase64(plainMessage);
    }

    public static String buildUsers(String roomName, Collection<String> nicknames) {
        String joined = (nicknames == null || nicknames.isEmpty())
                ? ""
                : String.join(",", nicknames);
        return RES_USERS + DELIMITER + roomName + DELIMITER + joined;
    }

    public static String buildSys(String roomName, String plainNotice) {
        return RES_SYS + DELIMITER + roomName + DELIMITER + encodeBase64(plainNotice);
    }

    public static String buildErr(String plainReason) {
        return RES_ERR + DELIMITER + encodeBase64(plainReason);
    }
}
