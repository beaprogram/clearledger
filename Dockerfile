FROM node:24.22.1-alpine AS ui
WORKDIR /ui
COPY frontend/package*.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build
FROM maven:3.9.12-eclipse-temurin-25 AS build
WORKDIR /src
COPY backend/pom.xml ./
COPY backend/src ./src
COPY --from=ui /ui/dist/frontend/browser ./src/main/resources/static
RUN mvn -B package -DskipTests
FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /src/target/clearledger-1.0.0.jar app.jar
USER 10001:10001
EXPOSE 8092
ENTRYPOINT ["java","-XX:MaxRAMPercentage=70","-jar","app.jar"]
