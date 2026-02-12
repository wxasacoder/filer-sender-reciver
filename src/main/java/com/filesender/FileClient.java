package com.filesender;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/**
 * 文件发送客户端 - 使用 BIO
 * <p>
 * 用法: --client -f <本地文件路径> -p <主机[:端口]>@<远程保存路径>
 */
public class FileClient {

    /**
     * 发送文件到远程服务端
     *
     * @param localFilePath 本地文件路径
     * @param peerSpec      目标规格，格式: host[:port]@remotePath
     * @throws IOException 传输失败时抛出
     */
    public void send(String localFilePath, String peerSpec) throws IOException {
        // 解析目标地址
        PeerInfo peer = parsePeerSpec(peerSpec);

        // 验证本地文件
        Path localFile = Path.of(localFilePath);
        if (!Files.exists(localFile)) {
            throw new FileNotFoundException("本地文件不存在: " + localFilePath);
        }
        if (!Files.isRegularFile(localFile)) {
            throw new IOException("路径不是一个普通文件: " + localFilePath);
        }

        long fileSize = Files.size(localFile);

        System.out.println("========================================");
        System.out.println("  文件发送客户端");
        System.out.printf("  本地文件: %s%n", localFilePath);
        System.out.printf("  文件大小: %s%n", App.formatSize(fileSize));
        System.out.printf("  目标地址: %s:%d%n", peer.host, peer.port);
        System.out.printf("  远程路径: %s%n", peer.remotePath);
        System.out.println("========================================");

        try (var socket = new Socket()) {
            // 设置连接超时 5 秒
            socket.connect(new InetSocketAddress(peer.host, peer.port), 5000);
            // 设置读超时 30 秒
            socket.setTcpNoDelay(true);
            socket.setSoTimeout(30000);

            var dos = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
            var dis = new DataInputStream(new BufferedInputStream(socket.getInputStream()));

            System.out.println("[连接] 已连接到服务端 " + peer.host + ":" + peer.port);

            // 1. 发送魔数
            dos.write(App.MAGIC.getBytes(StandardCharsets.US_ASCII));

            // 2. 发送协议版本
            dos.writeInt(App.PROTOCOL_VERSION);

            // 3. 发送目标路径
            byte[] pathBytes = peer.remotePath.getBytes(StandardCharsets.UTF_8);
            dos.writeInt(pathBytes.length);
            dos.write(pathBytes);

            // 4. 发送文件大小
            dos.writeLong(fileSize);

            // 5. 发送文件内容
            System.out.println("[发送] 开始传输文件...");
            long startTime = System.currentTimeMillis();

            try (var fis = new BufferedInputStream(Files.newInputStream(localFile))) {
                byte[] buffer = new byte[App.BUFFER_SIZE];
                long sent = 0;
                int read;
                while ((read = fis.read(buffer)) != -1) {
                    dos.write(buffer, 0, read);
                    sent += read;
                    printProgress("发送", sent, fileSize);
                }
                dos.flush();
            }

            long elapsed = System.currentTimeMillis() - startTime;
            double seconds = elapsed / 1000.0;
            double speed = seconds > 0 ? (fileSize / 1024.0 / 1024.0) / seconds : 0;

            // 6. 读取服务端响应
            int status = dis.readByte();
            int msgLen = dis.readInt();
            String message = new String(dis.readNBytes(msgLen), StandardCharsets.UTF_8);

            System.out.println();
            if (status == 0) {
                System.out.printf("[成功] %s%n", message);
                System.out.printf("[统计] 耗时: %dms, 速度: %.2f MB/s%n", elapsed, speed);
            } else {
                throw new IOException("服务端返回错误: " + message);
            }

        } catch (ConnectException e) {
            throw new IOException("无法连接到服务端 " + peer.host + ":" + peer.port + " - " + e.getMessage(), e);
        }
    }

    /**
     * 解析目标规格
     * 格式: host[:port]@remotePath
     */
    static PeerInfo parsePeerSpec(String peerSpec) {
        int atIndex = peerSpec.indexOf('@');
        if (atIndex == -1) {
            throw new IllegalArgumentException(
                    "无效的目标格式: " + peerSpec + "\n正确格式: <主机[:端口]>@<远程路径>");
        }

        String hostPart = peerSpec.substring(0, atIndex);
        String remotePath = peerSpec.substring(atIndex + 1);

        if (hostPart.isEmpty()) {
            throw new IllegalArgumentException("主机地址不能为空");
        }
        if (remotePath.isEmpty()) {
            throw new IllegalArgumentException("远程路径不能为空");
        }

        String host;
        int port = App.DEFAULT_PORT;

        int colonIndex = hostPart.lastIndexOf(':');
        if (colonIndex != -1) {
            host = hostPart.substring(0, colonIndex);
            try {
                port = Integer.parseInt(hostPart.substring(colonIndex + 1));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("无效的端口号: " + hostPart.substring(colonIndex + 1));
            }
        } else {
            host = hostPart;
        }

        return new PeerInfo(host, port, remotePath);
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

    /**
     * 目标地址信息
     */
    record PeerInfo(String host, int port, String remotePath) {}
}
