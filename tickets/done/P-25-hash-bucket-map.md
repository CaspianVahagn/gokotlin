# P-25 · Hash-bucket map for keys by `equals`/`hashCode` (lists, custom `equals`)

| Field | Value |
|---|---|
| Stage / WP | S2 (plan), post-POC; split from P-18 by the owner decision of 2026-12-03 |
| Depends on | P-18 |
| Route | research → scout |
| Spec | docs/open-questions.md Q11; P-18 ADR; docs/adr/0004 (collections) |

## Goal
Keys that a Go map cannot compare (lists, data classes with non-comparable fields, classes with their own `equals`) work through `rt.HashMap` / `rt.HashSet` (buckets by `hashCode`, `equals` inside), **in concrete code only**.

## Scope
- in: `Set<List<Int>>`, `Map<List<Int>, V>`, data-class keys with a `List` field, custom-`equals` keys; printing, equality, `keys`/`values`/`entries`, the common transforms
- in: a diagnostic when such a map reaches generic code (`fun <K, V> f(m: Map<K, V>)`) or a Go function, instead of a second representation in generic code
- out: insertion order (Q197: Go map order stays), ordered maps

## Acceptance criteria
- [x] ADR (representation, the generic-code limit, cost); golden cases `set_of_lists`, `map_custom_equals`, a diagnostic case for generic code
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Only start when a program needs it (owner decision 2026-12-03: option (a) of P-18 first).

**Deferred (owner decision 2026-12-03), started on the owner's request of 2026-12-08.** Until then a non-comparable key (a `List`, a data class with a `List` / `Double` / nullable field, a class with its own `equals`) is a compile-time diagnostic (ADR-0024); workarounds: a data class of comparable fields, a `joinToString` string key, a value class.

## Completion note

2026-12-08. Done ([ADR-0043](../../docs/adr/0043-hash-bucket-map.md), amends ADR-0024).

- `rt/hashmap.go` (+ `hashmap_test.go`, table-driven): `rt.HashMap[K, V]` / `rt.HashSet[E]`, buckets `map[int][]int` over an insertion-ordered entry slice, keys by `rt.HashCode` / `rt.Equals`; `String`, `Equals`, `HashCode`, `All()` (`iter.Seq` / `iter.Seq2`).
- Compiler: `TypeMapper.isHashKey` / `isHashed` / `hashedKey` choose per key type (a List / Collection, Float / Double, Pair / Triple, any class of the program that is no plain / key-struct / identity key; nullable keys, arrays, Set / Map / MutableList keys stay reported); `collectionType` maps to `*rt.HashMap` / `*rt.HashSet`. `codegen/HashedCollections.kt` holds the table of operations as `@GoIntrinsic` templates, `IrToGo.expandIntrinsic` swaps the spec for a hashed receiver (any other intrinsic: an `unsupported` diagnostic that lists what works), `rangeOver` loops `range x.All()`, map literals build `rt.Entry` values, the Q67 `if _, ok := m[k]` forms skip hashed collections. The template parser now accepts `` `rt`.Name[$T0]($0) `` with none or several arguments.
- Generic code limit: `TypeMapper.argumentProblem` reports a hashed key instantiating a type parameter that is a key (`fun <K> f(s: Set<K>)`); `GoCalls.arguments` reports a hashed collection passed to a Go function.
- Golden: `set_of_lists`, `map_custom_equals`, `hashed_collections_usage` (run cases, outputs checked by hand against Kotlin semantics: no JVM Kotlin on this machine), `hashed_generic_unsupported` (diagnostics); `set_custom_equals` and `collections_unsupported` now cover the keys that stay reported (nullable, Set as key). Every other golden is byte-identical.
- Docs: dialect.md (map keys), docs site `guide/collections.mdx`, `guide/data-classes.mdx`, `decisions/collections.md`, `reference/agents.md`, `reference/not-supported.md` (sources; `pnpm run publish` left to the sentinel). Q11 and Q218 updated, Q484 added for the leftovers.
- Deviations: the hashed form keeps insertion order (the ticket said Go map order stays out of scope; the order costs one slice and makes outputs equal to Kotlin's, ADR-0043 #4); a Go-function parameter case has a diagnostic but no golden (needs a binding stub).
- Verification: `./gradlew goldenTest` (354 cases), `build check e2eTest interopTest`, `(cd rt && gofmt -l . && go vet ./... && go test ./...)`.
