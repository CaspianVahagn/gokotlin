# S3-11 · Operator overloading

| Field | Value |
|---|---|
| Stage / WP | S3.11 (plan) |
| Depends on | S3-01 |
| Route | drone |
| Spec | docs/spec/04-type-system.md#constraints |

## Goal
Compile operator conventions (`plus`, `get`/`set`, `invoke`, `compareTo`, `contains`, `iterator`, `unaryMinus`, `rangeTo`, `+=`) to plain method calls.

## Scope
- in: binary/unary/augmented-assignment operators on user classes (`a + b` -> `a.Plus(b)`; `a += b` -> `a = a.Plus(b)` or `PlusAssign`), indexed access `a[i]` / `a[i] = v`, `invoke`, `compareTo` for `<`/`>`, `in` -> `Contains`, `for (x in obj)` via `iterator()/hasNext()/next()`, `componentN`, `operator` extension funcs (S3-10 naming).
- out: delegated properties `getValue/setValue` (S3-16 only handles `lazy`; general delegates not in POC); `==` -> `Equals` (S3-12); built-in primitive/collection operators (S1-01, S2-03).

## Deliverables
- `tests/golden/operators.kt` + `.out` + `.go` (new) – Vec2 plus/minus/times, unary minus, get/set, invoke, compareTo, contains, iterator, `+=` with both plus and plusAssign
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/OperatorLowering.kt` (new) – mostly already calls after fir2ir; handle `a[i] += v` temporaries and `inc/dec`
- `docs/dialect.md` – "Operators"

## Acceptance criteria
- [ ] `operator fun plus(o: V) = V(x+o.x)`; `a + b` emits `a.Plus(b)`
- [ ] `v[i] += 2` evaluates receiver and index exactly once (temporaries in `.go`)
- [ ] `a < b` on Comparable class emits `a.CompareTo(b) < 0`
- [ ] `for (x in range)` over a user iterator compiles to a Go `for it.HasNext()` loop
- [ ] `obj(1)` with `invoke` emits `obj.Invoke(1)`
- [ ] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- `a += b` on `val` list-like with `plusAssign` mutates; on `var` with `plus` reassigns (frontend resolves; check IR).
- Operator methods on value-class types (S3-14) are plain funcs.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: operators of classes of the user's code are method calls after the frontend: `a + b` is `a.Plus(b)`, `-a` is `a.UnaryMinus()`, `a[i]` / `a[i] = v` are `a.Get(i)` / `a.Set(i, v)`, `a(x)` is `a.Invoke(x)`, `x in a` is `a.Contains(x)`, `a++` is `a = a.Inc()`, `a += b` is `a.PlusAssign(b)` or `a = a.Plus(b)`, `component1()` etc. are calls. `a[i] += v` evaluates the receiver and the index once through `_t` temporaries (existing lowering). `a < b` with `compareTo` is `a.CompareTo(b) < 0`: `kotlin.Comparable` is accepted as a supertype and its `compareTo` override is a method (`codegen/StdlibMembers.kt`, `ClassCodegen.supported` / `method`). `for (x in obj)` over a user class with `iterator()`, `hasNext()`, `next()` is `_t1 := obj.Iterator(); for _t1.HasNext() { x := _t1.Next(); ... }` (`IrToGo.userIterator`, the iterator is a `_t` temporary). Golden `operators` (`.kt`, `.out`, `.go`) with plus, minus, times, unary minus, compareTo, get/set, `+=` with plus and plusAssign, `++`, invoke, contains, iterator, componentN, and an extension operator `Int.times(Vec)` (`Int_times`, S3-10 naming).
- Deviations from ticket/spec (+ ADR link):
  - `lower/OperatorLowering.kt` not created: the operators already are calls after fir2ir, and `a[i] += v` already had its temporaries. The one change in the emitter is the user iterator (`IrToGo.userIterator`); `ForLoopsLowering` is unchanged, the `FOR_LOOP` iterator of a user class arrives as statements.
  - `kotlin.collections.Iterator` and `Iterable` as supertypes are unsupported (Q106, ticket S3-19); the golden uses a `Countdown` with `iterator()` and an iterator class without the supertype, which Kotlin accepts.
  - `Comparable` is the only library supertype with a Go method (`CompareTo`).
  - The `!a` operator (`not`) is not in the golden (it is a call of `Not()`, not verified).
- Changed existing goldens: none for this ticket.
- Findings / open questions added to docs/open-questions.md: Q106
- Verification:
  - `mise exec -- ./gradlew goldenTest -Pcase=operators` -> pass (stdout, gofmt, vet)
  - `mise exec -- ./gradlew check :stdlib:checkStdlib` -> BUILD SUCCESSFUL (goldenTest 85 passed, 0 failed; LineCoverageTest passes with `operators` added)
  - `:compiler:driver:irDump -Pfiles=...` used to read the IR of `for`, `==`, and `when` shapes (no change to the repository)
