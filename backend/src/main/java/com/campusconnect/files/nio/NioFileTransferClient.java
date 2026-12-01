package com.campusconnect.files.nio;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.SocketChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;
import java.util.function.LongConsumer;

/** Sends one bounded file over a blocking NIO SocketChannel. */
public final class NioFileTransferClient {
    private NioFileTransferClient() { }

    public static TransferMetadata send(Path source, String host, int port) throws IOException {
        return send(source, host, port, sentBytes -> { });
    }

    /**
     * Sends {@code source} and reports the running total of content bytes written after each buffer.
     * The callback runs on the calling thread.
     */
    public static TransferMetadata send(Path source, String host, int port, LongConsumer progress) throws IOException {
        java.util.Objects.requireNonNull(progress, "progress");
        Path file = source.toAbsolutePath().normalize();
        long size = java.nio.file.Files.size(file);
        if (!java.nio.file.Files.isRegularFile(file)) throw new IOException("Source is not a regular file");
        if (size > NioFileTransferProtocol.MAX_FILE_BYTES) {
            throw new IOException("File exceeds the 25 MiB transfer limit");
        }
        String name = file.getFileName().toString();
        TransferMetadata metadata = new TransferMetadata(UUID.randomUUID(), name, size);

        try (SocketChannel socket = SocketChannel.open()) {
            socket.configureBlocking(true);
            socket.connect(new java.net.InetSocketAddress(host, port));
            NioFileTransferProtocol.writeHeader(socket, metadata);
            try (FileChannel input = FileChannel.open(file, StandardOpenOption.READ)) {
                ByteBuffer buffer = ByteBuffer.allocate(NioFileTransferProtocol.BUFFER_SIZE);
                long sent = 0;
                while (sent < size) {
                    buffer.clear();
                    buffer.limit((int) Math.min(buffer.capacity(), size - sent));
                    int count = input.read(buffer);
                    if (count < 0) throw new IOException("Source file changed during transfer");
                    if (count == 0) continue;
                    buffer.flip();
                    NioFileTransferProtocol.writeFully(socket, buffer);
                    sent += count;
                    progress.accept(sent);
                }
            }
            socket.shutdownOutput();
        }
        return metadata;
    }
}
