FROM eclipse-temurin:21-jdk AS builder

WORKDIR /build

COPY gradlew settings.gradle build.gradle ./
COPY gradle ./gradle
COPY src ./src

RUN chmod +x gradlew
RUN ./gradlew --no-daemon clean shadowJar

FROM eclipse-temurin:21-jre

WORKDIR /app

COPY --from=builder /build/build/libs/musicbot.jar ./musicbot.jar

ENV MUSICBOT_ENV_FILE=/app/.env

ENTRYPOINT ["java", "-jar", "/app/musicbot.jar"]
