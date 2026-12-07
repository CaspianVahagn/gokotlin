# P-118 · Launcher follow-up: remove every interop workaround, embed resources, use the fixed compiler

| Field | Value |
|---|---|
| Stage / WP | post-POC (owner 2026-12-07: "when all other tickets are done the cli launcher shall be fixed in a follow-up ticket") |
| Depends on | P-102c, P-117, and every gap ticket of the P-102 exercise: P-103, P-104, P-105, P-106, P-109, P-110, P-111, P-112, P-113, P-114, P-115, P-116, P-119, P-120 |
| Route | scout |
| Spec | ADR-0040 (launcher UI, `// Qnnn` rule), ADR-0041 (embedded resources, P-117) |

## Goal
The launcher (`launcher/`, generated `gokt/`) is the clean showcase ADR-0040 promises: no base64 resource table, no `// Qnnn` workaround whose gap is fixed, readable generated Go.

## Scope
- in:
  - **resources:** `scripts/launcher-gen.go` copies the `gokt init` files (cli templates, Gradle wrapper jar / properties, `gradlew`, `gradlew.bat`) into `launcher/src/main/resources/init/` as plain files (`launcherCheck --check` compares them); `Init.kt` reads them through `@GoEmbed` (P-117); `launcher/src/main/kotlin/Resources.kt` deleted; `gokt/` carries the embedded files so `go install .../gokt@vX` works
  - **workarounds:** every `// Qnnn` in `launcher/src/` (at the time of writing: Q451, Q456, Q457, Q461, Q462, Q463, Q466, Q467) whose ticket is done is rewritten in the direct form and the comment removed; what stays (won't-fix rows such as Q462 / Q463) keeps its comment with the reason
  - the DSL `gokotlin.tui` and its README updated to the clean API (e.g. no `!!` chains after P-111, no `rt.Ptr` builder noise after P-112, `Unit` function types after the Q466 fix, if ticketed)
  - `./gradlew launcherSync`; the generated Go in `gokt/` reviewed for readability (DoD 3)
  - guide page "Using a large Go library: huh" updated to the final code, republished
- out: new launcher features

## Acceptance criteria
- [ ] no base64 in `launcher/` or `gokt/`; `Resources.kt` gone; `gokt init` output byte-identical; `./gradlew releaseDryRun` green (module zip of `gokt` contains the embedded files)
- [ ] `grep -rn 'Q4[0-9][0-9]' launcher/src` lists only won't-fix rows, each with its reason
- [ ] `launcherCheck` green (size budget included), `TuiTest`, `JdkDiscoveryTest` and the P-102c tests green; pty check of `gokt tui-demo` and the palette
- [ ] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
