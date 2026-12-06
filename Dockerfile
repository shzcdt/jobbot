FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY target/jobbot-*.jar app.jar
ENTRYPOINT ["java", "-jar", "app.jar"]
