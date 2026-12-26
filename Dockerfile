# GoldenLink backend: builds from this repository (Render, Koyeb, Railway, Fly.io, or any Docker host).
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /src/backend
COPY backend/pom.xml backend/maven-settings.xml ./
# Maven Central rate-limits shared build hosts (HTTP 429): download through Google's mirror, and retry with backoff.
ENV MVN_SETTINGS="-s /src/backend/maven-settings.xml" MAVEN_OPTS="-Daether.connector.http.retryHandler.count=5 -Daether.connector.http.retryHandler.interval=10000"
RUN n=0; until mvn -q -B $MVN_SETTINGS dependency:go-offline; do n=$((n+1)); [ "$n" -ge 4 ] && exit 1; echo "Maven download failed, retry $n in $((n*30))s"; sleep $((n*30)); done
COPY backend/src ./src
RUN n=0; until mvn -q -B $MVN_SETTINGS package -DskipTests; do n=$((n+1)); [ "$n" -ge 4 ] && exit 1; echo "Maven build failed, retry $n in $((n*30))s"; sleep $((n*30)); done

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /src/backend/target/goldenlink-backend-3.0.0-pune.jar app.jar
COPY data/pune_graph.json data/hospitals.json data/ambulances.json data/hospital_history.csv data/chainage_markers.csv /app/data/
# Tuned for a 512 MB free instance (Render free): measured ~340 MB total with a live pile-up.
ENV PORT=8080 JAVA_MAX_HEAP=300m ROUTE_CACHE_TREES=24 PLANNER_SAMPLES=200
EXPOSE 8080
CMD ["sh", "-c", "exec java -Xmx${JAVA_MAX_HEAP} -Xss512k -XX:+UseSerialGC -XX:MaxMetaspaceSize=128m -XX:TieredStopAtLevel=1 -XX:ReservedCodeCacheSize=48m -jar app.jar --server.port=${PORT} --goldenlink.data-dir=/app/data --goldenlink.routing.cache-trees=${ROUTE_CACHE_TREES} --goldenlink.planner.samples=${PLANNER_SAMPLES}"]
