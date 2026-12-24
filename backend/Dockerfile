# The Maven version of .mvn/wrapper, which is not used here: Maven Central often refuses its download to GitHub's runners
FROM maven:3.10.3-eclipse-temurin-17-noble AS build
WORKDIR /build

# The dependencies get a layer of their own. A build without sources downloads just what the real build
# needs; dependency:go-offline would add every plugin managed by Spring Boot, over three times as much.
COPY pom.xml ./
RUN mvn -B -ntp -Dmaven.test.skip=true -Dspring-boot.repackage.skip=true package

# CI runs the tests
COPY . .
RUN mvn -B -ntp -Dmaven.test.skip=true package

FROM eclipse-temurin:17.0.21.1_2-jre-noble
RUN useradd --system app
WORKDIR /app
COPY --from=build /build/target/topic-matching-*.jar app.jar
USER app

# The same JVM defaults as in pom.xml: UTC (ADR 0003), UTF-8 and a fixed locale
ENTRYPOINT ["java", "-Duser.timezone=UTC", "-Dfile.encoding=UTF-8", "-Duser.language=zh", "-Duser.country=CN", "-jar", "app.jar"]

HEALTHCHECK --start-period=60s CMD ["curl", "-fsS", "http://localhost:8080/actuator/health"]
