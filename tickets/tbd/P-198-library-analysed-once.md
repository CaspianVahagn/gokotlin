# P-198 · Analyse and generate a gokotlin library once, not in every consumer (ADR-0045 B)

| Field | Value |
|---|---|
| Stage / WP | genki findings 2026-12-10 (second wave), follow-up of P-183 |
| Depends on | P-183 |
| Route | research (needs an ADR and an owner decision), then major |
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
