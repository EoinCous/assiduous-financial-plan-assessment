FROM maven:3.9-eclipse-temurin-21 AS build

WORKDIR /workspace
COPY backend/pom.xml backend/pom.xml
COPY backend/src backend/src
RUN mvn -B -ntp -f backend/pom.xml clean package -Dmaven.test.skip=true \
    && cp backend/target/*.jar /app.jar

FROM eclipse-temurin:21-jre-noble AS runtime

RUN apt-get update \
    && apt-get install -y --no-install-recommends \
        ca-certificates \
        curl \
        ocrmypdf \
        tesseract-ocr \
        tesseract-ocr-eng \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system app \
    && useradd --system --gid app --home-dir /app --create-home app

WORKDIR /app
COPY --from=build --chown=app:app /app.jar /app/app.jar

ENV DOCUMENT_OCR_COMMAND=/usr/bin/ocrmypdf
USER app:app

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
