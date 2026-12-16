FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY backend/pom.xml ./pom.xml
RUN mvn -q -B dependency:go-offline
COPY backend/src ./src
RUN mvn -q -B -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
COPY seed/all_outfits/items.jsonl /app/seed/all_outfits/items.jsonl
COPY data/all_outfits/items /app/catalog/img/all_outfits/items
ENV CATALOG_SEED_FILE=/app/seed/all_outfits/items.jsonl \
    CATALOG_IMAGE_DIR=/app/catalog/img/all_outfits/items
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
