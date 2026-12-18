FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /code
COPY pom.xml .
COPY src src
COPY web/public/questions.* web/public/
RUN mvn -B package
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /code/target/passup-1.0.jar app.jar
USER 10001
ENTRYPOINT ["java","-jar","app.jar"]
