# P-851 · Two `init` blocks with a local of the same name: the second object gets the first value

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.4 |
| Depends on | - |
| Route | major |
| Spec | compiler/backend |

## Goal
An `object` in an `init` block captures the local of its own block.

## Scope
**Silently wrong**, rare, not new in 0.22.3. Prints `2 2`, on the JVM `2 3`:

```kotlin
interface R { fun read(): Int }
class H(val a: Int) {
    val x: R
    init { val s = a + 1; x = object : R { override fun read() = s } }
    val y: R
    init { val s = a + 2; y = object : R { override fun read() = s } }
}
fun main() { val h = H(1); println("${h.x.read()} ${h.y.read()}") }
```

The Go declares `s_1` for the second block and calls `newObjectObj2(s)`. Right already: a lambda instead of the object, and two blocks (`if`) of a function.

- in: the arguments of the constructor of a local object or class use the Go name of the captured variable, in every place where a name was changed to be unique.
- out: -

## Acceptance criteria
- [x] golden `init_blocks_same_local`: the program above, a local class instead of the object, three blocks, `var` instead of `val`, a companion object; output from JVM Kotlin
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Found by the agent of P-847 (2026-12-30).

## Completion note

- Date: 2026-12-30
- **Cause.** An anonymous object is lifted to the file before `ClassLowering`; its members read the captured variables by IR reference, not through arguments. `ClassLowering` put a **copy** of each initializer into the constructor (`deepCopyWithSymbols`), so the object still named the variable of the original, which was in no function any more. `GoNames.local` answers for an unknown variable with its Kotlin name, which happened to be right while that name was free. So not only a second `s` was wrong: also a name that Go does not have, the receiver's name, a local function, and an object in an argument of the superclass constructor.
- **Fix.** One constructor that runs the initializers (nearly every class) gets the statements themselves, no copy. Several constructors: an initializer with an object that captures a variable of it becomes a private member function `initBlock()` / `init<Property>()` that each calls (`ClassLowering.shared`), one class of the object as on the JVM. All other initializers are copied as before.
- **Enum.** The code generator evaluates the constructors for each entry on copies. The objects get their values as constructor arguments there (`CapturedValues.pass`), all statements are copied at once and the copies keep the Go names (`GoNames.nameCopy`); a shared `var` or local function is found by `captureCopies`.
- **A second cause, found by the search for sibling forms:** `ScopeClashes` did not see what an object captures. A constructor parameter whose name a local of an `init` block has was reused for that local although an object read the parameter later. Silently wrong: golden `init_local_hides_parameter`, `3 3` instead of `3 1`.
- **Guard.** `ClassCodegen.readValue` reports a captured variable that no code declares instead of taking a name by chance. No golden reaches it.
- **Check for more of the kind.** A temporary check of the lowered IR (each value that is read, and each value that an object captures, is declared in the same function) over all 1296 golden and debug cases and the new programs: no other place.
- **Local class.** A local class that captures a value is refused, as before (`local class L reads s of the enclosing function`); one that gets it as an argument is in the golden.
- Goldens (`.out` from JVM Kotlin 2.5.0): `init_blocks_same_local`, `init_local_hides_parameter`, `init_object_constructors`, `init_object_constructor_classes`, `enum_init_object`, `enum_init_object_unsupported`. No existing golden changed.
- Deviations: none.
- Verification: on the final code of P-851 and P-849 together: `goldenTest` 1302 passed, 0 failed, 0 skipped; `:compiler:backend:test` 60 and `:compiler:driver:test` 359 (2 skipped), 0 failed; `compareJvm -Pseed=1` 990 programs, 976 the same, 6 refused as documented, 8 different, all of known causes; the new goldens also with `--prod`.
