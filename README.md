# Computer Network Assignment 2 - Multi-Room Chat Application

## 팀 정보 (11조)
* **팀원:** 이연우, 이근모 (22011816), 이성준, 김승수

---

## 담당 파트 상세 설명 — Part B: 메시지 처리 & 채팅방 (이근모 / 22011816)

애플리케이션 계층의 텍스트 프로토콜 설계, 채팅방 및 참여자 상태 관리, 수신 패킷 파싱·라우팅을 담당했습니다.

### 1. 담당 파일 구조
| 파일 경로 | 역할 |
| :--- | :--- |
| `src/common/PacketUtils.java` | 프로토콜 상수, UTF-8 고정 Base64 인코딩/디코딩, `\|` 패킷 분리, 닉네임/방 이름 유효성 검사, 송수신 패킷 빌더 |
| `src/server/ClientSession.java` | A 파트(`ClientHandler`)와 B 파트(`RoomManager`, `MessageRouter`) 간 연동 인터페이스 (`getNickname`, `sendMessage`) |
| `src/server/RoomManager.java` | 멀티스레드 안전한 채팅방 생성·입장·퇴장·빈 방 자동 제거, 방 브로드캐스트, 클라이언트 강제 종료 시 일괄 정리 |
| `src/server/MessageRouter.java` | 로그인 이후 수신된 패킷을 `JOIN`, `PART`, `MSG`, `PRIVMSG`, `NAMES` 명령어로 분기하여 검증 및 라우팅 |

---

### 2. 애플리케이션 계층 프로토콜 명세
* **전송 계층 및 인코딩:** TCP 소켓, `UTF-8` 고정
* **패킷 프레이밍:** 필드 구분자 `|`, 패킷 종료 `\n` (`BufferedReader.readLine()` / `PrintWriter.println()`)
* **Base64 적용 규칙:** 채팅 본문, 귓속말 내용, 시스템/에러 메시지는 `UTF-8` 기준 Base64로 인코딩하여 전송하며, 명령어·닉네임·방 이름은 원문을 사용합니다. (단, 닉네임과 방 이름은 영문·숫자·한글만 허용)

#### 클라이언트 → 서버
| 기능 | 패킷 포맷 (`\n` 제외) | 처리 내용 |
| :--- | :--- | :--- |
| 닉네임 등록 | `LOGIN\|닉네임` | 접속 직후 A 파트에서 중복 검사 및 등록 |
| 방 입장/생성 | `JOIN\|방이름` | 방이 없으면 자동 생성 후 입장, 본인 및 기존 참여자에게 `SYS` 알림 |
| 방 퇴장 | `PART\|방이름` | 방에서 제거(마지막 인원 퇴장 시 방 삭제), 본인 및 남은 참여자에게 `SYS` 알림 |
| 방 전체 채팅 | `MSG\|방이름\|Base64(메시지)` | 방 소속 여부 및 Base64 검증 후 해당 방 전체에 `CHAT` 브로드캐스트 |
| 귓속말 | `PRIVMSG\|대상닉네임\|Base64(메시지)` | 대상 사용자 조회 후 대상에게만 `WHISPER` 전송 |
| 방 인원 조회 | `NAMES\|방이름` | 해당 방 참여자 닉네임을 정렬하여 요청자에게 `USERS` 응답 (빈 방은 `USERS\|방이름\|`) |

#### 서버 → 클라이언트
| 기능 | 패킷 포맷 (`\n` 제외) |
| :--- | :--- |
| 로그인 성공 | `OK\|LOGIN\|닉네임` |
| 방 채팅 수신 | `CHAT\|방이름\|보낸사람\|Base64(메시지)` |
| 귓속말 수신 | `WHISPER\|보낸사람\|Base64(메시지)` |
| 방 인원 응답 | `USERS\|방이름\|닉네임1,닉네임2,...` |
| 시스템 알림 | `SYS\|방이름\|Base64(안내문구)` |
| 에러 응답 | `ERR\|Base64(에러사유)` |

---

### 3. 핵심 네트워킹 및 동시성 설계 포인트
1. **TCP 바이트 스트림 메시지 경계 처리 (Framing):**
   TCP는 메시지 경계가 없는 바이트 스트림이므로, 모든 패킷의 끝을 개행 문자(`\n`)로 정의하고 `BufferedReader.readLine()` 단위로 하나의 완전한 패킷을 분리합니다.
2. **구분자 충돌(Delimiter Collision) 방지:**
   사용자가 채팅 내용에 필드 구분자(`|`)나 줄바꿈(`\n`)을 입력해도 패킷 구조가 깨지지 않도록 자유 텍스트 페이로드에 `UTF-8` 고정 Base64 인코딩을 적용했습니다. 또한 닉네임과 방 이름은 정규식(`^[A-Za-z0-9가-힣]+$`)으로 `|`, 공백, 특수문자 입력을 사전 차단합니다.
3. **멀티스레드 동시성 제어:**
   * `RoomManager`는 `ConcurrentHashMap<String, Set<ClientSession>>`과 `ConcurrentHashMap.newKeySet()`을 사용하여 여러 클라이언트 스레드가 동시에 브로드캐스트·입장·퇴장을 수행해도 `ConcurrentModificationException`이 발생하지 않습니다.
   * `joinRoom()`과 `partRoom()`에 `compute` / `computeIfPresent`를 적용하여 마지막 인원 퇴장(빈 방 삭제)과 신규 인원 입장이 겹치는 경쟁 조건(race condition)을 원자적으로 방지합니다.
   * `ClientSession.sendMessage()` 구현체(`ClientHandler`)에 `synchronized`와 `PrintWriter(..., true, StandardCharsets.UTF_8)`를 적용하여 동시 브로드캐스트 시 소켓 출력 바이트가 섞이는 문제를 방지합니다.

---

### 4. 타 파트 연동 인터페이스
* **A 파트 (`ChatServer`, `ClientHandler`):**
  * `ClientHandler implements ClientSession` 구현 (`sendMessage()`는 `synchronized` 필수)
  * `MessageRouter router = new MessageRouter(roomManager, connectedClients::get);`
  * 로그인 이후 수신 패킷마다 `router.route(clientHandler, rawLine);` 호출
  * 연결 종료(`readLine() == null` 또는 `IOException`) 시 `roomManager.removeUserFromAllRooms(clientHandler);` 호출
* **C 파트 (`ChatClient`):**
  * `common.PacketUtils`의 패킷 빌더(`buildLogin`, `buildJoin`, `buildPart`, `buildMsg`, `buildPrivMsg`, `buildNames`)와 `splitPacket()`, `decodeBase64()`를 그대로 사용
