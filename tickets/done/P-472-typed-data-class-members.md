# P-472 · Data classes: typed and shorter `equals` / `hashCode`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | P-444 |
| Route | major |
| Spec | docs/dialect.md (data classes) |

## Goal
The generated members of a data class compare and hash each property by its static type, in less code.

## Evidence (0.18.0-alpha)
`rt.Equals(a.List, b.List)` of two `List<String>`: 515 ns and 6 allocations, `slices.Equal` 5 ns and 0. `rt.HashCode(any)` of a `time.Duration` uses reflection. In nats-gokt 490 of 1236 config lines are data class members. 60 `Equals` and 62 `HashCode` in the five projects. [smell analysis](../../docs/research/2026-12-generated-go-smells/README.md) A3, B1, details in `nats.md`, `mqtt.md` (10) and `eva.md` (10).

## Scope
- in: `equals` of lists, maps, class and defined scalar properties without `any` where the static type allows it
- in: `hashCode` of defined Go scalars by the helper of their underlying type, nullable properties without the extra temporary
- in: `o, ok := other.(*X)` in place of `rt.Is` and a second assertion where both mean the same
- out: leaving out members nobody calls (Q779)

## Acceptance criteria
- [x] golden: properties of `List<String>`, `List<Double>` with NaN, `List<DataClass>`, `List<Int?>`, a map, a nullable list, a `Duration`, a nested data class, a subclass passed as `other`
- [x] equal and hash results are the same as before for every case
- [x] lines of nats-gokt `ServerOptions.go` before and after
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
`slices.Equal` is right only where Go's `==` is Kotlin's `equals` of the element: not for Float / Double, data classes and nullable elements.

## Completion note

2026-12-24.

- **`equals`** is two statements: `o, ok := other.(*X)` and `return ok && (x == o || x.A == o.A && ...)` (a value class without the identity test). It is built from the IR shape that fir2ir writes (`GeneratedEquals`); any other shape keeps the old path. Every line of the member maps to the line of the class, so the one `return` loses no position.
- **One rule for `==` of lists, sets and maps** (`ElementEquality` in `codegen/TypedMembers.kt`), used by the members and by `xs == ys` in user code: `slices.Equal` / `maps.Equal`, `slices.EqualFunc` / `maps.EqualFunc` with `rt.EqDouble`, `rt.EqFloat`, `rt.EqPtr`, `rt.EqualsRef`, `slices.Equal`. `Any`, interfaces, open classes, type parameters, arrays, `MutableList`, `List<Double?>`, nullable value classes and nested nullable collections keep `rt.Equals*`.
- **`hashCode`**: `rt.HashLong(int64(d))` for a defined Go scalar or an enum, `rt.HashPtr(p.Age, rt.HashInt)` / `rt.HashRef(p.Next)` for a nullable property (new in rt). The underlying type is a new argument `underlying` of `@GoName`, written by the stub generator. `Short?`, `Byte?`, `UByte?`, `UShort?` and a nullable value class of several fields keep the `if`. A list or map is still hashed by `rt.HashCode`.
- **Lines** (without `//line` in brackets): nats-gokt `ServerOptions.go` 1103 -> 713 (720 -> 487), the project 17632 -> 17054, gokt-mqqt 25005 -> 24764, goktmark 30918 -> 30650, eva 28618 -> 27814, gokt-realword 9791 -> 9796 (no data classes, five imports). All generated `equals` / `hashCode` outside tests: 1654 -> 612 lines without `//line`.
- **Benchmark** (generated nats-gokt classes, 3 runs, load 2.5 to 4.4): `SubjectRules.Equals` 0.9-1.3 us, 12 allocations -> 11 ns, 0; `AuthOptions.Equals` 4.8-6.3 us, 52 -> 90 ns, 0; `Limits.HashCode` 150-183 ns, 3 -> 6 ns, 0. The hash of classes with lists is unchanged.
- **Deviation: one result changes.** A NaN computed at run time (`0.0 / 0.0`) has other bits than `Double.NaN`; inside a list, a map or an `Any` the two were unequal and are equal now, as in Kotlin and as a plain `Double` property already was. All other results and all hashes of the golden and of a second sample (about 80 data classes, one per property type) equal those of 0.18.0-alpha.
- "A subclass passed as `other`": a data class is final, so the golden passes an object of another class with the same base, null and another type; the rt test has a class that embeds another one.
- Found, not changed: Q1160 (`Double?` property and NaN), Q1161 (`List<Id?>` never equal), Q1162 (hash of `List<UByte>`), Q1163 (type parameter named like the receiver).
- Verification: `goldenTest` 753 passed (109 `.go` goldens changed, no existing `.out`), afterwards one line added to the new golden and that case run again; `:compiler:backend:test` 45, `StubGeneratorTest` 94, `rt` vet and tests, `launcherSync` and `launcherCheck` ok; the five projects build, vet and pass `gokt test`; parity nats-gokt 25/25, gokt-mqqt 31 same + 6 documented, goktmark 2168 pairs, 0 different. Not run: full `check`, e2e, `releaseDryRun`; docs site not edited.
