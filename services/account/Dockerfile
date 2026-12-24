FROM eclipse-temurin:25-jdk AS build
WORKDIR /build
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src src
# Tests need Docker and run in CI, not in the image build.
RUN --mount=type=cache,target=/root/.m2 \
    sh mvnw --batch-mode --no-transfer-progress -DskipTests package \
    && mv target/account-*.jar app.jar

FROM eclipse-temurin:25-jre-alpine
WORKDIR /app
COPY --from=build /build/app.jar app.jar
USER 10001
EXPOSE 8081
HEALTHCHECK --interval=5s --timeout=3s --start-period=60s --retries=6 \
    CMD wget -q -O /dev/null http://127.0.0.1:8081/actuator/health
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=60", "-XX:+ExitOnOutOfMemoryError", "-jar", "app.jar"]
