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
- [x] no base64 in `launcher/` or `gokt/`; `Resources.kt` gone; `gokt init` output byte-identical; `./gradlew releaseDryRun` green (module zip of `gokt` contains the embedded files)
- [x] `grep -rn 'Q4[0-9][0-9]' launcher/src` lists only won't-fix rows, each with its reason
- [x] `launcherCheck` green (size budget included), `TuiTest`, `JdkDiscoveryTest` and the P-102c tests green; pty check of `gokt tui-demo` and the palette
- [x] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-07
- Summary: `scripts/launcher-gen.go` copies the `gokt init` files as plain files into `launcher/src/main/resources/init/`; `Resources.kt` (943 lines of base64) and `gokt/Resources.go` are gone; `Init.kt` reads them through `@GoEmbed("init") val initFiles: FS`; `scripts/launcher-sync.sh` copies the files the driver put next to the generated Go to `gokt/init/` (so `go install .../gokt@vX` embeds them), writes `launcher/src/main/resources/init/` back and `--check` compares both. Workarounds removed: Q451 (comment), Q456 (every `!!` of a builder chain, plus two now-unneeded `!!`), Q457 (comment), Q467 (`add(index, e)`, `HashSet`, `computed == nullable`), Q468 (`trimEnd(char)`, `split(" ", "\t")`, `HashSet`, `indexOf(x, from)`, `toIntOrNull(16)`, `StringBuilder("[")`, `sortedWith`, `maxOfOrNull`). Kept with a reason: Q461, Q462, Q463, Q466. `tui/README.md` and the guide page `large-go-library-huh` updated (the raw-stub sample re-run on a pty), docs site republished; `docs/release.md` and ADR-0033 mention the resources instead of `Resources.kt`.
- Deviations from ticket/spec (+ ADR link): `scripts/release-dry-run.sh` checked `^require .../rt vX$` on one line, which `gokt/go.mod` has not matched since the Charm requires (a block); the check now accepts both forms. `orderedGroups` and `width` of `tasksText` generate more Go than the hand loops did (`sortedWith` is an insertion sort, `maxOfOrNull` a nullable result); kept, as the point of the ticket is the direct Kotlin.
- Findings / open questions added to docs/open-questions.md: none new.
- Verification: `./gradlew :cli:installDist`, `launcherSync`, `launcherCheck` (size 9.9 MB stripped, init identical), `releaseDryRun` (OK, `gokt init` from the go-installed module), `check` all BUILD SUCCESSFUL; `(cd gokt && gofmt -l . && go vet ./...)` clean; `gokt init` = JVM CLI output (`diff -r` identical, `gradlew` 0755); pty `gokt tui-demo` and the palette in a scaffolded project run.
