#!/bin/bash
#
# 构建 Linux 可执行文件 filesender
# 原理: 在 JAR 前面拼接一段 bash stub，生成自执行文件
# ZIP/JAR 格式从文件末尾读取，所以前面拼接的 shell 脚本不影响 JAR 结构
#

set -e

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$SCRIPT_DIR"

echo "======================================"
echo "  构建文件传输工具 - Linux 可执行文件"
echo "======================================"

# 1. Maven 编译打包
echo ""
echo "[1/3] Maven 编译打包..."
mvn clean package -q -DskipTests

JAR_FILE="target/filer-sender-reciver-1.0-SNAPSHOT.jar"
if [ ! -f "$JAR_FILE" ]; then
    echo "错误: JAR 文件不存在: $JAR_FILE"
    exit 1
fi

# 2. 创建 bash stub
echo "[2/3] 生成自执行文件..."

STUB=$(cat <<'STUB_EOF'
#!/bin/bash
# 文件传输工具 - filesender v1.0
# 使用方法:
#   服务端: ./filesender --server [--port 9876]
#   客户端: ./filesender --client -f <文件> -p <主机[:端口]>@<远程路径>

# 检查 Java 版本
if ! command -v java &> /dev/null; then
    echo "错误: 未找到 java，请安装 JDK 21+" >&2
    exit 1
fi

JAVA_VERSION=$(java -version 2>&1 | head -n1 | cut -d'"' -f2 | cut -d'.' -f1)
if [ "$JAVA_VERSION" -lt 21 ] 2>/dev/null; then
    echo "错误: 需要 JDK 21+，当前版本: $JAVA_VERSION" >&2
    exit 1
fi

exec java -jar "$0" "$@"
STUB_EOF
)

OUTPUT="filesender"

# 3. 拼接 stub + JAR 生成可执行文件
echo "$STUB" > "$OUTPUT"
cat "$JAR_FILE" >> "$OUTPUT"
chmod +x "$OUTPUT"

# 输出结果
FILE_SIZE=$(du -h "$OUTPUT" | cut -f1)
echo "[3/3] 构建完成!"
echo ""
echo "======================================"
echo "  输出文件: ./$OUTPUT ($FILE_SIZE)"
echo "======================================"
echo ""
echo "使用方法:"
echo "  启动服务端:  ./$OUTPUT --server"
echo "  发送文件:    ./$OUTPUT --client -f /path/to/file -p 主机@远程路径"
echo ""
echo "示例:"
echo "  终端1 (服务端):  ./$OUTPUT --server --port 9876"
echo "  终端2 (客户端):  ./$OUTPUT --client -f ./test.txt -p 127.0.0.1:9876@/tmp/received.txt"
