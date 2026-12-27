# P-691 · `o?.size` of an `Array<T>?` that is already smart-cast is refused

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (arrays, nullable types) |

## Goal
A null test that Kotlin knows to be unnecessary compiles for an `Array<T>` as it does for a list.

## Evidence
Found by P-673 (also in 0.20.0-alpha):
```kotlin
fun f(o: Array<String>?) {
    println(o!!.size)
    println(o?.size)            // also (o ?: return).size, o?.indices, o?.isEmpty()
}
```
`unsupported: operator EQEQ on kotlin.Array, kotlin.Nothing?`. After `o!!` (or in `if (o != null)`) the receiver has the type `Array<String>`, and `==` with null is only known for `Array<T>?` (P-680). Kotlin warns ("unnecessary safe call") and compiles. `List<T>` works.

## Scope
- in: `?.`, `?:` and `== null` of an `Array<T>` and of the primitive arrays whose type is not nullable
- out: `T : Array<X>` type parameters

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin, normal and `--prod`: safe call, elvis, `== null` after `!!` and inside `if (o != null)`
- [ ] Definition of Done (CLAUDE.md) satisfied
