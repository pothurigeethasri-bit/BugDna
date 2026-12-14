FROM eclipse-temurin:21-jdk
RUN apt-get update && apt-get install -y gcc python3 && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY . .
RUN javac -d out src/Main.java
CMD ["java", "-cp", "out", "Main"]
