# ---------- 构建阶段 ----------
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B package -DskipTests

# ---------- 运行阶段 ----------
FROM eclipse-temurin:17-jre
WORKDIR /app
RUN groupadd -r unigate && useradd -r -g unigate unigate
COPY --from=build /build/target/unigate-gateway-*.jar /app/unigate.jar
RUN chown -R unigate:unigate /app
USER unigate
EXPOSE 8777
ENV SPRING_PROFILES_ACTIVE=prod
ENV SERVER_PORT=8777
HEALTHCHECK --interval=30s --timeout=5s --start-period=40s --retries=3 \
    CMD wget -q -O - http://localhost:8777/health || exit 1
ENTRYPOINT ["java", "-Xmx512m", "-jar", "/app/unigate.jar"]
