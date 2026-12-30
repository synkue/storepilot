# syntax=docker/dockerfile:1
# ---------- 构建阶段：Maven 打包（构建上下文必须是仓库根目录，需包含 database/migrations） ----------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY backend/pom.xml backend/pom.xml
COPY database/migrations database/migrations
COPY backend/src backend/src
RUN mvn -B -q -DskipTests -f backend/pom.xml package

# ---------- 运行阶段：仅包含 JRE 与可执行 jar ----------
FROM eclipse-temurin:21-jre
WORKDIR /app
ENV TZ=Asia/Shanghai \
    JDK_JAVA_OPTIONS="-Xms256m -Xmx768m" \
    APP_PORT=3000
RUN useradd --system --create-home --uid 1001 --user-group storepilot \
    && mkdir -p /app/uploads \
    && chown -R storepilot:storepilot /app
COPY --from=build --chown=storepilot:storepilot /build/backend/target/storepilot-api.jar /app/storepilot-api.jar
USER storepilot
EXPOSE 3000
ENTRYPOINT ["java", "-jar", "/app/storepilot-api.jar"]
