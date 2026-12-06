# DOC-02 · Docs content: getting started, language guide with verified examples, Go interop, agent reference

| Field | Value |
|---|---|
| Stage / WP | DOC (post-POC, documentation) |
| Depends on | DOC-01 |
| Route | scout |
| Spec | docs/dialect.md (all), README.md, docs/ide.md, docs/debugging.md, docs/export.md |

## Goal
Pages that show, feature by feature, what Kotlin works in gokotlin, with a Kotlin example, the Go it compiles to where that helps, and the differences from JVM Kotlin; useful for humans and coding agents.

## Scope
- in: `start/` (install, first project, project layout, gokt commands, IDE, debugging), `guide/` (one page per feature area: basics, control flow, functions and lambdas incl. trailing lambdas, scope functions `let/run/apply/also/with`, builders and lambdas with receiver, classes, data/sealed/enum/value classes, objects, interfaces and inheritance, extensions, null safety, generics, collections and sequences, strings, exceptions, coroutines, testing), `interop/` (calling Go, Go binding stubs, implementing Go interfaces, struct tags, channels, net/http DSL, export to Go), `reference/` (dialect rules D1-D22 table, not supported list, agent quick reference page)
- out: rationale pages (DOC-03)

## Acceptance criteria
- [x] every Kotlin example on the guide pages compiles with the JVM CLI and its stated output is the real output
- [x] each guide page lists "Differs from JVM Kotlin" points taken from `docs/dialect.md`, and links to the matching DOC-03 decision page where one exists
- [x] `reference/agents.md`: dense, link-free-of-fluff summary of the dialect for coding agents (what works, what does not, the idioms to use instead)
- [x] no claims that contradict `docs/dialect.md`; nothing documented that is listed under "Not supported"
- [x] build green; `documentation-static/` is refreshed by the sentinel's single publish after DOC-02 and DOC-03 (not run by this ticket)

## Completion note
- Date: 2026-12-06
- Summary: 33 pages in `gokotlinDocs/src/content/docs/`: `start/` (index, install, first-project, project-layout, commands, ide, debugging), `guide/` (index plus 19 feature pages), `interop/` (index plus 7 pages), `reference/` (index, dialect-rules D1-D22 table linked to guide and decision pages, not-supported, agents). `astro-mermaid` added (`astro.config.mjs`, `package.json`) for the pipeline diagrams. Every Kotlin example with a stated output was compiled and run with the JVM CLI (about 28 programs: 21 guide and interop programs, `gokt test` pass and fail runs, an export library with a Go consumer, the first-project and `main(args)` examples); outputs and Go excerpts are pasted from the runs by a render script, `//line` comments removed from the Go.
- Deviations from ticket/spec (+ ADR link): none. `documentation-static/` is not refreshed here: the sentinel publishes once DOC-02 and DOC-03 are done.
- Findings / open questions added to docs/open-questions.md: none added. Things that did not behave as `docs/dialect.md` suggests: `val ms = mutableListOf(1); ms += 2` fails (`'val' cannot be reassigned`); `(1..5).toList()` and `.map` on a range are unresolved; `xs.withIndex().map { }` is unresolved; `@JvmInline` is an unresolved reference; `isType<Int>("x")` with a String literal operand is rejected at compile time. The dialect.md "Not yet" notes in S1-S3 sections (data classes, objects, sealed, lambdas with receiver, nullable collections) are stale: those features all compile and run.
- Verification: `DOCS_OUT_DIR=./dist-doc02 NODE_USE_SYSTEM_CA=1 pnpm astro build` green (59 pages); no em-dashes in start/guide/interop/reference; all internal `/gokotlin/...` links resolve to content files.
