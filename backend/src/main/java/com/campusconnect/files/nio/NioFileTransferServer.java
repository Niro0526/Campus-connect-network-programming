package com.campusconnect.files.nio;

import java.io.Closeable;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.channels.ClosedChannelException;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.file.Path;
import java.util.Objects;
import java.util.function.Consumer;

/** Small blocking-channel server for the NIO transfer feature. */
public final class NioFileTransferServer {
    private NioFileTransferServer() { }

    /** Blocks the calling thread and receives transfers until the thread is interrupted. */
    public static void serve(String bindHost, int port, Path destinationDirectory) throws IOException {
        try (ServerSocketChannel listener = ServerSocketChannel.open()) {
            listener.configureBlocking(true);
            listener.bind(new InetSocketAddress(bindHost, port));
            System.out.println("NIO file receiver listening at " + listener.getLocalAddress());
            while (!Thread.currentThread().isInterrupted()) {
                try (SocketChannel client = listener.accept()) {
                    client.configureBlocking(true);
                    TransferMetadata metadata = NioFileTransferReceiver.receive(client, destinationDirectory);
                    System.out.println("Received " + metadata.fileName() + " (" + metadata.fileSize()
                            + " bytes, transfer " + metadata.transferId() + ")");
                } catch (IOException exception) {
                    System.err.println("Transfer rejected: " + exception.getMessage());
                }
            }
        }
    }

    /**
     * Binds a receiver and serves transfers on a background daemon thread.
     * Close the returned handle to stop it; the port is released immediately.
     *
     * @param onReceived called (on the receiver thread) after each file is fully saved
     * @param onRejected called (on the receiver thread) with the reason a transfer was refused
     */
    public static Receiver start(String bindHost, int port, Path destinationDirectory,
                                 Consumer<TransferMetadata> onReceived, Consumer<String> onRejected) throws IOException {
        Objects.requireNonNull(destinationDirectory, "destinationDirectory");
        Objects.requireNonNull(onReceived, "onReceived");
        Objects.requireNonNull(onRejected, "onRejected");
        ServerSocketChannel listener = ServerSocketChannel.open();
        try {
            listener.configureBlocking(true);
            listener.bind(new InetSocketAddress(bindHost, port));
        } catch (IOException | RuntimeException error) {
            listener.close();
            throw error;
        }
        Receiver receiver = new Receiver(listener);
        Thread thread = new Thread(() -> {
            while (listener.isOpen()) {
                try (SocketChannel client = listener.accept()) {
                    client.configureBlocking(true);
                    onReceived.accept(NioFileTransferReceiver.receive(client, destinationDirectory));
                } catch (ClosedChannelException closed) {
                    return;
                } catch (IOException exception) {
                    if (listener.isOpen()) onRejected.accept(exception.getMessage());
                }
            }
        }, "campus-connect-nio-receiver");
        thread.setDaemon(true);
        thread.start();
        return receiver;
    }

    /** Handle to a running receiver started with {@link #start}. */
    public static final class Receiver implements Closeable {
        private final ServerSocketChannel listener;
        private final int port;

        private Receiver(ServerSocketChannel listener) throws IOException {
            this.listener = listener;
            this.port = ((InetSocketAddress) listener.getLocalAddress()).getPort();
        }

        public int getPort() { return port; }

        public boolean isRunning() { return listener.isOpen(); }

        @Override public void close() throws IOException { listener.close(); }
    }
}
