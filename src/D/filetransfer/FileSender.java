package D.filetransfer;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;

// D: opens a TCP connection and writes a file header followed by the bytes.
public final class FileSender implements Closeable {
    private final Socket socket = new Socket();

    public long send(String host, int port, Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            throw new IOException("파일이 없습니다: " + file);
        }
        long fileSize = Files.size(file);
        socket.connect(new InetSocketAddress(host, port), 5_000);
        try (var input = new BufferedInputStream(Files.newInputStream(file));
             var output = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()))) {
            output.writeUTF(file.getFileName().toString());
            output.writeLong(fileSize);

            byte[] buffer = new byte[8192];
            long remaining = fileSize;
            while (remaining > 0) {
                int count = input.read(buffer, 0, (int) Math.min(buffer.length, remaining));
                if (count == -1) {
                    throw new EOFException("전송 중 파일 크기가 줄었습니다.");
                }
                output.write(buffer, 0, count);
                remaining -= count;
            }
            output.flush();
        }
        return fileSize;
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 3) {
            System.out.println("사용법: java D.filetransfer.FileSender <호스트> <포트> <보낼파일>");
            return;
        }
        try (FileSender sender = new FileSender()) {
            Path file = Path.of(args[2]);
            long size = sender.send(args[0], Integer.parseInt(args[1]), file);
            System.out.println("송신 완료: " + file.getFileName() + " (" + size + " bytes)");
        }
    }
}
