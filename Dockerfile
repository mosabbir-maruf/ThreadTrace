FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml .
RUN mvn -B -ntp dependency:go-offline
COPY src src
RUN mvn -B -ntp -DskipTests package

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S threadtrace \
    && adduser -S -D -H -G threadtrace threadtrace \
    && mkdir -p /opt/threadtrace /var/lib/threadtrace/documents \
    && chown -R threadtrace:threadtrace /opt/threadtrace /var/lib/threadtrace
WORKDIR /opt/threadtrace
COPY --from=build --chown=threadtrace:threadtrace /workspace/target/threadtrace-*.jar app.jar
USER threadtrace
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=3s --start-period=30s --retries=5 \
    CMD wget -q -O /dev/null http://127.0.0.1:8080/actuator/health/readiness || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-Djava.security.egd=file:/dev/urandom", "-jar", "app.jar"]
