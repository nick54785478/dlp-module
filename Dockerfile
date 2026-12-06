# ==============================================================================
# dlp-module 多階段容器映像建置（Java 21 / Spring Boot 4.1.0）
# 注意：執行階段選用 glibc 基底映像（eclipse-temurin:21-jre），
#       確保 P4-14 ONNX Runtime Java 與 DJL Tokenizers 原生 .so 函式庫正常載入。
# ==============================================================================

# ------------------------------------------------------------------------------
# Stage 1: Maven Build
# ------------------------------------------------------------------------------
FROM eclipse-temurin:21-jdk AS builder
WORKDIR /workspace

COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw dependency:go-offline -B

COPY src/ src/
RUN ./mvnw package -DskipTests -B

# ------------------------------------------------------------------------------
# Stage 2: Runtime (glibc-based JRE 21)
# ------------------------------------------------------------------------------
FROM eclipse-temurin:21-jre
WORKDIR /app

# 安裝 curl 供容器健康檢查使用
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*

# 建立非 root 執行帳號提升容器安全性
RUN groupadd --system dlp && useradd --system --gid dlp --create-home dlp \
    && mkdir -p /app/models/ner \
    && chown -R dlp:dlp /app

COPY --from=builder /workspace/target/dlp-module-*.jar /app/app.jar

USER dlp
EXPOSE 8080

HEALTHCHECK --interval=15s --timeout=5s --start-period=25s --retries=5 \
    CMD curl -fsS http://localhost:8080/actuator/health || exit 1

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
