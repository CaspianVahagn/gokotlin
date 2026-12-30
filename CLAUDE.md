# gokt

Kotlin dialect compiled to idiomatic Go source; `go build` does the rest. Compiler runs on the JVM at build time only.
Current target: **0.1.0 POC = milestones M0–M3** (pipeline, core language, type system + exceptions, consuming Go libraries). Export to Go (S6), coroutines (S7), full tooling (S8) and hardening (S9) are out of scope.

## Where the truth lives

| What | Where |
|---|---|
| Master plan, dialect rules D1–D22 | `gokotlin-implementation-plan.md` |
| Locked decisions (stack, versions, scope) | `docs/spec/00-decisions.md` |
| Diagram-first spec per area | `docs/spec/01-…07-*.md` |
| Tickets (index + order) | `tickets/README.md`, open in `tickets/tbd/`, finished in `tickets/done/`, parked / not now in `tickets/revisit_refine/` (`[-]`, owner moves them back) |
| Won't-fix decisions (and, from P-269, release notes) | `CHANGELOG.md` |
| Open questions / findings | `docs/open-questions.md` (non-blocking, resolved after POC); closed rows move to `docs/close_questions.md` |
| ADRs | `docs/adr/NNNN-title.md` |
| User-facing dialect reference | `docs/dialect.md` |
| Docs site (GitHub Pages) | sources in `../gokotlinDocs` (Astro + Starlight), built output in `documentation-static/` (tracked), publishing in `docs/github-pages.md` |
| IntelliJ setup (highlighting, run configs, stubs) | `docs/ide.md` |
| Research notes (Kotlin internals, versions) | `docs/research/` |
| Session handoffs (state, open owner decisions, traps) | `docs/handoff/` |

If code and spec disagree, the spec wins unless an ADR says otherwise. Do not silently diverge from plan §2 or `00-decisions.md`: write an ADR and update `docs/dialect.md`.

## Layout

```
compiler/frontend-bridge  ONLY module that may import Kotlin FIR/CLI/pipeline internals
compiler/goast            Go AST + printer + gofmt wrapper (no Kotlin compiler dependency)
compiler/backend          gokotlin IR lowerings (Phases.kt) + IR -> Go AST
compiler/driver           wires bridge + backend, writes .go, runs gofmt / gokt-bind
stdlib/                   gokotlin stdlib in Kotlin (kotlin.* package, stdlib-compilation mode)
rt/                       Go module: runtime support (Throwable, helpers)
bind/                     Go module: gokt-bind (Go package API -> JSON)
cli/                      JVM CLI `gokt-jvm` (build, run, init, debug); `gokotlin.cli.MainKt` is also what the Gradle plugin and the native `gokt` start
launcher/                 gokotlin sources of the native `gokt` launcher (P-51, ADR-0033); gokt/ is its generated Go, committed (`./gradlew launcherSync`, gate `launcherCheck`)
gradle-plugin/            gokotlin Gradle plugin (standalone build, included via pluginManagement; ADR-0026)
scripts/                  release dry run, JitPack pre-warm, GitHub release (docs/release.md)
tests/golden|debug|interop|e2e, tests/runner
documentation-static/     built docs site (generated from ../gokotlinDocs, committed, served via the gh-pages branch); never edit by hand
```

## Toolchain

- Toolchain via **mise** (`mise.toml`: Temurin 25, Gradle 9.5.0 only for wrapper generation). Run JVM commands as `mise exec -- ./gradlew …` or inside an activated mise shell.
- JDK 25, Gradle wrapper, Kotlin **2.5.0** (`kotlin-compiler-embeddable`, pinned in `gradle/libs.versions.toml`; plugin and embedded compiler must match)
- Go 1.26 or newer, tested on 1.26 and 1.27 (`go.work` covers `rt` and `bind`), `gofmt`, Delve 1.27.x for debug tests
- No CI in the POC: the local commands below are the gate

## Commands

