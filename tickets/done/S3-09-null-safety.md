# S3-09 · Null safety: `?.`, `?:`, `!!`, nullable primitives

| Field | Value |
|---|---|
| Stage / WP | S3.9 (plan) |
| Depends on | S3-01 |
| Route | scout |
| Spec | docs/spec/04-type-system.md#constraints |

## Goal
Lower nullable types and operators to nil checks with temporaries; nullable primitives become pointers.

## Scope
- in: `T?` class/interface -> `*T`/interface nil; `Int?` -> `*int`, `String?` -> `*string`; `?.` chains, `?:`, `!!` -> `rt.NPE()` panic (`NullPointerException`), `x?.let { }`, `if (x != null)` smart cast (auto-deref), safe-call as statement and value, equality of nullable primitives by value, boxing helper `rt.Ptr(v)`, `T?` in collections (`[]*int`).
- in (moved from S2-02): `x.takeIf { it > 0 }` / `takeUnless` on primitives (`Int?` result) in the `scope_fns` golden; the stdlib functions exist since S2-02, reference-type receivers need the nullable mapping too
- out: `!!` on Go-interop results (S5-05); `let`/`also` inlining itself (S2-02); platform types.
- out: Q7 (how Go results map to nullable) is S5, not here.
- in (moved from S2-04): `mapNotNull { }` and `filterNotNull()` (lambda and list results with `T?`; `Map.get` as `V?` is Q65 and goes here too)
- in (moved from S2-05): the nullable aggregates `firstOrNull`, `lastOrNull`, `find`, `minOrNull`, `maxOrNull`, `minByOrNull`, `maxByOrNull`, `reduceOrNull` (S2-05 has the non-null forms)
- in (moved from S2-07): the nullable String conversions `toIntOrNull`, `toDoubleOrNull` (their `rt/strutil` form returns `*int` / `*float64` once `T?` exists; `toInt` / `toDouble` are S2-07)

## Deliverables
- `tests/golden/nullability.kt` + `.out` + `.go` (new) – chain `a?.b?.c`, elvis with return/throw, `!!` failure (`.panic`), `Int?` arithmetic after smart cast
- `tests/golden/nullability_npe.kt` + `.out` + `.panic` (new)
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/NullSafetyLowering.kt` (new) – safe call/elvis -> temporaries (builds on S1-02 expression lowering)
- `rt/null.go` (new) – `Ptr[T]`, `NPE()`, `Deref`; `rt/null_test.go`
- `docs/dialect.md` – "Nullability"

## Acceptance criteria
- [ ] `a?.b?.c ?: "x"` emits sequential nil checks into `_tN`, receiver evaluated exactly once (side-effect test in `.out`)
- [ ] `val n: Int? = 3; n!! + 1` -> deref, result 4; `val m: Int? = null; m!!` panics `NullPointerException`
- [ ] `n == 3` where `n: Int?` compares value, not address
- [ ] `if (n != null) n + 1` auto-derefs without `*n` visible in Kotlin source
- [ ] `x ?: return` and `x ?: throw` use a branch ending in return/panic
- [ ] `go test ./...` in rt/ passes
- [ ] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Pointer-to-primitive aliasing: `val a: Int? = b` must copy (`rt.Ptr(*b)`), never share the pointer.
- Typed-nil trap: nullable class ref assigned to interface type (`Shape? = circleOrNull`) must emit nil check, else interface != nil.
- Nil deref of a real Go `*T` receiver is converted to NullPointerException by S4-03.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `Int?` / `String?` / `Double?` / `Char?` / `Long?` / an enum `Color?` are pointers to an immutable box (`TypeMapper.boxedElem`); a nullable class or interface is the Go value with `nil`. `rt.Ptr` boxes where a nullable is expected (`IrToGo.exprAs`, vararg elements), the smart cast reads the box (`typeOperator`, elvis branches, comparisons), `==` of a box is `rt.EqVal` / `rt.EqPtr`, `!!` is `rt.Deref` / `rt.NotNil` (panic `NullPointerException`), `throw Throwable("m")` is `panic("m")`, printing and templates of a nullable value use `rt.Str*`. `?.` and `?:` needed no new pass: the existing expression lowering already turns them into temporaries and `if _t == nil` branches once the types map (receiver evaluated once, shown in the golden). Moved-in stdlib: `takeIf` / `takeUnless` (scope_fns golden), `mapNotNull` / `filterNotNull`, `Map.get` (`rt.Lookup`, new `GoIntrinsic.refTarget` for class values, Q65), `firstOrNull` / `lastOrNull` / `find` / `minOrNull` / `maxOrNull` / `minByOrNull` / `maxByOrNull` / `reduceOrNull` (inline Kotlin), `toIntOrNull` / `toDoubleOrNull` (`rt/strutil`). Files: `TypeMapper.kt`, `IrToGo.kt`, `ReturnableBlocks.kt` (a `T?` to `T` cast is no longer stripped), `codegen/Templates.kt`, `codegen/IntrinsicCodegen.kt`, `Builtins.kt`, `rt/null.go`, `rt/strutil/strutil.go`, `stdlib/src/kotlin/...`, goldens `nullability`, `nullability_npe`, `scope_fns`.
- Deviations from ticket/spec (+ ADR link): no `lower/NullSafetyLowering.kt` (the existing expression lowering already handles `?.` / `?:`, the work is in type mapping and `IrToGo`); `val a: Int? = b` shares the box instead of `rt.Ptr(*b)`, boxes are never written (Q98); `rt.NPE()` is called by `Deref` / `NotNil`, not emitted inline. No ADR needed (spec 04 type-mapping flowchart followed). Changed existing goldens: `scope_fns` (takeIf / takeUnless appended, per the ticket), `collections_unsupported` (the `m["a"]` case now works and was removed), `DriverTest` / `CallLoweringTest` (their unsupported examples now work).
- Findings / open questions added to docs/open-questions.md: Q97 (`NullPointerException` and `throw` are panics until S4-01), Q98 (boxes are shared), Q99 (smart cast of a type parameter has no cast node; `filterNotNull` uses `!!`); Q65 resolved for `Map.get`.
- Verification: `./gradlew check :stdlib:checkStdlib` (75/75 golden, JVM unit tests) green; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` green (`rt/null_test.go`, `strutil` tests); `(cd bind && go vet ./... && go test ./...)` green.
