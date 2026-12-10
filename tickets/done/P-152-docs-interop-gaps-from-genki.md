# P-152 · Docs: `go { }` import, `ptr` out-params, `unmarshal` into `val`, `GoError.message` (GK-010, GK-011, GK-014, GK-015)

| Field | Value |
|---|---|
| Stage / WP | docs, genki findings 2026-12-10 |
| Priority | high (owner 2026-12-10: fix in the current batch) |
| Depends on | — |
| Route | drone |
| Spec | `docs/dialect.md` (interop intrinsics ~line 1335, JSON ~line 1901, concurrency ~line 1369, exceptions/GoError), `../gokotlinDocs/src/content/docs/reference/agents.md` |

## Goal
The agents reference and the guide tell the truth about where `go { }` lives, how Go out-parameters are passed, what `unmarshal` does to `val`s, and how to read a Go error's text.

## Scope
- in:
  - GK-014: `reference/agents.md` line ~169 lists `go { }`, `defer { }`, `Chan<T>(n)`, `select` under `import gokotlin.concurrent.*`. They are in package `kotlin` (no import, `dialect.md` ~1369); only `group`, `withTimeout`, ... come from `gokotlin.concurrent`. Fix the line and any guide page (`guide/concurrency.mdx`) that says otherwise.
  - GK-011: agents reference + `interop/` page: "a Go out-parameter (`*T`, or a `vararg dest: Any?` such as `rows.scan`) takes `ptr(x)` on a `var`: `var id = 0L; rows.scan(ptr(id))` is `rows.Scan(&id)`".
  - GK-010: JSON section (`dialect.md` ~1901, agents reference line ~174, `interop/` JSON page): `unmarshal` writes through Go reflection into every exported field, `val` properties included; declare decode targets with `var` and defaults (as documented) and treat a decoded object as freshly built.
  - GK-015: exceptions page / agents reference: a `GoError`'s `message` is the Go `err.Error()` text, `err` is the Go `error` value (typed `Any`); there is no `error()` method on the Kotlin side.
- out: any API change (a typed `unmarshal<T>()` helper would need a new ticket).

## Acceptance criteria
- [ ] each of the four points is in `reference/agents.md` and in the matching guide/interop page, examples verified by compiling them (`gokt build` on a scratch project or a golden)
- [ ] `docs/dialect.md` matches the docs site
- [ ] `pnpm run publish` done, `documentation-static/` current
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-10
- Summary: GK-014: `reference/agents.md` concurrency bullet now says `go { }`, `defer { }`, `Chan<T>`, `select` need no import, and `gokotlin.concurrent.*` adds `group`, `withTimeout`, the `onDone` / `onAfter` / `onTick` cases; `guide/concurrency.mdx` intro corrected the same way. GK-011: `dialect.md` `ptr` bullet, agents reference, `interop/calling-go.mdx` out-parameter paragraph (`var id = 0L; unmarshal(bytes, ptr(id))` is `json.Unmarshal(bytes, &id)`). GK-010: `dialect.md` JSON paragraph, agents reference JSON bullet, `interop/struct-tags.mdx` (`unmarshal` writes `val`s too; declare decode targets with `var` and defaults; absent fields keep their values). GK-015: `dialect.md` GoError sentence, agents reference bullet, `guide/exceptions.mdx`, `interop/calling-go.mdx` (`message` is `err.Error()`, `err` the Go error typed `Any`, no `error()` method).
- Deviations: the `ptr` example is verified with `encoding/json` `unmarshal(bytes, ptr(id))` (an `any` parameter), not `rows.Scan` (no database binding in the golden set); `fmt.Sscan` / `flag.Int64Var` did not resolve as bindings in the golden runner, so the `vararg dest: Any?` form is documented as the same shape, not run.
- Findings added: none (the bytes / sort / assert findings of P-151 are in Q496 to Q498).
- Verification: golden `docs_interop_examples` (the four points plus `go { }` and `Chan` without import) → PASS; `docs/dialect.md` edited with the same text as the docs site pages; `pnpm run publish` → 64 pages, `documentation-static/` current. Full `goldenTest` and `build`: see the P-151 note (same run).
