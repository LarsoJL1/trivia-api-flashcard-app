FROM eclipse-temurin:17-jdk

WORKDIR /app

COPY Main.java .

RUN javac -encoding UTF-8 Main.java
