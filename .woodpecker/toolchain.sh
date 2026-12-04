# P-05 (ADR-0022): the toolchain of every pipeline step. Source it as the first command of a step:  . ./.woodpecker/toolchain.sh
# It installs mise (pinned, once per cache volume) and then the tools of mise.toml (Temurin 25, Gradle 9.5.0), so that `mise exec -- ./gradlew` runs the repository's JDK.
# POSIX sh; the steps run in the golang image, which has Go, gofmt, gcc and git. docs/ci.md explains the cache volumes behind ~/.local/bin and ~/.local/share/mise.
MISE_VERSION=${MISE_VERSION:-v2026.10.21}
# go install puts dlv (the debug goldens) into $(go env GOPATH)/bin; mise and its shims come from ~/.local/bin
PATH="$(go env GOPATH)/bin:$HOME/.local/bin:$PATH"
export PATH
if ! command -v mise >/dev/null 2>&1 || [ "$(mise --version | cut -d' ' -f1)" != "${MISE_VERSION#v}" ]; then
  # the installer of mise (https://mise.run); MISE_VERSION pins the release, MISE_INSTALL_PATH defaults to ~/.local/bin/mise
  curl -fsSL https://mise.run | MISE_VERSION="$MISE_VERSION" sh
fi
mise install
