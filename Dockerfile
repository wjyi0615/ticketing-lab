# 먼저 ./gradlew bootJar 로 jar를 만든다.
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY build/libs/ticketing-lab-0.1.0.jar app.jar
CMD ["java", "-jar", "app.jar"]
