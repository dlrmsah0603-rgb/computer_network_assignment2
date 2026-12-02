package C.client;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.regex.Pattern;

// Role C: socket lifetime and ordered writes for the Swing client.
final class ChatConnection {
    private static final Pattern NAME_PATTERN = Pattern.compile("[A-Za-z0-9가-힣]+");

    private final Socket socket = new Socket();
    private final ExecutorService writer = Executors.newSingleThreadExecutor(
            task -> daemon(task, "gui-chat-writer"));
    private final Consumer<String> connected;
    private final Consumer<String> received;
    private final Consumer<String> disconnected;
    private BufferedWriter output;

    ChatConnection(Consumer<String> connected, Consumer<String> received,
            Consumer<String> disconnected) {
        this.connected = connected;
        this.received = received;
        this.disconnected = disconnected;
    }

    void start(String host, int port, String nickname) {
        daemon(() -> receive(host, port, nickname), "gui-chat-reader").start();
    }

    private void receive(String host, int port, String nickname) {
        String reason = "서버가 연결을 닫았습니다.";
        try {
            socket.connect(new InetSocketAddress(host, port), 5_000);
            socket.setSoTimeout(10_000);
            BufferedReader input = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            output = new BufferedWriter(
                    new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
            sendLine("LOGIN|" + nickname);
            String assignedName = readLogin(input);
            socket.setSoTimeout(0);
            connected.accept(assignedName);

            String packet;
            while ((packet = input.readLine()) != null) {
                received.accept(packet);
            }
        } catch (SocketTimeoutException e) {
            reason = "서버 접속 또는 로그인 응답 시간이 초과됐습니다.";
        } catch (IOException | IllegalArgumentException e) {
            reason = e.getMessage();
        } finally {
            close();
            disconnected.accept(reason);
        }
    }

    boolean send(String packet) {
        if (writer.isShutdown()) {
            return false;
        }
        try {
            writer.execute(() -> {
                try {
                    sendLine(packet);
                } catch (IOException e) {
                    close();
                }
            });
            return true;
        } catch (java.util.concurrent.RejectedExecutionException e) {
            return false;
        }
    }

    void close() {
        writer.shutdownNow();
        try {
            socket.close();
        } catch (IOException ignored) {
            // Closing is best-effort when the connection has already failed.
        }
    }

    private static String readLogin(BufferedReader input) throws IOException {
        String line = input.readLine();
        if (line == null) {
            throw new IOException("로그인 응답 전에 연결이 종료됐습니다.");
        }

        String[] fields = line.split("\\|", -1);
        if (fields.length == 3 && fields[0].equals("OK") && fields[1].equals("LOGIN")
                && validName(fields[2])) {
            return fields[2];
        }
        if (fields.length == 2 && fields[0].equals("ERR")) {
            throw new IOException(decode(fields[1]));
        }
        throw new IOException("서버의 로그인 응답 형식이 올바르지 않습니다.");
    }

    private void sendLine(String packet) throws IOException {
        output.write(packet);
        output.write('\n');
        output.flush();
    }

    static boolean validName(String name) {
        return NAME_PATTERN.matcher(name).matches();
    }

    static String decode(String encoded) {
        return new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
    }

    private static Thread daemon(Runnable task, String name) {
        Thread thread = new Thread(task, name);
        thread.setDaemon(true);
        return thread;
    }
}

