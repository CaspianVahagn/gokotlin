# 0022 · v0.2 tooling scope, identifiers and release model

## Status

Accepted

## Date

2026-12-03

## Context

S8-05 opens the v0.2 tooling work. Decision T1 limited 0.1.0 to the POC (M0–M3). The identifiers T8 and T9 were placeholders (`github.com/gokotlin/gokotlin`). T6 said "no CI". S8-06 (Gradle plugin), S8-07 (`gokt init`) and S8-10 (publishing) need these identifiers before they can start. The owner answered on 2026-12-03.

## Decision

| Topic | Decision |
|---|---|
| Scope (amends T1) | v0.2 adds tooling: Gradle plugin (S8-06), `gokt init` (S8-07), `gokt debug` and the IntelliJ plugin (S8-08, S8-09, S8-11; partly done), publishing (S8-10). Still out: S6 export, S7 coroutines, S9 hardening. The post-POC language tickets (P-xx) continue alongside. |
| Hosting | GitHub, https://github.com/CaspianVahagn/gokotlin (account `CaspianVahagn`) |
| Go module path (T8) | `github.com/CaspianVahagn/gokotlin`. The modules are `github.com/CaspianVahagn/gokotlin/rt` and `github.com/CaspianVahagn/gokotlin/bind`. |
| Maven group ID | `io.github.caspianvahagn` (artifacts: `gokotlin-compiler`, `gokotlin-stdlib`, ... as S8-10 defines them) |
| Gradle plugin ID | `io.github.caspianvahagn.gokotlin` |
| IntelliJ plugin ID | `io.github.caspianvahagn.gokotlin` |
| Version model | **Lockstep.** One version for the compiler, stdlib, rt, bind, Gradle plugin and IntelliJ plugin. Each release records its pinned Kotlin version (T2) as metadata, not in the version string. The Go modules are tagged `rt/vX.Y.Z` and `bind/vX.Y.Z` with the same version. |
| CI (amends T6) | **Woodpecker CI on the owner's Raspberry Pis** (self-hosted, linux/arm64). No GitHub Actions. The pipeline runs the local gate (`./gradlew check :cli:test e2eTest` plus the `rt`/`bind` Go checks). From v0.2 on it is the release gate, and the local gate stays the developer gate. |

## Consequences

- Every generated `.go` file imports `github.com/CaspianVahagn/gokotlin/rt`. The placeholder must be replaced everywhere (generated code, goldens, e2e `go.mod`, `bind`, tests, docs) **before the first published tag**. Go module paths are download URLs, so a later rename breaks every user project until it is regenerated. Ticket S8-14 did the rename (first to `caspian`), S8-15 corrects it to `CaspianVahagn`.
- `io.github.caspianvahagn` needs no domain verification on Maven Central (the GitHub account proves ownership).
- Lockstep keeps users on one number. The cost is a release of every artifact even for an rt-only fix.
- Woodpecker on arm64:
  - The CI toolchain must exist for linux/arm64. Temurin 25, Go 1.27 and Delve all ship arm64 builds, and mise resolves them.
  - The pipeline lives in `.woodpecker/*.yaml`.
  - Debug goldens (Delve) on arm64 are a new platform for `//line` stepping. Expect platform differences there and record them as findings.
  - The Go version matrix (P-05) runs in Woodpecker.
- S8-10 (publishing) runs from Woodpecker. Its secrets (Maven Central, Plugin Portal and JetBrains Marketplace tokens) live in Woodpecker secrets, never in the repo.

## Amendment (2026-12-03): the real account is `CaspianVahagn`

The owner first named the account `caspian`, then created the repository at https://github.com/CaspianVahagn/gokotlin. All identifiers above use that account:
- **Go module path: the repository's exact casing, `github.com/CaspianVahagn/gokotlin`.** Users copy the import path from the GitHub URL. A module path that differs only in case fails with "module declares its path as ... but was required as ...". The Go proxy stores mixed case escaped (`!caspian!vahagn`), which works the same way as for `github.com/BurntSushi/toml`.
- **Maven group and plugin IDs: lowercase, `io.github.caspianvahagn`.** Maven Central's `io.github.<account>` namespaces are lowercase and verified through the GitHub account. Gradle and IntelliJ plugin IDs follow the group.

## Amendment (2026-12-03): JVM artifacts on JitPack, not Maven Central

The owner decided that **during the alpha phase** the JVM artifacts (compiler/driver, stdlib, Gradle plugin) are published through **JitPack** (https://jitpack.io), which builds them from the git tag `vX.Y.Z`. Maven Central is not used during alpha. When the owner declares alpha finished, the artifacts move to Maven Central (`io.github.caspianvahagn`) and the plugin to the Gradle Plugin Portal: ticket S8-16. That switch changes the Maven coordinates once for users.
- **Maven coordinates** are JitPack's: `com.github.CaspianVahagn.gokotlin:<module>:vX.Y.Z`. The group `io.github.caspianvahagn` (T22) applies only to the local build (`publishToMavenLocal`). JitPack serves a custom group only for a domain with a DNS TXT record, and `github.io` offers none.
- **Plugin IDs are unchanged** (`io.github.caspianvahagn.gokotlin`, T23). If JitPack does not serve the plugin marker, users resolve the plugin through a `pluginManagement` `resolutionStrategy`, which `gokt init` writes.
- **Go modules are unchanged:** tags `rt/vX.Y.Z` and `bind/vX.Y.Z`, the public Go proxy.
- **Trade-offs:** no account or signing; builds run on JitPack's servers (JDK 25 through `jitpack.yml`); the first request is slow, so a release pre-warms the build (S8-10); availability depends on JitPack.

## Alternatives rejected

- **GitHub Actions:** the owner runs CI on their own hardware (Woodpecker).
- **Maven Central (Sonatype Central Portal):** replaced by JitPack (owner, 2026-12-03); Central needs an account, namespace verification and GPG signing.
- **Separate versions per artifact:** would need a compatibility matrix between the compiler, rt and the plugins. Lockstep is simpler for users.
- **Kotlin version in the version string** (e.g. `0.2.0-2.4.21`): noisy. The pinned Kotlin version is release metadata instead.
- **Keeping `github.com/gokotlin/gokotlin`:** that GitHub org is not the owner's.
- **Lowercase Go module path (`github.com/caspianvahagn/gokotlin`):** it resolves on GitHub, but it differs from the URL users copy, and the mismatch is a hard `go` error.
