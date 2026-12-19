# P-198 · Analyse and generate a gokotlin library once, not in every consumer (ADR-0045 B)

| Field | Value |
|---|---|
| Stage / WP | genki findings 2026-12-10 (second wave), follow-up of P-183 |
| Depends on | P-183 |
| Route | umbrella: split into P-198a..f (owner 2026-12-14) |
| Spec | ADR-0045 #7 ("Header linking later (B)") and its P-183 amendment; ADR-0030 (export-mode names); ADR-0032 option C |

## Goal
The second program that uses an unchanged gokotlin library does not analyse, lower and generate the library's sources again.

## Scope
- in: a decision between ADR-0045 B (the consumer analyses the library's API only and calls the library's own Go module) and a variant that keeps the `gen/` layout (the consumer analyses declarations and `inline` bodies only and copies the library's Go, generated once per import path prefix); the cache key of the library's result (its sources, resources, `gokt.yaml`, the compiler, the bindings it was analysed with); the naming contract between the library's Go and the consumer's calls (overload mangling, `@PublishedApi`, default arguments, class-model helpers, `internal` names).
- out: the shared binding cache (done in P-183); stdlib pre-analysis (ADR-0032 C).

## Acceptance criteria
- [ ] an ADR (or an ADR-0045 amendment) with the chosen mechanism and the measured gain
- [ ] the second consumer's first build skips the frontend and backend work of the unchanged library; a changed library source, resource, `gokt.yaml`, compiler or binding of the library is a miss (tests)
- [ ] a cached and an uncached build give byte-identical `gen/`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
P-183 measured it (completion note there): the library's own code is about 8 s of a cold 21 s build of genki's `app/` (the rest is the JVM, the stdlib and 87 k lines of Go binding stubs, which the program needs as well); the backend part of it (lowerings, IR to Go, gofmt) is about 1 s, so caching the library's generated Go alone would save little while the frontend still has to analyse the library for the program's calls. Under ADR-0045 A the library is one Kotlin module with the program (one FIR session, one IR module: `Phases.run` lowers it as a whole and inlines the library's `inline` bodies into the program), so the analysis cannot be reused without a serialised or header form of the library.

## Spike result (2026-12-11)
Owner decision 2026-12-11: measure a header form before amending ADR-0045. Method, numbers and the B / B' comparison: [docs/research/2026-12-p198-header-spike.md](../../docs/research/2026-12-p198-header-spike.md).
- A header of genki's library written from the library's FIR (9 150 -> 3 948 lines: signatures, `inline` bodies, defaults, inferred types written out) is accepted by the frontend of `app/` without an error.
- Cold (one JVM per build, paired median of 5 rounds on a loaded machine): `FrontendBridge.analyze` 14.6 s -> 13.2 s (-2.5 s, -17 %), -3.4 s (-23 %) when only the Go packages of program and header are bound; with the library's backend share a header build would be about 4 s (3.5 to 4.7 s) faster out of 26.5 s (13 to 17 %). Warm (6 compiles in one JVM): about 1 s of a 5 s compile.
- Recommendation: stay on A now; if done later, B' (gen/ kept, the library generated once per compiler and copied) rather than B. Bigger and cheaper first: the binding step's name resolution, 107 sequential `go` processes, about 7 s of every cold build of `app/`. Open owner decisions are listed in the note. The ticket stays open; no production change.

## Owner decision 2026-12-14: build B' now
ADR-0045 amendment "Amended for P-198 (2026-12-14)": B' (header + library Go generated once, copied into `gen/`). Helpers only a program needs: the program's demand set is part of the cache key. Relocation: import prefix and `//line` paths rewritten on copy (Go AST), program module not in the key. Order: re-measure on master (P-198a), then P-198b..f. This ticket closes when P-198a..f are done and the amendment has the measured gain.

## Completion note
- Date: 2026-12-19
- Summary: closed with P-198a..f, all in `tickets/done/`. B' is built: header `.kt` from FIR (P-198b), library mode with a demand (P-198d), consumer against headers (P-198c), the library cache with relocation (P-198e), parity for `@file:GoBuild`, `@GoEmbed`, `internal` and `module:` libraries (P-198f). No fallback to A; `gokt export` stays on A (Q934, by design).
- Acceptance: ADR-0045 amendments "Amended in P-198e" (mechanism, measured gain: genki `app/` hit 17 % cold / 21 % warm faster than A, miss 3.5..4.2 s slower, Q936) and "Amended in P-198f"; miss per key part and hit tests in `LibraryBuildTest`; byte-identical `gen/` cached vs uncached (`LibraryBuildTest`, genki in P-198f); parity with A in `LibraryParityTest`.
- Deviations: none beyond the sub-tickets' notes. Q932 by design (owner 2026-12-19: a library sees only the libraries it lists, CHANGELOG won't-fix). Follow-up ticket P-397 (hint for an unlisted library).
- Open: Q930, Q933, Q935, Q936, Q937, Q965, Q966.
- Verification: sentinel full gate after P-198f (check, e2eTest, gradle-plugin check, rt / bind, releaseDryRun).
