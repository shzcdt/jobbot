FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S jobbot && adduser -S -G jobbot jobbot
WORKDIR /app
COPY target/jobbot-*.jar app.jar
USER jobbot
ENTRYPOINT ["java", "-jar", "app.jar"]
