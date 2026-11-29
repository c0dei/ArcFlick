FROM ubuntu:24.04

ENV DEBIAN_FRONTEND=noninteractive

RUN apt-get update && apt-get install -y --no-install-recommends \
    ca-certificates \
    curl \
    g++ \
    gcc \
    git \
    pkg-config \
    python3 \
    python3-pip \
    unzip \
    zip \
  && rm -rf /var/lib/apt/lists/*

RUN curl -fsSL https://github.com/bazelbuild/bazelisk/releases/download/v1.25.0/bazelisk-linux-amd64 \
    -o /usr/local/bin/bazelisk \
  && chmod +x /usr/local/bin/bazelisk

RUN useradd --create-home --shell /bin/bash mozc_builder
USER mozc_builder
WORKDIR /home/mozc_builder/work

COPY --chown=mozc_builder:mozc_builder build_mozc.sh /home/mozc_builder/work/build_mozc.sh
RUN sed -i 's/\r$//' /home/mozc_builder/work/build_mozc.sh && chmod +x /home/mozc_builder/work/build_mozc.sh

ENTRYPOINT ["/home/mozc_builder/work/build_mozc.sh"]
