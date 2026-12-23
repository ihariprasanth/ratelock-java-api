FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /app
COPY src ./src
RUN javac -d out src/ratelock/*.java

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S app && adduser -S app -G app
COPY --from=build /app/out ./out
USER app
EXPOSE 8080
CMD ["java", "-cp", "out", "ratelock.RateLockServer"]
