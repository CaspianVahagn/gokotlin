# P-86 · `install.sh`: one-line installer for the native gokt

| Field | Value |
|---|---|
| Stage / WP | post-POC (release v0.2.0-alpha.4) |
| Depends on | P-51 |
| Route | drone |
| Spec | docs/release.md (Coordinates) |

## Goal
`curl -fsSL https://raw.githubusercontent.com/CaspianVahagn/gokotlin/master/install.sh | sh` installs the `gokt` binary of the newest (or a given) GitHub Release on Linux and macOS.

## Scope
- in: POSIX `sh`, OS/arch detection (linux/darwin, amd64/arm64), newest release incl. pre-releases or `sh -s -- vX.Y.Z` / `GOKT_VERSION`, `SHA256SUMS` check (`sha256sum` or `shasum`), `GOKT_INSTALL_DIR` (default `~/.local/bin`), PATH and Go hints.
- out: Windows (download the `.exe` or `go install`); a package manager formula.

## Acceptance criteria
- [ ] works with dash (Debian/Ubuntu `sh`) and BusyBox (Alpine), piped from curl
- [ ] wrong version: clear error, exit 1; checksum mismatch refuses to install
- [ ] README install section names it

## Completion note
- Date: 2026-12-05
- Summary: `install.sh` at the repository root; README install section and the coordinates table of `docs/release.md` name it.
- Deviations: none.
- Findings: none.
- Verification (against the published v0.2.0-alpha.3): debian:bookworm-slim (dash) newest release found incl. pre-release, installed to `~/.local/bin`; alpine (BusyBox sh) with `0.2.0-alpha.3` and `GOKT_INSTALL_DIR=/opt/g`; piped `| sh -s -- v9.9.9` exits 1 with a clear message. shellcheck not available on the machine.
