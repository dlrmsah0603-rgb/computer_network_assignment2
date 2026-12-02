package D.filetransfer;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.file.Files;
import java.nio.file.Path;

// D: accepts one sender and stores the exact number of bytes in its header.
public final class FileReceiver implements Closeable {
    private final ServerSocket listener;
    private volatile Socket receiving;

    public FileReceiver(int port) throws IOException {
        listener = new ServerSocket(port);
    }

    public int port() {
        return listener.getLocalPort();
    }

    public Path receive(Path directory) throws IOException {
        Files.createDirectories(directory);
        try (Socket socket = listener.accept()) {
            receiving = socket;
            if (listener.isClosed()) {
                throw new SocketException("파일 수신을 취소했습니다.");
            }
            socket.setSoTimeout(30_000);
            try (var input = new DataInputStream(new BufferedInputStream(socket.getInputStream()))) {
                String name = input.readUTF();
                long size = input.readLong();
                if (name.isBlank() || name.equals(".") || name.endsWith(".") || name.endsWith(" ")
                        || name.chars().anyMatch(c -> Character.isISOControl(c) || "\\/:*?\"<>|".indexOf(c) >= 0)
                        || size < 0) {
                    throw new IOException("올바르지 않은 파일 이름 또는 크기입니다.");
                }
                return save(input, directory, name, size);
            }
        } finally {
            receiving = null;
        }
    }

    private static Path save(DataInputStream input, Path directory, String name, long size)
            throws IOException {
        Path destination = directory.resolve(name);
        Path temporary = Files.createTempFile(directory, ".receive-", ".tmp");
        try {
            try (var output = new BufferedOutputStream(Files.newOutputStream(temporary))) {
                byte[] buffer = new byte[8192];
                long remaining = size;
                while (remaining > 0) {
                    int count = input.read(buffer, 0, (int) Math.min(buffer.length, remaining));
                    if (count == -1) {
                        throw new EOFException("연결이 끊김: " + (size - remaining)
                                + " / " + size + " bytes 받음");
                    }
                    output.write(buffer, 0, count);
                    remaining -= count;
                }
            }
            return Files.move(temporary, destination);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    @Override
    public void close() throws IOException {
        try {
            listener.close();
        } finally {
            Socket socket = receiving;
            if (socket != null) {
                socket.close();
            }
        }
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 1) {
            System.out.println("사용법: java D.filetransfer.FileReceiver <포트>");
            return;
        }
        try (FileReceiver receiver = new FileReceiver(Integer.parseInt(args[0]))) {
            System.out.println("대기 중... port " + receiver.port());
            Path file = receiver.receive(Path.of("received"));
            System.out.println("수신 완료: " + file);
        }
    }
}
