package B.chat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Team: 11조 (이연우, 이근모, 이성준, 김승수)
 * Author: 이근모 / 22011816 (Part B - Message Handling & Chat Room)
 *
 * 멀티스레드 환경에서 채팅방과 참여자를 관리한다.
 * ConcurrentHashMap과 newKeySet()을 사용해 동시 접속/브로드캐스트 시
 * ConcurrentModificationException을 방지한다.
 */
public class RoomManager {

    private final ConcurrentHashMap<String, Set<ClientSession>> rooms = new ConcurrentHashMap<>();

    /** 방에 입장 (방이 없으면 자동 생성). 새로 입장하면 true, 이미 참여 중이면 false */
    public boolean joinRoom(String roomName, ClientSession client) {
        Set<ClientSession> members = rooms.computeIfAbsent(roomName, k -> ConcurrentHashMap.newKeySet());
        return members.add(client);
    }

    /** 방에서 퇴장 (마지막 인원이 나가면 빈 방 제거). 퇴장 성공 시 true */
    public boolean partRoom(String roomName, ClientSession client) {
        Set<ClientSession> members = rooms.get(roomName);
        if (members == null || !members.remove(client)) {
            return false;
        }
        if (members.isEmpty()) {
            rooms.remove(roomName, members);
        }
        return true;
    }

    /** 해당 방에 참여 중인지 확인 */
    public boolean isMember(String roomName, ClientSession client) {
        Set<ClientSession> members = rooms.get(roomName);
        return members != null && members.contains(client);
    }

    /** 방 참여자 닉네임을 정렬해서 반환 (빈 방이면 빈 리스트) */
    public List<String> getUserNicknames(String roomName) {
        Set<ClientSession> members = rooms.get(roomName);
        if (members == null || members.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> nicknames = new ArrayList<>();
        for (ClientSession member : members) {
            if (member.getNickname() != null) {
                nicknames.add(member.getNickname());
            }
        }
        Collections.sort(nicknames);
        return nicknames;
    }

    /** 방 전체에 패킷 브로드캐스트 */
    public void broadcast(String roomName, String packet) {
        broadcastExcept(roomName, packet, null);
    }

    /** 특정 사용자를 제외한 방 참여자에게 패킷 브로드캐스트 */
    public void broadcastExcept(String roomName, String packet, ClientSession excluded) {
        Set<ClientSession> members = rooms.get(roomName);
        if (members == null) {
            return;
        }
        for (ClientSession member : members) {
            if (!member.equals(excluded)) {
                member.sendMessage(packet);
            }
        }
    }

    /** 클라이언트 연결 종료 시 속한 모든 방에서 제거하고 남은 인원에게 퇴장 알림 전송 */
    public void removeUserFromAllRooms(ClientSession client) {
        String nickname = client.getNickname();
        for (String roomName : new ArrayList<>(rooms.keySet())) {
            if (partRoom(roomName, client) && nickname != null) {
                broadcast(roomName, PacketUtils.buildSys(roomName, "[" + nickname + "]님이 퇴장했습니다."));
            }
        }
    }
}
