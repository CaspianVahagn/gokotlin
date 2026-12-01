# S0-00 · Toolchain prerequisites + Gradle wrapper

| Field | Value |
|---|---|
| Stage / WP | S0.1 (plan), part 1 |
| Depends on | — |
| Route | drone |
| Spec | docs/spec/00-decisions.md#decision-table (T2, T4, T5, T7) |

## Goal
`./gradlew build` succeeds on the empty module skeleton with JDK 25 and Kotlin 2.4.21.

## Scope
- in: JDK 25 availability, Gradle wrapper, one trivial class + test per JVM module so the build is non-vacuous, `go vet` of rt/ and bind/
- out: any compiler logic (S0-02+)

## Deliverables
- `gradlew`, `gradlew.bat`, `gradle/wrapper/*` (new): Gradle 9.x within KGP 2.4 range (≤ 9.5.0)
- `compiler/goast/src/main/kotlin/gokotlin/goast/Version.kt` (new) + test: placeholder proving toolchain
- `docs/dev-setup.md` (new): prerequisites table (JDK 25, Go 1.27.x, gofmt, Delve 1.27.x optional), Arch install commands (`pacman -S jdk25-openjdk go delve` or sdkman)

## Acceptance criteria
- [ ] `java -version` reports 25 (if missing, ask the user to install; do not install system packages yourself)
- [ ] `./gradlew build` green; `./gradlew :compiler:frontend-bridge:dependencies` resolves `kotlin-compiler-embeddable:2.4.21`
- [ ] `(cd rt && go vet ./...) && (cd bind && go vet ./... && go build ./...)` green
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- root `build.gradle.kts` uses `subprojects {}`; converting to a `build-logic` convention plugin is fine if cleaner, keep catalog as source of versions
- `:stdlib` is not a JVM module; it is skipped in `subprojects {}` on purpose

<!-- On completion: append below, then `git mv` this file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: Generated the Gradle 9.5.0 wrapper (`gradlew`, `gradlew.bat`, `gradle/wrapper/*`). Added `gradle.properties` (caching, parallel, Kotlin official code style). Added placeholder `GoktVersion` in `compiler/goast` with a JUnit 5 `VersionTest`; removed the two `.gitkeep` files in those dirs. Added `docs/dev-setup.md` with prerequisites, mise setup, and the CLAUDE.md commands. Build files were already correct, so `settings.gradle.kts` and `build.gradle.kts` are unchanged. `./gradlew build` passed without toolchain auto-provisioning, so no `org.gradle.java.installations.*` properties were needed.
- Deviations from ticket/spec (+ ADR link): Replaced the ticket's pacman/sdkman install hint with mise, per the brief. No ADR needed.
- Findings / open questions added to docs/open-questions.md: none. Local Go is 1.27.2, which is already covered by Q9.
- Verification:
  - `mise exec -- java -version` → 25.0.5 (Temurin) pass
  - `mise exec -- ./gradlew build` → BUILD SUCCESSFUL; `compiler/goast/build/test-results/test/TEST-gokotlin.goast.VersionTest.xml` tests=1 failures=0 errors=0 pass
  - `mise exec -- ./gradlew :compiler:frontend-bridge:dependencies --configuration compileClasspath` → `kotlin-compiler-embeddable:2.4.21` pass
  - `(cd rt && go vet ./...)` → pass
  - `(cd bind && go vet ./... && go build ./...)` → pass
