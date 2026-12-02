package B.chat;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collection;
import java.util.regex.Pattern;

/**
 * Team: 11조 (이연우, 이근모, 이성준, 김승수)
 * Author: 이근모 / 22011816 (Part B - Message Handling & Chat Room)
 *
 * 애플리케이션 계층 텍스트 프로토콜 유틸리티.
 * - 필드 구분자 '|', 패킷 종료 '\n' (readLine() 기반)
 * - 자유 텍스트 페이로드는 UTF-8 Base64로 인코딩하여 구분자 충돌('|', '\n')을 방지한다.
 */
public final class PacketUtils {

    private static final Pattern NAME_PATTERN = Pattern.compile("^[A-Za-z0-9가-힣]+$");

    private PacketUtils() {
    }

    /** 닉네임·방 이름 유효성 검사 (영문, 숫자, 한글만 허용) */
    public static boolean isValidName(String value) {
        return value != null && NAME_PATTERN.matcher(value).matches();
    }

    /** UTF-8 문자열 -> Base64 인코딩 */
    public static String encodeBase64(String plainText) {
        return Base64.getEncoder().encodeToString(plainText.getBytes(StandardCharsets.UTF_8));
    }

    /** Base64 -> UTF-8 문자열 디코딩 (형식 오류 시 IllegalArgumentException) */
    public static String decodeBase64(String base64Text) {
        return new String(Base64.getDecoder().decode(base64Text), StandardCharsets.UTF_8);
    }

    /** '|' 기준으로 필드 분리 (빈 마지막 필드도 유지하기 위해 limit = -1 사용) */
    public static String[] splitPacket(String rawLine) {
        return rawLine.split("\\|", -1);
    }

    // Server -> Client 응답 패킷 조립
    public static String buildChat(String room, String sender, String message) {
        return "CHAT|" + room + "|" + sender + "|" + encodeBase64(message);
    }

    public static String buildWhisper(String sender, String message) {
        return "WHISPER|" + sender + "|" + encodeBase64(message);
    }

    public static String buildUsers(String room, Collection<String> nicknames) {
        return "USERS|" + room + "|" + String.join(",", nicknames);
    }

    public static String buildSys(String room, String notice) {
        return "SYS|" + room + "|" + encodeBase64(notice);
    }

    public static String buildErr(String reason) {
        return "ERR|" + encodeBase64(reason);
    }
}
