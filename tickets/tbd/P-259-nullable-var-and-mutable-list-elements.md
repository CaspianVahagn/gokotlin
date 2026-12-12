# P-259 · Generated Go that does not compile: a non-null value assigned to a top-level `var x: String?`, the elements of a `List<MutableList<T>>`; `MutableList?` safe calls

| Field | Value |
|---|---|
| Stage / WP | backend (dogfooding findings of the native `gokt`) |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md (nullable types, ADR-0003; nullable collections, ADR-0019); Q631 |

## Goal
Three constructs that the launcher's binder port (P-253) hit compile to Go that builds (or are compiled at all):
1. `private var cached: String? = null` at top level, then `cached = id` with `val id: String`: the Go is `cached = id` for a `var cached *string` (`cannot use id (variable of type string) as *string value`); `gokt build` exits 0 and `go build` fails. The same assignment to a `String?` property of a class compiles (`rt.Ptr`).
2. `val out = ArrayList<MutableList<String>>()` and `for (b in out) b.size`, `"a" in b`, `listOf("x") + b`: the loop variable is the `*[]string` of the box and is used as a slice (`invalid argument: b (variable of type *[]string) for built-in len`); `gokt build` exits 0.
3. `m[k]?.distinct()` with `m: HashMap<String, MutableList<String>>`: `unsupported: implicit cast from kotlin.collections.MutableList? to kotlin.collections.List (S3-08)`; a diagnostic, not wrong Go, but a plain Kotlin call.

## Scope
- in: the three, a golden case each (with `go vet` of the output), the launcher's work-arounds removed (`generatorId` member instead of a top-level `var` in `launcher/src/main/kotlin/Binding.kt`, the `List<List<String>>` batches of `GoBinder.probe`, the `?: return` of `PackageIndex.interfacesSatisfiedBy` in `StubTypes.kt`), `launcherSync`.
- out: —

## Acceptance criteria
- [ ] goldens: a top-level nullable `String`, `Int` and class var assigned a non-null value (and read back); a `for` over a `List<MutableList<T>>` / `ArrayList<MutableList<T>>` using `size`, `in`, `+`, indexing; a safe call of a collection function on a `MutableList?` / `List?` map value
- [ ] `gokt build` of a construct that would give Go that does not compile reports a diagnostic instead (CLAUDE.md: never silently wrong Go)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Repro (a project with only this `Main.kt`, `gokt-jvm build`, then `go vet ./gen/...`):
```kotlin
private var cached: String? = null
fun remember(s: String): String { val known = cached; if (known != null) return known; val id = s + "!"; cached = id; return id }
fun batches(): Int { val out = ArrayList<MutableList<String>>(); out.add(ArrayList()); var n = 0; for (b in out) n += b.size; return n }
fun main() { println(remember("x")); println(batches()) }
```
