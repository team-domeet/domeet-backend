# syntax=docker/dockerfile:1

FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon --version
COPY src src
RUN --mount=type=cache,target=/root/.gradle \
    ./gradlew --no-daemon -Dorg.gradle.jvmargs=-Xmx768m bootJar \
    && cp build/libs/*.jar app.jar

FROM eclipse-temurin:21-jre
RUN groupadd --system domeet && useradd --system --gid domeet --home-dir /app domeet \
    && mkdir -p /app /data/photos \
    && chown domeet:domeet /data/photos
WORKDIR /app
COPY --from=build --chown=domeet:domeet /workspace/app.jar app.jar
USER domeet
EXPOSE 8080
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
