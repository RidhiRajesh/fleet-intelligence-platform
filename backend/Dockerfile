
# Stage 1: Build the Spring Boot application
FROM maven:3.9-eclipse-temurin-21 AS builder

WORKDIR /app

# Copy Maven configuration and download dependencies
COPY pom.xml .
RUN mvn dependency:go-offline -B

# Copy application source and build the executable JAR
COPY src ./src
RUN mvn clean package -DskipTests -B

# Stage 2: Run the application
FROM eclipse-temurin:21-jre

LABEL org.opencontainers.image.source="https://github.com/RidhiRajesh/fleet-intelligence-platform"

WORKDIR /app

# Create a non-root user
RUN useradd --system --uid 1001 appuser

# Copy only the executable JAR from the build stage
COPY --from=builder /app/target/fleet-intelligence-backend-0.1.0-SNAPSHOT.jar app.jar

USER appuser

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]
