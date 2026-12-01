package com.campusconnect.files.nio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.ConnectException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NioFileTransferIntegrationTest {
    @Test
    void stoppableReceiverSavesFileAndReportsProgress(@TempDir Path temp) throws Exception {
        Path inbox = temp.resolve("inbox");
        Path source = temp.resolve("notes.bin");
        byte[] content = new byte[40_000];
        for (int i = 0; i < content.length; i++) content[i] = (byte) (i * 31);
        Files.write(source, content);

        CountDownLatch received = new CountDownLatch(1);
        AtomicReference<TransferMetadata> saved = new AtomicReference<>();
        List<Long> progress = new CopyOnWriteArrayList<>();
        try (NioFileTransferServer.Receiver receiver = NioFileTransferServer.start("127.0.0.1", 0, inbox,
                metadata -> { saved.set(metadata); received.countDown(); }, reason -> { })) {
            TransferMetadata sent = NioFileTransferClient.send(source, "127.0.0.1", receiver.getPort(), progress::add);

            assertTrue(received.await(5, TimeUnit.SECONDS), "receiver should report the saved file");
            assertEquals(sent.transferId(), saved.get().transferId());
            assertArrayEquals(content, Files.readAllBytes(inbox.resolve("notes.bin")));
            assertFalse(progress.isEmpty(), "progress should be reported");
            assertEquals(content.length, progress.get(progress.size() - 1));
            for (int i = 1; i < progress.size(); i++) assertTrue(progress.get(i) > progress.get(i - 1));
        }
    }

    @Test
    void closingReceiverReleasesPortAndRejectsNewTransfers(@TempDir Path temp) throws Exception {
        Path source = Files.writeString(temp.resolve("a.txt"), "hello");
        NioFileTransferServer.Receiver receiver = NioFileTransferServer.start("127.0.0.1", 0, temp.resolve("in"),
                metadata -> { }, reason -> { });
        int port = receiver.getPort();
        assertTrue(receiver.isRunning());
        receiver.close();
        assertFalse(receiver.isRunning());

        assertThrows(ConnectException.class, () -> NioFileTransferClient.send(source, "127.0.0.1", port));
        try (ServerSocket rebound = new ServerSocket(port)) {
            assertEquals(port, rebound.getLocalPort(), "port should be free after close");
        }
    }
}
