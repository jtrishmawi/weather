# Image CI « weather-android-ci » — build de l'APK debug
# (consommée par .forgejo/workflows/build-android.yml).
#
# Contient : Node 24 (undici l'exige), JDK 21 (toolchain Java 21 des modules
# de plugins Capacitor 9), pnpm 12, Android SDK 37 (licences pré-acceptées),
# et les caches pnpm/Gradle pré-chauffés pour accélérer les runs CI.
#
# Build depuis la racine du repo :
#   docker build -f ci/android-ci.Dockerfile -t git.keyof.dev/tarek/weather-android-ci .
FROM node:26-bookworm

RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates curl unzip \
    && rm -rf /var/lib/apt/lists/*

# JDK 21 Temurin — les modules de plugins Capacitor 9 déclarent un toolchain Java 21.
RUN curl -fsSL "https://api.adoptium.net/v3/binary/latest/21/ga/linux/x64/jdk/hotspot/normal/eclipse" -o /tmp/jdk21.tar.gz \
    && mkdir -p /opt/java \
    && tar -xzf /tmp/jdk21.tar.gz -C /opt/java --strip-components=1 \
    && rm /tmp/jdk21.tar.gz \
    && /opt/java/bin/java -version

ENV JAVA_HOME=/opt/java
ENV PATH="${JAVA_HOME}/bin:${PATH}"

# Même version que packageManager dans package.json
RUN npm install -g pnpm@12.30.1

# Android SDK : cmdline-tools + platform 37 + build-tools 37/36 (AGP en demande
# les deux) + platform-tools. Licences pré-acceptées via hachages — évite
# `yes | sdkmanager --licenses`, qui se termine en SIGPIPE (141) sous pipefail.
ENV ANDROID_HOME=/opt/android-sdk
RUN mkdir -p "$ANDROID_HOME/cmdline-tools" "$ANDROID_HOME/licenses" \
    && printf '\n24333f8a63b6825ea9c5514f83c2829b004d1fee\nd56f5187479451eabf01fb78af6dfcb131a6481e' > "$ANDROID_HOME/licenses/android-sdk-license" \
    && printf '\n84831b9409646a918e30573bab4c9c91346d8abd' > "$ANDROID_HOME/licenses/android-sdk-preview-license" \
    && curl -fsSL https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip -o /tmp/cmdline.zip \
    && unzip -q /tmp/cmdline.zip -d "$ANDROID_HOME/cmdline-tools" \
    && mv "$ANDROID_HOME/cmdline-tools/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest" \
    && rm /tmp/cmdline.zip \
    && "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --install "platforms;android-37.0" "build-tools;37.0.0" "build-tools;36.0.0" "platform-tools" \
    && rm -rf "$ANDROID_HOME/.temp" "$ANDROID_HOME/.downloadIntermediates"

# Pré-chauffe des caches (persistés dans les couches de l'image) :
# 1. store pnpm + node_modules — les plugins Capacitor sont des modules Gradle
#    référencés depuis node_modules par android/capacitor.settings.gradle ;
# 2. distribution Gradle + dépendances Maven via un assembleDebug complet.
# Les sources android/ sont supprimées à la fin : l'image ne garde que les caches.
WORKDIR /src
COPY package.json pnpm-lock.yaml pnpm-workspace.yaml ./
RUN pnpm install --frozen-lockfile

COPY android ./android
RUN mkdir -p android/app/src/main/assets/public \
    && printf '{"appId":"dev.keyof.weather","webDir":"public"}' > android/app/src/main/assets/capacitor.config.json \
    && chmod +x android/gradlew \
    && cd android \
    && ./gradlew assembleDebug --no-daemon --console=plain \
    && cd / \
    && rm -rf /src/android \
    && rm -rf /root/.gradle/daemon /root/.gradle/notifications