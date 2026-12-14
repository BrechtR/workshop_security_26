FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN ./mvnw -B -ntp dependency:go-offline -q
COPY src src
RUN ./mvnw -B -ntp package -DskipTests -q

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /src/target/api-gateway-*.jar app.jar
EXPOSE 18081
ENTRYPOINT ["java", "-jar", "app.jar"]
