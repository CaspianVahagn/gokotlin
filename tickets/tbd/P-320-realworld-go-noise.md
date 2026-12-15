# P-320 · Readable Go from gokt-realword: redundant `rt.NonNil`, KDoc blank line, `*&` reads, spread copies; inline `try` bodies (RW-15, RW-13)

| Field | Value |
|---|---|
| Stage / WP | post-POC (gokt-realword findings, from P-313) |
| Depends on | P-315 (non-null list entries) |
| Route | major (codegen) |
| Spec | CLAUDE.md Definition of Done 3, ADR-0048 (non-null list), Q765 |

## Goal
The Go generated for gokt-realword loses the noise a Go reviewer would strike.

## Problem (RW-15, RW-13)
- `rt.NonNil(context.Background(), "context.Background")`, `rt.NonNil(os.Stdout, "os.Stdout")` although both are on the built-in non-null list; `rt.NonNil(r.Context(), "http.Request.Context")` on every request.
- `*&os.Args` for a plain read.
- A KDoc comment becomes `// text` followed by an empty `//` line before the declaration (also gokt-1brc).
- A list spread into a `vararg Any?` is copied twice (`append([]any{}, args...)`, `rt.WidenList[any](append([]int64{}, ids...))`); related Q765.
- A `Time` property of a class is a `*time.Time` (one heap copy per row); Go keeps the struct by value. Investigate; if a value-type rule for Go structs exists or is cheap, apply; otherwise Q-row.
- RW-13: an `inline fun` with `try`/`catch` is copied into every call site (19 handlers × 20-line `recover` + type switch; 2292 vs 1791 lines with a plain `fun`). Docs note in the inline guide / readable-Go section; a compiler hint only if cheap.

## Scope
- in: each bullet fixed, or a Q-row / CHANGELOG won't-fix with the reason.
- out: P-310 pointer syntax.

## Deliverables
- codegen changes with goldens (update affected goldens with `-PupdateGolden`, review every changed `.go`)
- docs site note for RW-13

## Acceptance criteria
- [ ] goldens showing no `rt.NonNil` around non-null-list values, no `*&` read, no blank `//` after KDoc, a single copy (or none) for a spread into `vararg Any?`
- [ ] Definition of Done (CLAUDE.md) satisfied
