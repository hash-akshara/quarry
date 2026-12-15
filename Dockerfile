# syntax=docker/dockerfile:1
# Quarry: one container with the API, the page, the index, the embedding model and the vectors.
#
#   docker build -t quarry .
#   docker run -p 8080:8080 quarry          # then open http://localhost:8080
#
# The build downloads SciFact (BEIR) and all-MiniLM-L6-v2 (Maven Central), builds the
# inverted index and embeds the 5,183 abstracts once (a few minutes on a laptop CPU),
# so the container starts in seconds and never needs the network.

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
RUN apt-get update && apt-get install -y --no-install-recommends unzip && rm -rf /var/lib/apt/lists/*
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B -DskipTests package && cp target/quarry-*.jar /quarry.jar

FROM build AS assets
WORKDIR /app
COPY scripts/fetch_model.sh scripts/fetch_model.sh
RUN scripts/fetch_model.sh
RUN curl -fsSL -o /tmp/scifact.zip https://public.ukp.informatik.tu-darmstadt.de/thakur/BEIR/datasets/scifact.zip \
 && echo "5f7d1de60b170fc8027bb7898e2efca1  /tmp/scifact.zip" | md5sum -c - \
 && mkdir -p data && unzip -q /tmp/scifact.zip -d data && rm /tmp/scifact.zip
RUN java -Dloader.main=com.quarry.cli.BuildIndex -jar /quarry.jar data/scifact index/scifact.idx \
 && java -Dloader.main=com.quarry.cli.EmbedCorpus -jar /quarry.jar data/scifact models/all-minilm-l6-v2 index/scifact.vec 32

FROM eclipse-temurin:21-jre
RUN useradd --system --create-home --uid 10001 quarry
WORKDIR /app
COPY --from=build /quarry.jar /app/quarry.jar
COPY --from=assets --chown=quarry /app/data/scifact/corpus.jsonl /app/data/scifact/corpus.jsonl
COPY --from=assets --chown=quarry /app/models /app/models
COPY --from=assets --chown=quarry /app/index /app/index
USER quarry
ENV PORT=8080 \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=3s --start-period=30s CMD curl -fsS http://localhost:${PORT}/health || exit 1
ENTRYPOINT ["java", "-jar", "/app/quarry.jar"]
