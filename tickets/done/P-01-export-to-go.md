# P-01 · Export to Go (S6)

| Field | Value |
|---|---|
| Stage / WP | S6 (plan) |
| Depends on | R-01 |
| Route | umbrella (research done 2026-12-03, ADR-0030 proposed: the owner answers "Open decisions (owner)" before P-37 to P-44 start) |
| Spec | docs/adr/0030-export-to-go.md, plan S6.1 to S6.9, docs/open-questions.md (Q55 Q64 Q86 Q174, Q282 to Q294) |

## Goal
Export Kotlin declarations as a stable Go API: public naming, overload names, multi-package export, `MutableList` in signatures, errors, `suspend`, an API check and a distribution that needs no Kotlin toolchain.

## Scope (umbrella)
P-01 stays open until every sub-ticket is done. Research found that most of the surface already works through D22 (a pure-Go consumer module compiled and ran against a generated library); what is missing is the contract: names that cannot change by accident (Q55, Q86), errors as `error` (`@Throws`), a trap-free open-class story (Q174, Q283), `api.txt`, and a distribution layout without `gen/` in the import path. Design and the open owner decisions: ADR-0030.

| Sub-ticket | Title | Depends on | ADR-0030 decisions | Route |
|---|---|---|---|---|
| P-37 | Surface, names, `@GoName`, `tests/interop` harness (S6.1, S6.2, S6.7) | owner decisions | #1 #2 #3 #4 #14 | scout |
| P-38 | Default parameters, `@GoOverloads` (S6.3) | P-37 | #9 | scout |
| P-39 | `@Throws` -> `(T, error)` (S6.4) | P-37 | #5 #6 | scout |
| P-40 | Constructors, properties, interfaces, sealed, collections, nullables (S6.5; Q64) | P-37 | #7 #12 #15 | scout |
| P-41 | Open classes and default-body interfaces across packages, Go subclassing trap (Q174, Q283) | P-37 | #8 | scout |
| P-42 | `suspend` seen from Go, cancellation (S6.6) | P-37, P-39 | #6 | scout |
| P-43 | `gokt api-dump` / `api-check`, `api.txt` (S6.8) | P-37 (P-39 to P-41 for the marks) | #13 | scout |
| P-44 | `gokt export`, `tests/interop/consumer` pure-Go module without JDK (S6.7, S6.9) | P-37, P-43 | #10 #11 #12 | scout |

Order: P-37 first (harness and naming); P-38 to P-41 are independent of each other; P-42 after P-39; P-43 after P-37 (best after P-41); P-44 last.

## Out of the umbrella
Options pattern for defaults (`@GoOptions`), exporting top-level `typealias` (Q287), publishing to a Go proxy / tagging automation (S8-10), the `gokt.yaml` schema (P-03), `Flow` / `Channel` in exported signatures beyond what P-40 and P-42 test.

## Completion
When all sub-tickets are in `tickets/done/`: append the Completion note here, move this file, tick the index row.

## Completion note
- Date: 2026-12-04
- Summary: all eight sub-tickets are done. P-37: surface, names, `@GoName`, multi-package export, the `tests/interop` harness; P-38: default parameters and `@GoOverloads`; P-39: `@Throws` as `(T, error)` wrappers (`rt.Try` / `Must` / `Rethrow`); P-40: constructors, properties, interfaces, sealed, collections, nullables, `MutableList` in signatures; P-41: open classes and default-body interfaces across packages, the nil trap guard; P-42: `suspend` seen from Go, `@Throws suspend` mapping a cancelled `ctx` to `ctx.Err()` (`rt.TryCtx`, `rt.MustCtx`); P-43: `gokt api-dump` / `api-check`, `api.txt`; P-44: `gokt export` and the pure-Go `tests/interop/consumer` without JDK. ADR-0030 decisions followed as recommended.
- Remaining follow-ups: P-81 (`@GoOverloads` on constructors), P-82 (Gradle tasks `goktExport`, `goktApiDump`, `goktApiCheck`; the plugin builds `gokt-api`, Q412). Open Q rows left by the export tickets: Q407 (`@Throws` on generic and `inline` functions), Q410 (`gokt export` and the package of `fun main`), Q411 (`api.txt` v1 gaps: promoted methods, struct tags, constants), Q412, Q414 (`rt` resolution in the exported `go.mod`), Q415 to Q417 (P-42).
- Verification (2026-12-04): `./gradlew build check e2eTest` BUILD SUCCESSFUL with `interopTest` 9 cases passed (`export_*`, `consumer`, `consumer_lib`); rt gofmt / vet / `go test -race` clean.
