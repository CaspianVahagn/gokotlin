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
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
