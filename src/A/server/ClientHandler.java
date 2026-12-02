//접속한 사람과 통신하는 파일
package A.server;

import B.chat.ClientSession;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.util.Base64;
import java.util.regex.Pattern;

// A파트: 클라이언트 한 명의 로그인, 메시지 송수신, 연결 종료를 맡는다.
public final class ClientHandler implements Runnable, ClientSession {
    private static final Pattern NAME_PATTERN = Pattern.compile("[A-Za-z0-9가-힣]+");
    private static final int LOGIN_TIMEOUT_MS = 10_000;

    private final Socket socket;
    private final ChatServer server;
    private final ChatServer.ChatCommands chat;

    private BufferedWriter output;
    private String nickname;

    ClientHandler(Socket socket, ChatServer server, ChatServer.ChatCommands chat) {
        this.socket = socket;
        this.server = server;
        this.chat = chat;
    }

    @Override
    public void run() {
        // 이 블록을 벗어나면 Java가 소켓을 닫는다. 로그인 실패로 일찍 돌아갈 때도 같다.
        try (socket) {
            socket.setSoTimeout(LOGIN_TIMEOUT_MS);
            BufferedReader input = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), UTF_8));
            output = new BufferedWriter(
                    new OutputStreamWriter(socket.getOutputStream(), UTF_8));

            // 팀 규칙에 따라 첫 줄은 로그인 요청이다. 로그인하면 읽기 시간 제한을 푼다.
            String firstLine = input.readLine();
            if (firstLine == null || !login(firstLine)) {
                return;
            }
            socket.setSoTimeout(0);

            // 줄바꿈까지 모아 읽고, 완성된 한 줄을 B에 넘긴다. null이면 연결의 끝이다.
            String line;
            while ((line = input.readLine()) != null) {
                chat.handle(this, line);
            }
        } catch (IOException e) {
            System.out.println("Client connection ended: " + e.getMessage());
        } finally {
            // 정상 종료, 읽기 오류, 로그인 실패 모두 같은 곳에서 연결 목록을 정리한다.
            server.removeConnection(this);
            if (nickname != null) {
                chat.disconnect(this);
            }
        }
    }

    // 등록 직후 다른 사람이 메시지를 보내도, 로그인 응답이 먼저 나가도록 deliver()와 같은 잠금을 쓴다.
    private synchronized boolean login(String line) {
        // |로 필드를 나눈다. 끝이 비어 있는 LOGIN|도 빈 닉네임으로 검사한다.
        String[] fields = line.split("\\|", -1);
        if (fields.length != 2 || !fields[0].equals("LOGIN") || !validName(fields[1])) {
            deliver(error("첫 메시지는 올바른 LOGIN 요청이어야 합니다."));
            return false;
        }

        nickname = fields[1];
        if (!server.register(this)) {
            nickname = null;
            deliver(error("이미 사용 중인 닉네임입니다."));
            return false;
        }

        deliver("OK|LOGIN|" + nickname);
        return true;
    }

    public String nickname() {
        return nickname;
    }

    @Override
    public String getNickname() {
        return nickname();
    }

    @Override
    public void sendMessage(String packet) {
        deliver(packet);
    }

    // synchronized가 붙어 있어 같은 연결의 쓰기 작업은 한 번에 한 스레드만 수행한다.
    public synchronized void deliver(String packet) {
        try {
            output.write(packet);
            output.write('\n');
            // 버퍼에 모아 둔 내용을 지금 소켓으로 보낸다.
            output.flush();
        } catch (IOException e) {
            // 수신자의 소켓을 닫으면 수신자 담당 스레드가 연결을 정리한다.
            closeSocket();
        }
    }

    void closeSocket() {
        try {
            socket.close();
        } catch (IOException ignored) {
            // 종료 중 발생한 오류는 이 연결의 정리를 막지 않는다.
        }
    }

    public static boolean validName(String name) {
        return NAME_PATTERN.matcher(name).matches();
    }

    public static String error(String reason) {
        return "ERR|" + Base64.getEncoder().encodeToString(reason.getBytes(UTF_8));
    }
}
