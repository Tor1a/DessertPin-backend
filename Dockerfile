# 로컬에서 ./gradlew bootJar 로 만든 jar를 실행한다.
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY build/libs/backend-0.0.1-SNAPSHOT.jar app.jar
ENV TZ=Asia/Seoul
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
