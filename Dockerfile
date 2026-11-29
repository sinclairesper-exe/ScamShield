# ScamShield remote MCP server (Streamable HTTP).
# Includes Python (scoring) plus JDK 17 and the Android SDK (Gradle unit tests,
# lint, assembleDebug). The official Android emulator is NOT in this image:
# it needs /dev/kvm, which typical PaaS containers do not have. Use the
# GitHub Actions workflow for emulator screenshots.
#
# Build from the repo root:
#   docker build -t scamshield-mcp .
# Run (never bake the token into the image):
#   docker run --rm -e SCAMSHIELD_MCP_TOKEN=... -e SCAMSHIELD_MODE=cloud -p 8000:8000 scamshield-mcp

FROM eclipse-temurin:17-jdk-jammy

ENV DEBIAN_FRONTEND=noninteractive \
    PYTHONUNBUFFERED=1 \
    JAVA_HOME=/opt/java/openjdk \
    ANDROID_HOME=/opt/android-sdk \
    ANDROID_SDK_ROOT=/opt/android-sdk \
    SCAMSHIELD_MODE=cloud \
    SCAMSHIELD_TRANSPORT=http \
    PORT=8000

RUN apt-get update && apt-get install -y --no-install-recommends \
        python3 python3-pip python3-venv ca-certificates git wget unzip \
    && rm -rf /var/lib/apt/lists/* \
    && ln -sf /usr/bin/python3 /usr/bin/python

# Android command-line tools + platform 36 (matches compileSdk / targetSdk).
# This layer is large and needs network during the image build.
ARG ANDROID_CMDTOOLS_VERSION=11076708
RUN mkdir -p ${ANDROID_HOME}/cmdline-tools \
    && wget -q -O /tmp/cmdtools.zip \
        "https://dl.google.com/android/repository/commandlinetools-linux-${ANDROID_CMDTOOLS_VERSION}_latest.zip" \
    && unzip -q /tmp/cmdtools.zip -d ${ANDROID_HOME}/cmdline-tools \
    && mv ${ANDROID_HOME}/cmdline-tools/cmdline-tools ${ANDROID_HOME}/cmdline-tools/latest \
    && rm /tmp/cmdtools.zip \
    && yes | ${ANDROID_HOME}/cmdline-tools/latest/bin/sdkmanager --licenses >/dev/null \
    && ${ANDROID_HOME}/cmdline-tools/latest/bin/sdkmanager \
        "platform-tools" \
        "platforms;android-36" \
        "build-tools;36.0.0"

ENV PATH="${JAVA_HOME}/bin:${ANDROID_HOME}/cmdline-tools/latest/bin:${ANDROID_HOME}/platform-tools:${PATH}"

WORKDIR /app

# Install Python deps first (better Docker layer cache).
COPY mcp/requirements.txt /app/mcp/requirements.txt
RUN pip3 install --no-cache-dir -r /app/mcp/requirements.txt

# The app, ML assets, docs and the MCP server. .git is optional (see .dockerignore).
COPY . /app

# A gitignored local.properties so Gradle can find the SDK inside the container.
RUN printf "sdk.dir=%s\n" "${ANDROID_HOME}" > /app/local.properties \
    && chmod +x /app/mcp/server.py /app/gradlew || true

EXPOSE 8000 7860

# Health check hits the unauthenticated /health path.
HEALTHCHECK --interval=30s --timeout=5s --start-period=20s --retries=3 \
    CMD python3 -c "import os,urllib.request; urllib.request.urlopen('http://127.0.0.1:%s/health' % os.environ.get('PORT','8000'), timeout=3)"

# The server refuses to start in HTTP mode if SCAMSHIELD_MCP_TOKEN is empty.
CMD ["python3", "/app/mcp/server.py", "--http"]
