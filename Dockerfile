# Étape 1 : compilation
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q package -DskipTests

# Étape 2 : image d'exécution, sans Maven ni sources
FROM eclipse-temurin:25-jre
WORKDIR /app
RUN useradd --system atlas
USER atlas
COPY --from=build /app/target/atlas-*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
