package server;

import common.PacketUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Team: 11조 (이연우, 이근모, 이성준, 김승수)
 * Author: 이근모 / 22011816 (Part B - Message Handling & Chat Room)
 *
 * 멀티스레드 환경에서 채팅방 목록과 방별 참여자를 안전하게 관리하는 매니저.
 * - ConcurrentHashMap과 ConcurrentHashMap.newKeySet()을 사용하여 순회 중 수정으로 인한
 *   ConcurrentModificationException을 방지한다.
 * - 방 입장(joinRoom)과 빈 방 제거(partRoom)에 compute/computeIfPresent를 사용하여
 *   빈 방 삭제와 신규 입장이 겹치는 경쟁 조건(race condition)을 원자적으로 방지한다.
 */
public class RoomManager {

    private final ConcurrentHashMap<String, Set<ClientSession>> rooms = new ConcurrentHashMap<>();

    /**
     * 사용자를 채팅방에 입장시킨다. 방이 없으면 자동 생성된다.
     *
     * @return 새로 입장했으면 true, 이미 참여 중이었으면 false
     */
    public boolean joinRoom(String roomName, ClientSession client) {
        AtomicBoolean added = new AtomicBoolean(false);
        rooms.compute(roomName, (key, members) -> {
            if (members == null) {
                members = ConcurrentHashMap.newKeySet();
            }
            added.set(members.add(client));
            return members;
        });
        return added.get();
    }

    /**
     * 사용자를 채팅방에서 퇴장시킨다. 퇴장 후 방이 비면 맵에서 자동으로 제거한다.
     *
     * @return 정상 퇴장했으면 true, 방이 없거나 참여 중이 아니었으면 false
     */
    public boolean partRoom(String roomName, ClientSession client) {
        AtomicBoolean removed = new AtomicBoolean(false);
        rooms.computeIfPresent(roomName, (key, members) -> {
            if (members.remove(client)) {
                removed.set(true);
            }
            return members.isEmpty() ? null : members;
        });
        return removed.get();
    }

    /**
     * 특정 사용자가 해당 채팅방에 참여 중인지 확인한다.
     */
    public boolean isMember(String roomName, ClientSession client) {
        Set<ClientSession> members = rooms.get(roomName);
        return members != null && members.contains(client);
    }

    /**
     * 해당 채팅방이 현재 존재하는지 확인한다.
     */
    public boolean roomExists(String roomName) {
        return rooms.containsKey(roomName);
    }

    /**
     * 현재 활성화된 모든 채팅방 이름 목록을 반환한다.
     */
    public Set<String> getRoomNames() {
        return Collections.unmodifiableSet(rooms.keySet());
    }

    /**
     * 특정 채팅방에 참여 중인 사용자 닉네임 목록을 정렬하여 반환한다.
     */
    public List<String> getUserNicknames(String roomName) {
        Set<ClientSession> members = rooms.get(roomName);
        if (members == null || members.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> nicknames = new ArrayList<>();
        for (ClientSession member : members) {
            String nick = member.getNickname();
            if (nick != null) {
                nicknames.add(nick);
            }
        }
        Collections.sort(nicknames);
        return nicknames;
    }

    /**
     * 채팅방의 모든 참여자에게 포맷된 패킷을 브로드캐스트한다.
     */
    public void broadcast(String roomName, String formattedPacket) {
        broadcastExcept(roomName, formattedPacket, null);
    }

    /**
     * 특정 사용자를 제외한 채팅방 참여자들에게 포맷된 패킷을 브로드캐스트한다.
     */
    public void broadcastExcept(String roomName, String formattedPacket, ClientSession excluded) {
        Set<ClientSession> members = rooms.get(roomName);
        if (members == null) {
            return;
        }
        for (ClientSession member : members) {
            if (excluded != null && member.equals(excluded)) {
                continue;
            }
            member.sendMessage(formattedPacket);
        }
    }

    /**
     * A 파트(ClientHandler) 연동용: 클라이언트 연결 종료(readLine() == null 또는 IOException) 시
     * 해당 사용자가 속한 모든 방에서 제거하고, 남아 있는 인원들에게 퇴장 알림을 브로드캐스트한다.
     *
     * @return 사용자가 제거된 채팅방 이름 목록
     */
    public List<String> removeUserFromAllRooms(ClientSession client) {
        List<String> leftRooms = new ArrayList<>();
        String nickname = client.getNickname();

        for (String roomName : new ArrayList<>(rooms.keySet())) {
            if (partRoom(roomName, client)) {
                leftRooms.add(roomName);
                if (nickname != null) {
                    String notice = PacketUtils.buildSys(roomName, "[" + nickname + "]님이 퇴장했습니다.");
                    broadcast(roomName, notice);
                }
            }
        }
        return leftRooms;
    }
}
