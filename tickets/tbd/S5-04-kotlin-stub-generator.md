# S5-04 · Kotlin stub generator

| Field | Value |
|---|---|
| Stage / WP | S5.3 (plan) |
| Depends on | S5-02, S3-13, S4-01 |
| Route | scout |
| Spec | docs/spec/06-go-interop.md#stub-mapping, #flow, #constraints |

## Goal
Generate real `.kt` `external` stubs from bind JSON so Kotlin code can call Go packages.

## Scope
- in: write to `build/gokt/bindings/go/**.kt`; Go `net/http` -> `package go.net.http`; funcs lowerCamel, types unchanged
- in: follow plan S5.3 table: `(R, error)` -> `fun f(): R` throws GoError plus `fResult(): Result<R>`; `(A,B)` -> `Tuple2<A,B>`; `(A,B,error)` -> `Tuple2<A,B>` throws; error-only -> Unit throws; `*T` -> `T` (`T?` for results and pointer fields, Q7); struct by value -> class with `copy()`; embedded members promoted; interfaces -> `external interface` with satisfied-interface supertypes from IMPLEMENTS; func types -> function types; `...T` -> vararg; `[]T` -> `List<T>` (params and results; a Go result Kotlin may mutate is boxed to `MutableList<T>` per docs/adr/0004-mutablelist-representation.md §6), `map[K]V` -> `Map`/`MutableMap`; chans -> `Chan/RecvChan/SendChan`; generics without variance; const -> `const val`, var -> top-level property; doc -> KDoc
- in: untranslatable API (unsafe.Pointer, complex constraints) omitted with a `// omitted: <reason>` comment, never a frontend error
- in: opaque stubs for transitive types from non-imported packages
- out: codegen of calls (S5-07); caching (S5-03); `@GoImplements`

## Deliverables
- `driver/.../stubgen/StubGenerator.kt` (new), `TypeMapper.kt`, `NameMapper.kt`
- `tests/stubgen/*.kt.expected` or unit tests asserting generated text
- wiring so the frontend receives stub sources

## Acceptance criteria
- [ ] Stubs generated for fmt, strings, io, context, net/http, encoding/json, github.com/google/uuid (S5-01 set) compile in the frontend with zero errors (test)
- [ ] Output deterministic (generate twice, diff); files are not hand-edited, header says generated
- [ ] Unit tests per row of the mapping table plus omitted-API comment test
- [ ] Go keyword/Kotlin keyword clashes escaped with backticks
- [ ] `./gradlew test goldenTest` pass
- [ ] Definition of Done (CLAUDE.md) satisfied: goldens green, `gofmt -l` empty, `go vet` ok, readable Go, `//line` mappings, `docs/dialect.md` updated if user-visible

## Notes
- Pitfalls: Go multiple results and error position; variadic `...interface{}` -> `vararg Any?`; generic Go funcs; name collisions between lowerCamel funcs and types; method sets by pointer vs value receiver (stub on the class, receiver kind kept as annotation for S5-07); embedded promotion conflicts; doc comment escaping of `*/`.
- Stub members need an annotation carrying the Go name/import path for codegen (S5-07).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
