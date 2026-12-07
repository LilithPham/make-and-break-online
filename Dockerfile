# ---- stage 1: compile and test with the JDK ----
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY . .
RUN sh build.sh && sh test.sh

# ---- stage 2: run with the small JRE ----
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /src/build/make-n-break.jar /app/make-n-break.jar
ENV PORT=8080 \
    DATA_DIR=/var/data
EXPOSE 8080
CMD ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/make-n-break.jar"]