```bash
./gradlew build                 # compile + unit tests (JVM side)
./gradlew goldenTest            # all golden + debug cases (S0-06); -Pcase=<name> for one; -PupdateGolden to rewrite .go
./gradlew e2eTest               # tests/e2e apps via gokt build + go test (S5-10)
./gradlew -p gradle-plugin check   # TestKit tests of the Gradle plugin (needs :cli:installDist; not part of `check`)
./gradlew releaseDryRun         # publish to mavenLocal + temp Go proxy + native gokt + scaffold from them (S8-10, P-51)
./gradlew launcherCheck         # gokt/ up to date, launcher tests, launcher = JVM CLI, downloads from a local mirror (part of check)
./gradlew check                 # build + goldenTest
./gradlew :compiler:driver:leakTest   # warm-compiler heap leak check, ~40 s, not part of check (P-249); releaseDryRun runs it
./gradlew :compiler:driver:irDump -Pfiles=path/to/x.kt   # IR dump for debugging (S0-02)
(cd rt && go vet ./... && go test ./...)
(cd bind && go vet ./... && go test ./...)
(cd ../gokotlinDocs && NODE_USE_SYSTEM_CA=1 pnpm run publish)   # rebuild the docs site into documentation-static/
scripts/publish-docs.sh         # push the committed documentation-static/ to gh-pages (outward-facing: only when asked)
```
Commands that do not exist yet are introduced by the ticket named next to them; until then skip them and say so.

## Definition of Done (every ticket)

1. Golden tests added/updated, `./gradlew goldenTest` green.
2. Generated Go: `gofmt -l` prints nothing, `go vet` clean.
3. Readable output: Kotlin local names kept, temporaries `_t<n>`, no dead code from lowerings, no leftover calls to inlined stdlib functions.
4. Every generated statement with a Kotlin origin carries a correct `//line` mapping (from S0-07 on).
5. `docs/dialect.md` updated if user-visible behaviour changed, **and the docs site too**: the matching pages in `../gokotlinDocs/src/content/docs/` (`guide/`, `interop/`, `start/`, `reference/` incl. `reference/agents.mdx`; `decisions/` when an ADR or a dialect rule changes the "why"), new examples verified by running them, then `pnpm run publish` so `documentation-static/` is current. A change with no user-visible effect needs no docs update.
6. Output deterministic (same input → byte-identical files): no iteration over unordered hash maps in emitters.

## Ticket workflow

1. Pick the next ticket from `tickets/README.md` whose dependencies are in `tickets/done/`.
2. Read the ticket in full plus the spec sections it cites. Acceptance criteria are the contract.
3. Implement, then run the verification commands.
4. Append a **Completion note** (date, summary, deviations + ADR links, findings added, verification commands + result) to the ticket, `git mv tickets/tbd/<file> tickets/done/`, tick `[x]` in `tickets/README.md`.
5. Open questions and findings that do not block: add a `Q<n>` row to `docs/open-questions.md` and continue. Only stop and ask when a ticket genuinely cannot proceed.
6. A finding or question closed as won't fix / by design: add it to the Won't fix list in `CHANGELOG.md` (what, date, why, where documented).
7. New work discovered: create a ticket in `tickets/tbd/` from `tickets/TEMPLATE.md` and add it to the index; do not widen the current ticket.

Implementation of ticket chunks can be orchestrated with the `implementation-sentinel` skill (drone/scout routing is hinted in the index).

## Conventions

- Compiler code: Kotlin, packages `gokotlin.<module>`; JUnit 5 for unit tests.
- Reuse Kotlin IR lowerings (`compiler/ir/backend.common`, `ir.inline`, `backend.wasm`) before writing new ones; see `docs/research/2026-12-kotlin-compiler-embedding.md`. `SharedVariablesLowering` is not wanted (Go closures capture by reference).
- Unsupported Kotlin constructs → a `GoktDiagnostic` with `.kt:line:col`, never an exception or silently wrong Go.
- Stdlib: implement in Kotlin with `inline` first; `@GoIntrinsic` only when a direct Go mapping is clearly better.
- Generated files start with `// Code generated by gokotlin. DO NOT EDIT.`
- Go naming per plan §3.2: keyword escaping, exported = capitalised (D22), overload mangling.
- Go code in `rt/` and `bind/`: gofmt, `go vet`, table-driven tests, no third-party deps except `golang.org/x/tools` in `bind/`.
- Kotlin compiler internals change every release: keep usages few, named in ADR-0001, and inside `frontend-bridge` (IR API in `backend` is allowed).
- Scratch files, clones, benchmarks and build copies go in `/mnt/volume1/agent-scratchpad/<ticket-or-task>/`, never in `/var/tmp` or `/tmp`. Delete that folder when the ticket is done, after checking it for unpushed work.
- **Names in text (ADR-0071):** the application is `gokt`. In Markdown files and texts for users, "gokotlin" is only the name of the repository, a module, a package or a path. In the docs site, the READMEs and the user docs every "Kotlin" in prose is "Kotlin®" (not in code, not in "Kotlin Foundation"), without a possessive ("the Kotlin® order", not "Kotlin's order"). gokt is a compiler, not a dialect.
- Do not commit unless asked. Never commit `build/`, `out/` or generated bindings.
