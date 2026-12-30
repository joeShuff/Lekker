# syntax=docker/dockerfile:1

# 1. Build the React app.
FROM node:22-alpine AS web
WORKDIR /web
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY shared/ /shared/
COPY frontend/ ./
# Which build this is, set by .github/workflows/release.yml.
ARG LEKKER_VERSION=dev
RUN VITE_VERSION=$LEKKER_VERSION npm run build
# Compressed once here, so the server doesn't do it for every visitor.
RUN find dist -type f \( -name '*.js' -o -name '*.css' \) -exec sh -c 'gzip -9 -c "$1" > "$1.gz"' _ {} \;

# 2. Build the Kotlin server with the React app bundled inside it.
FROM eclipse-temurin:21-jdk AS server
WORKDIR /src
COPY backend/gradlew backend/settings.gradle.kts backend/build.gradle.kts ./
COPY backend/gradle ./gradle
RUN ./gradlew --no-daemon dependencies > /dev/null
COPY shared/ /shared/
COPY backend/src ./src
COPY --from=web /web/dist ./src/main/resources/static
RUN ./gradlew --no-daemon buildFatJar -x test

# 3. Run it.
FROM eclipse-temurin:21-jre
# The base image already has an `ubuntu` user on UID 1000; drop it so lekker can have that UID.
RUN userdel --remove ubuntu 2>/dev/null; useradd --system --uid 1000 lekker && mkdir -p /data && chown lekker /data
# Converts HEIC and AVIF photos, which Java can't read.
RUN apt-get update && apt-get install -y --no-install-recommends libheif-examples libheif-plugin-libde265 libheif-plugin-aomdec \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY --from=server /src/build/libs/lekker.jar ./lekker.jar
USER lekker
ARG LEKKER_VERSION=dev
ENV LEKKER_VERSION=$LEKKER_VERSION \
    PORT=8080 \
    LEKKER_DATA_DIR=/data \
    JAVA_OPTS="-XX:MaxRAMPercentage=75"
EXPOSE 8080
VOLUME ["/data"]
HEALTHCHECK --interval=30s --timeout=5s --start-period=30s CMD wget -qO- http://localhost:8080/api/health || exit 1
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/lekker.jar"]
