# P-479 · Constant expressions that Go rejects (overflow, narrowing, division by zero, slice bounds, shifts)

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening; owner rule 2026-12-24: fixed before 0.19.0-alpha) |
| Depends on | P-476 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
A constant expression that Kotlin accepts gives Go that compiles, with Kotlin's value or exception.

## Evidence (reproduced with 0.18.0-alpha, "generated Go that does not type-check")
Q1150, Q594:
- `const val MAX = 9223372036854775807L; MAX + 1L`; `const val M = -9223372036854775807L - 1L; -M; M - 1`
- `const val BIG = 200; BIG.toByte()`; `1000.0.toInt().toByte()`; `(127 + 1).toByte()`
- `const val ZERO = 0; 10 / ZERO`, also `%`, also in an enum argument: `ArithmeticException` at run time
- `1L shl 63`, `1L shl -1`, `1 shl 63` (`constant 9223372036854775808 overflows int64`)
- `s.substring(3, 1)` of a string variable, `intArray.copyOfRange(2, 1)`: Kotlin throws at run time

## Scope
- in: the shapes above for every integer type, signed and unsigned, in a function, a property initializer, a default argument, an enum argument, an annotation of a Go tag if it is evaluated; `Int` is 64 bit here (dialect), so the wrap is at 64 bits
- in: a constant that fits stays the readable Go it is today (`MAX + 1` only changes where it overflows)
- out: `Double` rules

## Acceptance criteria
- [x] every case above is a golden (or a row of one) with the output of JVM Kotlin; variants of the same shape probed, new failures fixed here or reported as a finding
- [x] no Go that does not type-check and no silent difference is left for these shapes; what stays unsupported is a diagnostic with a position
- [x] the Q rows are closed, `docs/dialect.md` and `CHANGELOG.md` updated
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

2026-12-24. `GoConstants` (backend) evaluates a constant expression of the IR with Kotlin's rules; where Go would reject the expression or compute another value, the value is written
(`codegen/Operators`, `GoCalls` for Go named number types, `IrToGo.primitive`), and a constant index, slice bound or size that Go refuses is bound to a local (`IntrinsicLowering.rejectedBounds`,
which replaces the two special cases of P-77 and P-231). Also fixed: `const val` shifts with a count of 64 or more (frontend `IntConstEvaluator`), an endless loop `for (i in x..CONST_MAX)`,
duplicate map keys through constant names, `const val` `-0.0` / NaN, a negative array size (`IllegalArgumentException`). A generator of small constant expressions compared with Kotlin/JVM
(about 8000 cases) ended without a difference; the reduced golden is `tests/golden/constant_expressions`.
Deviations: `tests/golden/const_source_form` had `const val GONE = 1 shl 64` as `0`; it is `1` (Q38, Kotlin), so its `.out` changed. A negative array size is `IllegalArgumentException`
(Kotlin: `NegativeArraySizeException`, which does not exist in the dialect). Q594 and Q1150 closed. Findings: Q1210, Q1211.

Verification (2026-12-24, one run for P-479, P-482 and P-483): goldenTest 764 passed, 0 failed; `:compiler:backend:test`, `:compiler:driver:test`, `:cli:test` green; e2e `build_tags`, `library_build_tags`, `external_tests` PASS; `launcherSync` + `launcherCheck` green; `rt` `go vet` / `go test` ok; `gofmt -l` empty; the five demo projects (copies) build with byte-identical Go before and after (so identical temporaries), `go vet` clean, `gokt test` green.

