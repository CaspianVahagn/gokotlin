# Upload-only container for scripts/github-release.sh (docs/release.md step 7): gh never gets installed on the host.
# gh is pinned by version and sha256 (from cli/cli's gh_<version>_checksums.txt); the base image is pinned by digest.
# Bump: change GH_VERSION and both GH_SHA256_* from https://github.com/cli/cli/releases/download/v<version>/gh_<version>_checksums.txt
FROM debian:bookworm-slim@sha256:e67eeead736ff7bbe258ef088bff683635c561b1fcfefad0806c1df4ab49ce0e AS fetch
ARG GH_VERSION=2.106.1
ARG GH_SHA256_AMD64=1bbab1a7006c882dcfb729ea48dd592958b0a681b38da26692018f941955266d
ARG GH_SHA256_ARM64=b661012cb007e5bb27ddc95946c1a4280d266f93af0c99cae7623b7480b72024
ARG TARGETARCH
# TARGETARCH is set by BuildKit only; the legacy builder falls back to the base image architecture
RUN apt-get update && apt-get install -y --no-install-recommends ca-certificates curl && rm -rf /var/lib/apt/lists/*
RUN set -eu; \
    TARGETARCH=${TARGETARCH:-$(dpkg --print-architecture)}; \
    case "$TARGETARCH" in amd64) sum=$GH_SHA256_AMD64;; arm64) sum=$GH_SHA256_ARM64;; *) echo "unsupported arch $TARGETARCH" >&2; exit 1;; esac; \
    f=gh_${GH_VERSION}_linux_${TARGETARCH}.tar.gz; \
    curl -fsSL -o "/tmp/$f" "https://github.com/cli/cli/releases/download/v${GH_VERSION}/$f"; \
    echo "$sum  /tmp/$f" | sha256sum -c -; \
    tar -xzf "/tmp/$f" -C /tmp; \
    install -m 0755 "/tmp/gh_${GH_VERSION}_linux_${TARGETARCH}/bin/gh" /usr/local/bin/gh

# the final image: bash, coreutils (sha256sum), CA certificates and gh; no curl, no package manager cache, no root at run time
FROM debian:bookworm-slim@sha256:e67eeead736ff7bbe258ef088bff683635c561b1fcfefad0806c1df4ab49ce0e
RUN apt-get update && apt-get install -y --no-install-recommends ca-certificates && rm -rf /var/lib/apt/lists/* \
    && useradd --create-home --uid 10001 release
COPY --from=fetch /usr/local/bin/gh /usr/local/bin/gh
COPY entrypoint.sh /usr/local/bin/entrypoint.sh
USER release
# gh keeps no state: its config goes to the tmpfs, and update checks and telemetry are off
ENV GH_CONFIG_DIR=/tmp/gh GH_NO_UPDATE_NOTIFIER=1 GH_TELEMETRY=0 GH_PROMPT_DISABLED=1
WORKDIR /work
ENTRYPOINT ["/usr/local/bin/entrypoint.sh"]
