# 云上巡礼 Cloud Run 单容器镜像（精简上传版：构建期拉取 sqlite-jdbc）：
# 阶段一：拉取 sqlite-jdbc 并编译 Java 21 后端
FROM eclipse-temurin:21-jdk AS build
WORKDIR /build
COPY lib/ lib/
COPY src/ src/
RUN bash -c 'set -euo pipefail; if [ ! -f lib/sqlite-jdbc-3.46.1.3.jar ]; then curl -fsSL https://repo1.maven.org/maven2/org/xerial/sqlite-jdbc/3.46.1.3/sqlite-jdbc-3.46.1.3.jar -o lib/sqlite-jdbc-3.46.1.3.jar; fi; mkdir -p out && javac -encoding UTF-8 -cp "lib/*" -d out $(find src/main/java -name "*.java")'

# 阶段二：提取 Node 22 运行时二进制（Debian bookworm glibc 2.36，向后兼容 Ubuntu noble glibc 2.39）
FROM node:22-bookworm-slim AS node-runtime

# 阶段三：合并运行时（Java 21 JRE + Node 22），容器内单端口对外提供前端与 /api 代理
FROM eclipse-temurin:21-jre-noble
WORKDIR /app

COPY --from=node-runtime /usr/local/bin/node /usr/local/bin/node
RUN java -version && node -v

COPY --from=build /build/out/ out/
COPY --from=build /build/lib/ lib/
COPY frontend/ frontend/
COPY docker-entrypoint.sh ./
RUN chmod +x docker-entrypoint.sh

ENV JAVA_TOOL_OPTIONS="-Djava.awt.headless=true" \
    HOST="0.0.0.0" \
    PORT="8080" \
    XUNLI_DATA_DIR="/app/data/web" \
    XUNLI_ZONE="Asia/Shanghai" \
    FRONTEND_ORIGINS="auto" \
    COOKIE_SECURE="true"

EXPOSE 8080
CMD ["./docker-entrypoint.sh"]
