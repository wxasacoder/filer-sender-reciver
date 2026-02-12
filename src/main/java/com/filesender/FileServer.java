package com.filesender;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.concurrent.Executors;

/**
 * 文件接收服务端 - 使用 BIO + 虚拟线程
 * <p>
 * 协议格式 (客户端 -> 服务端):
 * [4字节: "FSND" 魔数]
 * [4字节: 协议版本]
 * [4字节: 目标路径长度]
 * [N字节: 目标路径 UTF-8]
 * [8字节: 文件大小]
 * [文件内容]
 * <p>
 * 服务端 -> 客户端响应:
 * [1字节: 状态 0=成功 1=失败]
 * [4字节: 消息长度]
 * [N字节: 消息 UTF-8]
 */
public class FileServer {

    private final int port;
    private volatile ServerSocket serverSocket;

    public FileServer(int port) {
        this.port = port;
    }

    /**
     * 启动服务端，阻塞监听。可通过 stop() 关闭。
     */
    public void start() throws IOException {
        var ss = new ServerSocket(port);
        this.serverSocket = ss;
        try (ss; var executor = Executors.newVirtualThreadPerTaskExecutor()) {

            System.out.println("========================================");
            System.out.println("  文件接收服务端已启动");
            System.out.println("  监听端口: " + port);
            System.out.println("  传输方式: BIO + Virtual Thread");
            System.out.println("  等待客户端连接...");
            System.out.println("========================================");

            while (!ss.isClosed()) {
                try {
                    Socket client = ss.accept();
                    executor.submit(() -> handleClient(client));
                } catch (SocketException e) {
                    if (ss.isClosed()) {
                        break; // 正常关闭
                    }
                    throw e;
                }
            }
        }
    }

    /**
     * 停止服务端
     */
    public void stop() throws IOException {
        if (serverSocket != null && !serverSocket.isClosed()) {
            serverSocket.close();
        }
    }

    /**
     * 处理单个客户端连接（包内可见，方便测试）
     */
    void handleClient(Socket client) {
        String clientAddr = client.getRemoteSocketAddress().toString();
        System.out.println("\n[连接] 客户端已连接: " + clientAddr);

        try (client;
             var dis = new DataInputStream(new BufferedInputStream(client.getInputStream()));
             var dos = new DataOutputStream(new BufferedOutputStream(client.getOutputStream()))) {

            // 1. 读取魔数 (4字节)
            byte[] magic = dis.readNBytes(4);
            if (!App.MAGIC.equals(new String(magic, StandardCharsets.US_ASCII))) {
                sendResponse(dos, false, "无效的协议标识");
                System.err.println("[错误] 收到无效的协议标识");
                return;
            }

            // 2. 读取协议版本 (4字节)
            int version = dis.readInt();
            if (version != App.PROTOCOL_VERSION) {
                sendResponse(dos, false, "不支持的协议版本: " + version);
                System.err.println("[错误] 不支持的协议版本: " + version);
                return;
            }

            // 3. 读取目标路径
            int pathLen = dis.readInt();
            String destPath = new String(dis.readNBytes(pathLen), StandardCharsets.UTF_8);

            // 4. 读取文件大小
            long fileSize = dis.readLong();

            System.out.printf("[接收] 文件: %s%n", destPath);
            System.out.printf("[接收] 大小: %s%n", App.formatSize(fileSize));

            // 创建父目录
            Path dest = Path.of(destPath);
            if (dest.getParent() != null) {
                Files.createDirectories(dest.getParent());
            }

            // 5. 接收文件数据
            long startTime = System.currentTimeMillis();
            try (var fos = new BufferedOutputStream(Files.newOutputStream(dest))) {
                byte[] buffer = new byte[App.BUFFER_SIZE];
                long remaining = fileSize;
                long received = 0;

                while (remaining > 0) {
                    int toRead = (int) Math.min(buffer.length, remaining);
                    int read = dis.read(buffer, 0, toRead);
                    if (read == -1) {
                        throw new IOException("连接意外断开，已接收 " + received + "/" + fileSize + " 字节");
                    }
                    fos.write(buffer, 0, read);
                    remaining -= read;
                    received += read;
                    printProgress("接收", received, fileSize);
                }
                fos.flush();
            }

            long elapsed = System.currentTimeMillis() - startTime;
            double seconds = elapsed / 1000.0;
            double speed = seconds > 0 ? (fileSize / 1024.0 / 1024.0) / seconds : 0;

            System.out.printf("%n[完成] 文件已保存至: %s%n", destPath);
            System.out.printf("[统计] 耗时: %dms, 速度: %.2f MB/s%n", elapsed, speed);

            sendResponse(dos, true, "文件接收成功: " + destPath);

        } catch (Exception e) {
            System.err.println("[错误] 处理客户端连接时出错: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private void sendResponse(DataOutputStream dos, boolean success, String message) throws IOException {
        dos.writeByte(success ? 0 : 1);
        byte[] msgBytes = message.getBytes(StandardCharsets.UTF_8);
        dos.writeInt(msgBytes.length);
        dos.write(msgBytes);
        dos.flush();
    }

    private void printProgress(String label, long current, long total) {
        if (total == 0) return;
        int percent = (int) (current * 100 / total);
        int barLen = 40;
        int filled = barLen * percent / 100;
        StringBuilder bar = new StringBuilder("\r[");
        bar.append(label).append("] [");
        for (int i = 0; i < barLen; i++) {
            if (i < filled) bar.append('=');
            else if (i == filled) bar.append('>');
            else bar.append(' ');
        }
        bar.append(String.format("] %3d%% (%s/%s)", percent,
                App.formatSize(current), App.formatSize(total)));
        System.out.print(bar);
    }
}
