# ---------- Etapa 1: compilar con Maven ----------
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q package

# ---------- Etapa 2: imagen liviana solo con el JRE ----------
FROM eclipse-temurin:17-jre
WORKDIR /app
RUN useradd --system --create-home --uid 10001 cinematch \
    && mkdir -p /app/data && chown -R cinematch:cinematch /app
COPY --from=build --chown=cinematch:cinematch /build/target/cinematch.jar /app/cinematch.jar
USER cinematch

ENV PORT=8080 \
    DATA_DIR=/app/data \
    TZ=America/Lima \
    JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+UseSerialGC -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8"

EXPOSE 8080
VOLUME ["/app/data"]
CMD ["sh", "-c", "exec java $JAVA_OPTS -jar /app/cinematch.jar"]
