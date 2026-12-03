# Runtime image of the SkySens backend. The jar is built outside the image (Gradle needs the whole multi-module
# build, including Fabric Loom for the mod), so build it first:
#   sh ./gradlew :backend:bootJar
#   docker build -t skysens-backend backend/
# See docs/hosting.md.
FROM eclipse-temurin:25-jre

RUN groupadd --system --gid 10001 skysens \
    && useradd --system --uid 10001 --gid skysens --no-create-home --shell /usr/sbin/nologin skysens

WORKDIR /app
COPY build/libs/backend.jar /app/backend.jar

USER 10001:10001
# Everything secret or host-specific comes from SKYSENS_* environment variables (application-prod.yml).
ENV SPRING_PROFILES_ACTIVE=prod
EXPOSE 8080

# The container has a read-only root filesystem in deploy/compose.yaml; the JVM only needs /tmp.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/backend.jar"]
