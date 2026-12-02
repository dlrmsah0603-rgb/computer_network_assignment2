package B.chat;

/**
 * Team: 11조 (이연우, 이근모, 이성준, 김승수)
 * Author: 이근모 / 22011816 (Part B - Message Handling & Chat Room)
 *
 * A 파트(ClientHandler)와 B 파트(RoomManager, MessageRouter) 간 연동 인터페이스.
 *
 * A 파트의 ClientHandler는 이 인터페이스를 구현(implements ClientSession)하고,
 * 멀티스레드 브로드캐스트 시 출력 스트림이 섞이지 않도록 실제 소켓 쓰기를
 * synchronized로 직렬화한다.
 * Combined에서는 sendMessage()가 동기화된 deliver()에 위임하며, UTF-8과 flush()를 사용한다.
 */
public interface ClientSession {

    /**
     * 로그인으로 등록된 클라이언트 닉네임을 반환한다.
     * 로그인 전이면 null을 반환할 수 있다.
     */
    String getNickname();

    /**
     * 포맷이 완성된 한 줄 패킷(개행 제외)을 클라이언트로 전송한다.
     * 구현체는 반드시 synchronized로 동기화하여 동시 브로드캐스트 시 바이트 섞임을 방지해야 한다.
     */
    void sendMessage(String formattedMessage);
}
