# Окружение для сборки Playly под Linux. Ubuntu 22.04 (glibc 2.35): собранное здесь запускается
# и на дистрибутивах новее — Ubuntu 24.04, Debian 12, Fedora, openSUSE, Arch.
# Используется скриптом scripts/build-linux.mjs (npm run build:linux).
FROM ubuntu:22.04

ENV DEBIAN_FRONTEND=noninteractive
# linuxdeploy (сборщик AppImage) сам — AppImage, а FUSE в контейнере нет: пусть распаковывается и запускается так
ENV APPIMAGE_EXTRACT_AND_RUN=1

RUN apt-get update && apt-get install -y --no-install-recommends \
      ca-certificates curl wget file git build-essential pkg-config xdg-utils rpm patchelf desktop-file-utils \
      libwebkit2gtk-4.1-dev libayatana-appindicator3-dev librsvg2-dev libssl-dev libxdo-dev \
      # GStreamer: WebKitGTK играет звук через него, AppImage забирает плагины себе (bundleMediaFramework).
      # base — Ogg/Vorbis/Opus, good — MP3/FLAC/WAV/M4A и pulsesink, libav — AAC
      gstreamer1.0-plugins-base gstreamer1.0-plugins-good gstreamer1.0-plugins-bad gstreamer1.0-libav \
    && curl -fsSL https://deb.nodesource.com/setup_22.x | bash - \
    && apt-get install -y --no-install-recommends nodejs \
    && rm -rf /var/lib/apt/lists/*

# Версия Rust закреплена: одна и та же сборка при каждом запуске
ARG RUST_VERSION=1.96.0
RUN curl -fsSL https://sh.rustup.rs | sh -s -- -y --profile minimal --default-toolchain ${RUST_VERSION} --component clippy
ENV PATH=/root/.cargo/bin:$PATH

WORKDIR /build
