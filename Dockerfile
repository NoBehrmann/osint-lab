# syntax=docker/dockerfile:1

# Build:  docker build -t osint-lab .
# Slim build without Photo Geolocation (no PyTorch, about 3 GB smaller):
#         docker build --build-arg GEOCLIP=false -t osint-lab .

ARG GEOCLIP=true

# ---- 1. Java: build the jar -------------------------------------------------------------------
FROM maven:3.10.0-eclipse-temurin-27 AS build
# .mvn/maven.config and .mvn/jvm.config point at ../.m2 and ../.tmp next to the project
WORKDIR /src/osint-lab
RUN mkdir -p /src/.tmp
COPY pom.xml .
COPY .mvn .mvn
COPY src src
RUN --mount=type=cache,target=/src/.m2 mvn -B -q -DskipTests package

# ---- 2. Python: the CLI tools in a venv, plus the GeoCLIP model ------------------------------
# Same base as the runtime image, so the venv's python is the one installed there.
FROM eclipse-temurin:21-jre-noble AS python
ARG GEOCLIP
# torch and torchvision versions belong together, update both
ARG TORCH_VERSION=2.14.1
ARG TORCHVISION_VERSION=0.29.1
RUN apt-get update \
    && apt-get install -y --no-install-recommends python3 python3-venv python3-dev build-essential git \
    && rm -rf /var/lib/apt/lists/*
RUN python3 -m venv /opt/venv
COPY python-tools.txt python-tools-git.txt /tmp/
# PyPI's Linux torch wheels include CUDA (several GB); the CPU build is all GeoCLIP needs.
RUN --mount=type=cache,target=/root/.cache/pip \
    /opt/venv/bin/pip install --upgrade pip \
    && if [ "$GEOCLIP" = "true" ]; then \
           /opt/venv/bin/pip install "torch==${TORCH_VERSION}" "torchvision==${TORCHVISION_VERSION}" \
               --index-url https://download.pytorch.org/whl/cpu; \
       else \
           sed -i '/^geoclip/d' /tmp/python-tools.txt; \
       fi \
    && /opt/venv/bin/pip install -r /tmp/python-tools.txt -r /tmp/python-tools-git.txt
# Download the model weights now, so the first Photo Geolocation run doesn't wait for 1.6 GB.
RUN mkdir -p /opt/models \
    && if [ "$GEOCLIP" = "true" ]; then \
           HF_HOME=/opt/models TORCH_HOME=/opt/models \
           /opt/venv/bin/python -c "from geoclip import GeoCLIP; GeoCLIP(); print('GeoCLIP ready')"; \
       fi

# ---- 3. Runtime --------------------------------------------------------------------------------
FROM eclipse-temurin:21-jre-noble
ARG TARGETARCH
ARG PHONEINFOGA_VERSION=2.11.0

RUN apt-get update \
    && apt-get install -y --no-install-recommends python3 libimage-exiftool-perl curl ca-certificates \
    && rm -rf /var/lib/apt/lists/*

# PhoneInfoga: official release binary, checked against the release's checksums.
# The checksums belong to PHONEINFOGA_VERSION; update both together.
RUN case "${TARGETARCH:-amd64}" in \
        amd64) arch=x86_64; sum=6173dfc4ec009a6fe688068bac5a250646f5a8f56409098f5edcc7e404b12a52 ;; \
        arm64) arch=arm64;  sum=bc8ed51e3e20fe4b82999aac16a7925f783562346563ba4b26e33c90434cd58b ;; \
        *) echo "Unsupported architecture: $TARGETARCH" >&2; exit 1 ;; \
    esac \
    && curl -fsSL -o /tmp/phoneinfoga.tar.gz \
        "https://github.com/sundowndev/phoneinfoga/releases/download/v${PHONEINFOGA_VERSION}/phoneinfoga_Linux_${arch}.tar.gz" \
    && echo "${sum}  /tmp/phoneinfoga.tar.gz" | sha256sum -c - \
    && tar -xzf /tmp/phoneinfoga.tar.gz -C /usr/local/bin phoneinfoga \
    && rm /tmp/phoneinfoga.tar.gz

RUN useradd --system --uid 10001 --create-home --home-dir /home/osint osint \
    && mkdir -p /data/tmp \
    && chown -R osint:osint /data

# Tools like Maigret update their site databases and torch writes a compile cache, so the venv
# and the model folder belong to the app user.
COPY --from=python --chown=osint:osint /opt/venv /opt/venv
COPY --from=python --chown=osint:osint /opt/models /opt/models

WORKDIR /app
COPY --from=build /src/osint-lab/target/osint-lab.jar app.jar
COPY scripts scripts

USER osint
ENV SPRING_PROFILES_ACTIVE=docker
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
    CMD curl -fsS http://127.0.0.1:8080/api/health || exit 1
# Java gets at most half the container's memory; the Python tools (PyTorch especially) need the rest.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=50", "-XX:+ExitOnOutOfMemoryError", "-XX:-UsePerfData", \
            "-Djava.io.tmpdir=/data/tmp", "-jar", "/app/app.jar"]
