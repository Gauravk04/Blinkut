# Builds any service: docker build --build-arg SERVICE=inventory-service .
FROM eclipse-temurin:21-jdk AS build
ARG SERVICE
WORKDIR /src
COPY . .
# The dependency cache is shared by all service builds, so each file is downloaded once.
RUN --mount=type=cache,target=/root/.m2,sharing=locked \
    ./mvnw -q -B -Dmaven.wagon.http.retryHandler.count=3 -pl services/${SERVICE} -am package -DskipTests

FROM eclipse-temurin:21-jre
ARG SERVICE
RUN useradd --system app
COPY --from=build /src/services/${SERVICE}/target/${SERVICE}-*.jar /app.jar
USER app
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app.jar"]
