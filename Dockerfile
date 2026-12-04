# syntax=docker/dockerfile:1
# Immagine dell'applicazione. Per la VM Oracle (ARM):
#   docker buildx build --platform linux/arm64 -t pro-loco-nerito .

# --- 1. Compilazione --------------------------------------------------
FROM maven:3.10.0-eclipse-temurin-27 AS build
WORKDIR /src

# Prima solo il pom: le dipendenze restano in cache finché non cambia
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -q -B dependency:go-offline

COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -q -B -DskipTests package \
 && cp target/pro-loco-nerito-*.jar /app.jar

# Jar estratto a layer: le dipendenze (che cambiano di rado) in un layer separato
WORKDIR /estratto
RUN java -Djarmode=tools -jar /app.jar extract --layers --destination .

# --- 2. Esecuzione ----------------------------------------------------
FROM eclipse-temurin:25-jre
# Collega l'immagine al repository su GHCR; usata anche da proloco-deploy per ripulire
# solo le immagini della Pro Loco sulla VM condivisa
LABEL org.opencontainers.image.source="https://github.com/deflaviis93/pro-loco-nerito" \
      org.opencontainers.image.title="Pro Loco Nerito"
# curl serve solo all'healthcheck
RUN apt-get update \
 && apt-get install -y --no-install-recommends curl \
 && rm -rf /var/lib/apt/lists/* \
 && useradd --system --create-home --uid 10001 proloco
WORKDIR /app

COPY --from=build /estratto/dependencies/ ./
COPY --from=build /estratto/spring-boot-loader/ ./
COPY --from=build /estratto/snapshot-dependencies/ ./
COPY --from=build /estratto/application/ ./

USER proloco
ENV TZ=Europe/Rome \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=3s --start-period=60s --start-interval=3s --retries=3 \
    CMD curl -fs http://localhost:8080/actuator/health || exit 1

ENTRYPOINT ["java", "-jar", "app.jar"]
