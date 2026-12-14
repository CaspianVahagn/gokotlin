# P-310 · Pointer syntax design: fewer and more visible `ptr` calls (owner: later)

| Field | Value |
|---|---|
| Stage / WP | design, deferred by the owner 2026-12-14 ("the design of pointers needs to be done later") |
| Depends on | P-309 |
| Route | research -> major / scout per outcome |
| Spec | docs/dialect.md "Interop intrinsics (S5-05)", ADR-0009 (P-107 `*T` parameters take `&x` of a `var` implicitly) |

## Goal
Decide how a gokotlin program takes Go addresses ergonomically, in the IDE as well, and record it in an ADR.

## Options discussed 2026-12-14 (owner and sentinel)
- `&x` as a unary operator: impossible. `&` is not a Kotlin token; the overloadable unary operators are `+ - ! ++ --`; the parse error comes from the Kotlin lexer of both the embedded compiler and the IntelliJ Kotlin plugin. Candidate for the CHANGELOG won't-fix list.
- `+x` via `unaryPlus`: members of `Int`/`Long`/`Double` win over an extension, so `+id` would stay a number for primitives and be a pointer for `String`: rejected.
- Property delegation `var x by ...`: changes how the variable is stored (a box in Go), not the call site; `scan(x)` still passes `getValue()`: rejected.
- A user-written postfix property `` val <T> T.`$`: Ptr<T> get() = ptr(this) ``: silently wrong (non-inline: pointer to the getter's copy; inline: a copy for list elements and fields), see P-309. Backticks at every use.
- Open candidates:
  1. Implicit `&` for curated Go out-parameters (`Rows.Scan`, `Row.Scan`, `json.Unmarshal` `v`, `fmt.Sscan`, ...): a `var` argument gets `&x` as P-107 does for `*T`; pointers (Go structs, `sql.Scanner` classes, explicit `ptr`) pass as they are; a `val` is a diagnostic. `scan(id, agent, status)`.
  2. A compiler intrinsic postfix form `x.ref` / `x.addr` (plain name, no backticks): `&<receiver lvalue>` with the `ptr` rules.
  3. IntelliJ plugin annotator: highlight `ptr`, `deref`, `set`, `defer`, `go`, `zeroValue` as operations (own Color Scheme entry).
  4. Typed row reads in the SQL DSL: `val (id, agent, status) = scan<Long, Long?, String>()` with the `Triple` folded away.

## Acceptance criteria
- [ ] owner decision on the options, ADR, follow-up tickets; won't-fix rows in CHANGELOG.md for the rejected ones
