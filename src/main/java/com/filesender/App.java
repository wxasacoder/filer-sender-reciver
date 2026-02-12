package com.filesender;

public class App {

    static final int DEFAULT_PORT = 9876;
    static final String MAGIC = "FSND";
    static final int PROTOCOL_VERSION = 1;
    static final int BUFFER_SIZE = 64 * 1024; // 64KB

    public static void main(String[] args) {
        if (args.length == 0) {
            printUsage();
            System.exit(1);
        }

        try {
            switch (args[0]) {
                case "--server" -> runServer(args);
                case "--client" -> runClient(args);
                default -> {
                    System.err.println("未知参数: " + args[0]);
                    printUsage();
                    System.exit(1);
                }
            }
        } catch (Exception e) {
            System.err.println("程序异常: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }

    private static void runServer(String[] args) throws Exception {
        int port = DEFAULT_PORT;
        for (int i = 1; i < args.length; i++) {
            if ("--port".equals(args[i]) && i + 1 < args.length) {
                port = Integer.parseInt(args[++i]);
            }
        }
        new FileServer(port).start();
    }

    private static void runClient(String[] args) throws Exception {
        String filePath = null;
        String peerSpec = null;

        for (int i = 1; i < args.length; i++) {
            switch (args[i]) {
                case "-f" -> {
                    if (i + 1 >= args.length) throw new IllegalArgumentException("-f 参数缺少文件路径");
                    filePath = args[++i];
                }
                case "-p" -> {
                    if (i + 1 >= args.length) throw new IllegalArgumentException("-p 参数缺少目标地址");
                    peerSpec = args[++i];
                }
            }
        }

        if (filePath == null || peerSpec == null) {
            System.err.println("客户端模式需要 -f 和 -p 参数");
            printUsage();
            System.exit(1);
        }

        new FileClient().send(filePath, peerSpec);
    }

    private static void printUsage() {
        System.out.println("""
                ==========================================
                  文件传输工具 v1.0 (BIO + Virtual Thread)
                ==========================================
                
                用法:
                  服务端: java -jar app.jar --server [--port 9876]
                  客户端: java -jar app.jar --client -f <本地文件> -p <主机[:端口]>@<远程路径>
                
                示例:
                  启动服务端(默认端口 9876):
                    java -jar app.jar --server
                
                  启动服务端(指定端口):
                    java -jar app.jar --server --port 8888
                
                  发送文件(默认端口):
                    java -jar app.jar --client -f /wss/sss.jar -p 192.168.5.1@/user/file/sss.jar
                
                  发送文件(指定端口):
                    java -jar app.jar --client -f /wss/sss.jar -p 192.168.5.1:8888@/user/file/sss.jar
                """);
    }

    static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.2f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024 * 1024) return String.format("%.2f MB", bytes / (1024.0 * 1024));
        return String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024));
    }
}
