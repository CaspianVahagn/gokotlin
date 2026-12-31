# 0066 · Go's structural interfaces are supertypes in the stubs, over all bound packages

## Status

Accepted (P-540).

## Date

2026-12-25

## Context

A Go value goes where an interface is expected whose methods it has, whichever package declares either. Kotlin is nominal: a class has the interfaces it names. The stubs
named an interface only when `gokt-bind` saw both types from one package (the type's own scope and its imports, P-66 and P-75 for the other direction). Two packages that do not
import each other, the normal case for Go's small interfaces, had no edge: `flate.newReader(newBufferString("abc"))` works because the parameter is an `io.Reader`, but a function that takes
`flate.Reader` refused a `bytes.Buffer`, and `canvas.render(dc.renderTarget())`, the documented line of gogpu/gg, did not compile (gokt-physics PH-010). `as` gave a warning
that the cast can never succeed, then an error; only the detour over `Any` worked.

## Decision

1. **`gokt-bind` writes the method set of every type as text** (`TYPE.methodSet`): one line per method with its name, parameter and result types. Aliases are resolved,
   parameter names are left out, unexported names carry their package. Two methods have one line exactly when Go calls their names and types identical, so a type satisfies an interface when it has all its
   lines. A test compares this with `types.Implements` for every pair of some 30 packages. The set is that of the value Kotlin holds: the pointer for a struct, the value for any
   other defined type. Constraints and generic interfaces have none.
2. **The stub generator compares the sets of all bound packages** and writes the interfaces as further supertypes, sorted by their Go name:
   `class Buffer : go.compress.flate.Reader, ...`. The JSON of a package depends on that package alone, so its cache entry stays valid whatever else is bound.
3. **The supertypes change nothing else of a class.** Its members keep their text. Where the interface has a method with other Kotlin parameter types (a pointer or interface
   parameter is nullable where Kotlin calls, non-null where Go does), the class also declares that form, with `LowPriorityInOverloadResolution`, so the call `dog.visit(null)`
   means the same whether or not the package of the interface is bound.
4. **An interface extends another one** only when it has strictly more methods (no cycles) and all methods of the other with the same Kotlin types. Otherwise a Kotlin
   class that implements it would have to implement more, depending on what else is bound.
5. **An `as`, `as?` or `is` of a Go class for a Go interface is decided at compile time.** When Go agrees it is the plain value (a nil pointer becomes `null`, not an interface that
   holds a nil pointer). When not, it is an error that names the method: `bytes.Buffer does not implement io.Seeker: the method Seek is missing`, or `has a pointer receiver`.
   The frontend's warning `This cast can never succeed` is dropped for a cast to a Go interface.

## Consequences

- The text of a stub depends on the set of bound packages. This was so before (`implementedBy`), but more stubs change now when a package is added; a library whose stubs change is
  compiled again.
- Kotlin infers better common types: `listOf(time.Second, time.March)` is a `List<Stringer>` (was `List<Any>`), and an overload for the interface wins over one for `Any`.
- Two interfaces with the same methods (`draw.Speaker`, `base.Speaker`) do not extend each other. A value of one goes to the other with `as`, a Go type assertion at run time.
- A type whose package is not bound (an opaque class) has no known methods: the diagnostic says to bind the package.
- An implementation by pointer of a defined type that is no struct is no supertype any more (`func (l *Level) Set(string) error` of a `type Level int`): it gave Go that does not
  compile, because Kotlin holds the value.

Measured on gokt-physics (51 bound packages, among them gogpu/gg; three runs of the binder):

| | before | after |
|---|---|---|
| `gokt-bind`, all 51 packages | 830 to 877 ms | 828 to 852 ms |
| bind JSON, all / gg | 4,258 KB / 474 KB | 4,479 KB / 508 KB (+5 % / +7 %) |
| stubs, all / gg | 2,812 KB / 272.5 KB | 2,835 KB / 273.1 KB (+0.8 % / +0.2 %) |

## Alternatives rejected

- **`types.Implements` over all packages in the binder.** The JSON of one package would then depend on the others, and every new import would bind everything again.
- **Supertypes made by a frontend extension, or a changed subtype check in K2.** The IDE reads the stubs as Kotlin sources and would show errors where the build has none.
- **Only a checked cast.** `read(newBufferString("abc"))` is the ordinary Go line and would still not compile.

## Amendment P-868 (2026-12-31): `error`

`error` is the one Go interface that is no interface in Kotlin: a Go `error` is the exception `GoError` around it. A Go type with `Error() string` therefore has the
supertype `GoErrorValue`, a stdlib interface that stands for the Go `error` itself, by rule 1 and with the method set of the value that Kotlin holds.

- `GoError` is a `GoErrorValue` too. A parameter of the type `error` is `GoErrorValue?`, so it takes a Go value, a `GoError` and `null`.
- The other positions stay `GoError?`: Kotlin reads them (`e.message`, `throw`), and Kotlin has no implicit conversion there. `asGoError()` is the explicit one.
- Rejected: stubs that extend `GoError` (their members `err`, `message` and `cause` clash with the exception's, `PathError.err` for one), and an implicit conversion made by the
  frontend, for the reason above (the IDE).
