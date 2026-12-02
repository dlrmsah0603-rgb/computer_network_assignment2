//새 접속을 받는 파일
package A.server;

import B.chat.MessageRouter;
import B.chat.RoomManager;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

// A파트: 새 TCP 연결을 받고, 로그인한 사용자를 관리한다.
public final class ChatServer {
    private static final int DEFAULT_PORT = 5000;
    private static final int MAX_CONNECTIONS = 16;

    // 서버를 닫을 때는 로그인 전인 연결도 닫아야 하므로 전체 연결을 따로 기록한다.
    private final Set<ClientHandler> connections = ConcurrentHashMap.newKeySet();
    // 여러 작업 스레드가 함께 쓰는 접속자 목록이다. 닉네임으로 연결을 찾는다.
    private final ConcurrentHashMap<String, ClientHandler> users = new ConcurrentHashMap<>();

    public static void main(String[] args) throws IOException {
        int port = args.length == 0 ? DEFAULT_PORT : Integer.parseInt(args[0]);
        ChatServer server = new ChatServer();

        RoomManager rooms = new RoomManager();
        MessageRouter router = new MessageRouter(rooms, server::findUser);
        server.serve(port, new ChatCommands() {
            @Override
            public void handle(ClientHandler sender, String line) {
                router.route(sender, line);
            }

            @Override
            public void disconnect(ClientHandler sender) {
                rooms.removeUserFromAllRooms(sender);
            }
        });
    }

    public void serve(int port, ChatCommands chat) throws IOException {
        // 연결 하나가 작업 스레드 하나를 쓴다. 16개가 모두 사용 중이면 새 연결은 대기열에 쌓지 않는다.
        ExecutorService workers = new ThreadPoolExecutor(
                MAX_CONNECTIONS, MAX_CONNECTIONS, 0, TimeUnit.SECONDS, new SynchronousQueue<>());

        try (ServerSocket listener = new ServerSocket(port)) {
            System.out.println("Chat server listening on port " + listener.getLocalPort());
            while (true) {
                // accept()는 접속을 기다렸다가, 접속한 한 사람과 통신할 소켓을 돌려준다.
                Socket socket = listener.accept();
                ClientHandler client = new ClientHandler(socket, this, chat);
                connections.add(client);
                try {
                    // 작업 스레드가 client.run()을 실행한다. 서버는 다음 접속을 받으러 돌아간다.
                    workers.execute(client);
                } catch (RejectedExecutionException e) {
                    client.closeSocket();
                    removeConnection(client);
                }
            }
        } finally {
            // 소켓을 닫으면 readLine()에서 메시지를 기다리던 작업도 끝낼 수 있다.
            connections.forEach(ClientHandler::closeSocket);
            workers.shutdown();
        }
    }

    boolean register(ClientHandler client) {
        // 이름이 비어 있는지 확인하고 등록하는 일을 한 번에 처리한다.
        return users.putIfAbsent(client.nickname(), client) == null;
    }

    void removeConnection(ClientHandler client) {
        connections.remove(client);
        if (client.nickname() != null) {
            // 닉네임과 연결이 둘 다 일치할 때만 접속자 목록에서 지운다.
            users.remove(client.nickname(), client);
        }
    }

    public ClientHandler findUser(String nickname) {
        return users.get(nickname);
    }

    // B가 연결될 때 구현하는 두 메서드다. A는 받은 메시지와 연결 종료를 전달한다.
    public interface ChatCommands {
        void handle(ClientHandler sender, String line);

        void disconnect(ClientHandler sender);
    }
}
