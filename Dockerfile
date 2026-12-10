# Tachyon im Container: docker build -t tachyon . && docker run -it -p 25565:25565 -v ./data:/data -e EULA=true tachyon
# Der Launcher laedt das zur Minecraft-Version passende Java selbst (nach /data/tachyon-launcher/java).
FROM eclipse-temurin:21-jdk
RUN apt-get update && apt-get install -y --no-install-recommends git curl ca-certificates && rm -rf /var/lib/apt/lists/*
ENV TACHYON_HOSTING=true \
    TACHYON_VERSION=latest \
    TACHYON_SOFTWARE=auto
WORKDIR /data
ADD https://github.com/Balanceakt/tachyon/releases/download/launcher/tachyon.jar /opt/tachyon/tachyon.jar
EXPOSE 25565
STOPSIGNAL SIGTERM
ENTRYPOINT ["java", "-Xmx128m", "-XX:+UseSerialGC", "-jar", "/opt/tachyon/tachyon.jar"]
