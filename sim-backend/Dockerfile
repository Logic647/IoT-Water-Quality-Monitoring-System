# 多阶段构建：编译 water-sim-backend（独立轻量发数后台，面向阿里云 2C/1.6GB 机器）
FROM maven:3.9.9-eclipse-temurin-17-alpine AS builder
WORKDIR /build
COPY pom.xml .
COPY src ./src
RUN mvn -q -DskipTests package dependency:copy-dependencies -DoutputDirectory=target/lib

FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
COPY --from=builder /build/target/water-sim-backend-1.0.0-SNAPSHOT.jar /app/app.jar
COPY --from=builder /build/target/lib /app/lib
COPY web /app/web

ENV SIM_BIND_HOST=0.0.0.0 \
    SIM_PORT=8090 \
    SIM_TRANSPORT=MQTT \
    MQTT_BROKER=tcp://127.0.0.1:1883 \
    MQTT_SIM_USER=water-sim \
    SIM_WEB_ROOT=/app/web \
    SIM_AUTO_START=true \
    SIM_INTERVAL_SECONDS=10 \
    JAVA_OPTS="-Xms32m -Xmx96m"

EXPOSE 8090
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -cp /app/app.jar:/app/lib/* com.watermonitor.sim.SimServerApp"]
