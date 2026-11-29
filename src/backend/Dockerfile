FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
COPY gradle gradle
COPY gradlew settings.gradle build.gradle ./
COPY src src
RUN ./gradlew --no-daemon bootJar

FROM eclipse-temurin:21-jre-noble
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --gid 10001 frame-inventory \
    && useradd --uid 10001 --gid frame-inventory --no-create-home --no-log-init frame-inventory \
    && install -d -m 0750 -o frame-inventory -g frame-inventory /var/tmp/frame-inventory

ENV JAVA_TOOL_OPTIONS="-Xmx384m" \
    IMPORT_TEMP_BASE="/var/tmp/frame-inventory"
WORKDIR /app
COPY --from=build /workspace/build/libs/*.jar app.jar
USER frame-inventory
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
