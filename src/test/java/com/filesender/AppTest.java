package com.filesender;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.*;
import java.nio.file.*;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class AppTest {

    @Test
    void testUsagePrintsWithoutError() {
        // 不传参数时应该打印用法并退出，这里捕获 System.exit
        // 注意：直接调用会触发 System.exit，所以测试 formatSize 等工具方法
        assertEquals("100 B", App.formatSize(100));
        assertEquals("1.00 KB", App.formatSize(1024));
        assertEquals("1.50 MB", App.formatSize(1024 * 1024 + 512 * 1024));
        assertEquals("2.00 GB", App.formatSize(2L * 1024 * 1024 * 1024));
    }

    @Test
    void testPeerSpecParsing() {
        // 测试地址解析 - 不带端口
        var peer1 = FileClient.parsePeerSpec("192.168.5.1@/user/file/sss.jar");
        assertEquals("192.168.5.1", peer1.host());
        assertEquals(App.DEFAULT_PORT, peer1.port());
        assertEquals("/user/file/sss.jar", peer1.remotePath());

        // 测试地址解析 - 带端口
        var peer2 = FileClient.parsePeerSpec("192.168.5.1:8888@/user/file/sss.jar");
        assertEquals("192.168.5.1", peer2.host());
        assertEquals(8888, peer2.port());
        assertEquals("/user/file/sss.jar", peer2.remotePath());

        // 测试地址解析 - 域名
        var peer3 = FileClient.parsePeerSpec("myserver.example.com:9999@/tmp/test.txt");
        assertEquals("myserver.example.com", peer3.host());
        assertEquals(9999, peer3.port());
        assertEquals("/tmp/test.txt", peer3.remotePath());
    }

    @Test
    void testPeerSpecParsingInvalid() {
        // 缺少 @
        assertThrows(IllegalArgumentException.class,
                () -> FileClient.parsePeerSpec("192.168.5.1/user/file/sss.jar"));

        // 空主机
        assertThrows(IllegalArgumentException.class,
                () -> FileClient.parsePeerSpec("@/user/file/sss.jar"));

        // 空路径
        assertThrows(IllegalArgumentException.class,
                () -> FileClient.parsePeerSpec("192.168.5.1@"));

        // 无效端口
        assertThrows(IllegalArgumentException.class,
                () -> FileClient.parsePeerSpec("192.168.5.1:abc@/tmp/test.txt"));
    }

    @Test
    void testSmallFileTransfer(@TempDir Path tempDir) throws Exception {
        doFileTransferTest(tempDir, "small.txt", 1024); // 1KB
    }

    @Test
    void testMediumFileTransfer(@TempDir Path tempDir) throws Exception {
        doFileTransferTest(tempDir, "medium.bin", 256 * 1024); // 256KB
    }

    @Test
    void testLargeFileTransfer(@TempDir Path tempDir) throws Exception {
        doFileTransferTest(tempDir, "large.bin", 2 * 1024 * 1024); // 2MB
    }

    @Test
    void testEmptyFileTransfer(@TempDir Path tempDir) throws Exception {
        doFileTransferTest(tempDir, "empty.txt", 0);
    }

    /**
     * 执行文件传输集成测试
     */
    private void doFileTransferTest(Path tempDir, String fileName, int fileSize) throws Exception {
        // 1. 创建测试文件
        Path sourceFile = tempDir.resolve("source_" + fileName);
        byte[] content;
        if (fileSize > 0) {
            content = new byte[fileSize];
            new Random(42).nextBytes(content);
        } else {
            content = new byte[0];
        }
        Files.write(sourceFile, content);

        Path destFile = tempDir.resolve("received/" + fileName);

        // 2. 获取可用端口
        int port = findAvailablePort();

        // 3. 启动服务端
        FileServer server = new FileServer(port);
        CountDownLatch serverStarted = new CountDownLatch(1);

        Thread serverThread = Thread.ofVirtual().name("test-server").start(() -> {
            try {
                serverStarted.countDown();
                server.start();
            } catch (IOException e) {
                // 服务端被 stop() 关闭时会抛异常，这是正常的
            }
        });

        // 等待服务端启动
        assertTrue(serverStarted.await(3, TimeUnit.SECONDS), "服务端启动超时");
        Thread.sleep(200); // 额外等待确保 accept() 已就绪

        try {
            // 4. 客户端发送文件
            FileClient client = new FileClient();
            client.send(
                    sourceFile.toString(),
                    "127.0.0.1:" + port + "@" + destFile
            );

            // 5. 验证文件
            assertTrue(Files.exists(destFile), "目标文件应该存在: " + destFile);
            byte[] receivedContent = Files.readAllBytes(destFile);
            assertEquals(content.length, receivedContent.length, "文件大小不一致");
            assertArrayEquals(content, receivedContent, "文件内容不一致");

            System.out.printf("%n[测试通过] %s (%s) 传输验证成功%n",
                    fileName, App.formatSize(fileSize));

        } finally {
            // 6. 关闭服务端
            server.stop();
        }
    }

    private int findAvailablePort() throws IOException {
        try (var socket = new java.net.ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
