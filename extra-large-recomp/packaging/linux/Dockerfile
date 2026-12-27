# Build only the toolchain. The user's image is mounted read-only at run time.
FROM debian:bookworm-slim
RUN apt-get update && DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends \
    ca-certificates build-essential cmake ninja-build python3 pkg-config libsdl2-dev libgl-dev \
    && rm -rf /var/lib/apt/lists/*
ENV SDL_AUDIODRIVER=dummy
