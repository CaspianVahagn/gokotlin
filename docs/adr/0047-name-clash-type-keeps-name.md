# 0047 · On a Go name clash a type keeps its name, then a property, then a function

## Status

Accepted

## Date

2026-12-10

## Context

P-163 (genki findings GK-031, GK-005). Kotlin keeps types, properties and functions in separate namespaces; Go has one namespace per package (and one per struct for fields and methods). `class Pipeline` and `fun pipeline(...)` are both `Pipeline` in Go when public (D22), as are `val config` and `fun config(block)` in a class. Until now the clash resolver of `GoNaming` (plan §3.2, `GoNames.kt` `resolve`) gave the name to the first declaration in source order and numbered the others (`Pipeline_2`), with a warning (Q56).

The Kotlin DSL shape is a function named after the type it builds, often declared above it or in another file (`fun pipeline(name, block): Pipeline`). Declaration order then pushed the type to `Pipeline_2` in every generated file: in struct fields, parameters, `*Pipeline_2`, type switches and in the API another Go package sees. Go code names a type far more often than the builder function. Owner decision 2026-12-10: on a type/function clash, the function yields.

## Decision

1. **Ranks.** Of the declarations that want one Go name (after case, escaping and overload mangling), the name goes to, in this order:
   1. a **Go type**: a class, data class, interface, enum class, the type of an object, and the types made for a class (the key struct `PKey`, the base struct `ShapeBase`, the func type of a `fun interface`, the type of a companion that implements an interface);
   2. a **value**: a property (a package variable or constant, a field of a class), the value of an object or companion, an enum entry, the tables of an enum;
   3. a **function**: a function, method, custom accessor, the constructor function `NewX` and the other generated functions.
   Within one rank the declaration order decides as before (files in the given order, declarations in file order). The others get `_2`, `_3`.
2. **Property vs type: the type wins.** A Go type name is used in more places than a variable, and a type that moves breaks more code (Go and Kotlin of other packages). **Property vs function: the property wins.** The common shape is GK-005's configuring function next to its property (`val config`, `fun config(block: Config.() -> Unit)`), the same DSL idea as `pipeline`; the property is the data Go code reads. The same ranks apply to the members of a class (fields before methods).
3. **`@GoName` still wins.** An explicit name is fixed before any rank is applied (P-37); it is the way to give the yielding declaration a better name than `_2`.
4. **The warning** names the renamed declaration, the one that kept the name and the fix: `` function `pipeline` is `Pipeline_2` in Go: `Pipeline` is taken by class `Pipeline` (on a clash a type keeps its name, then a property, then a function); choose its Go name with @GoName("...") ``. When the name is held by something outside the scope (a reserved name, a supertype's member) the old text `is taken by another declaration` stays.
5. **Export check (ADR-0030 #3).** A numbered exported name stays an error in export mode (`gokt build --export-check`, `gokt export`, `api-dump`): the rule decides *which* declaration gets the number, not whether one does, so the exported API never contains `_2`. The error now lands on the declaration of the lower rank.
6. Deterministic: the ranks are a stable sort of the clashing entries, no unordered iteration.

## Consequences

- `class Pipeline` + `fun pipeline` is `type Pipeline struct` + `func Pipeline_2(...)` whatever the order; golden `name_clash_type_function` pins the three pairs (type/function, property/function in a class, property/type at package level), `DriverTest` the warning text.
- Programs whose function came first and whose Go output other Go code used change names (`Pipeline_2` moves from the type to the function). A program that gave the function a `@GoName` (genki's `@GoName("PipelineMain")`) is unchanged.
- Documented in `docs/dialect.md` (naming table, members, export check) and the docs site page `decisions/names-and-visibility`.

## Alternatives rejected

- **Keep declaration order.** Moving a declaration renames a Go type; the DSL shape produces `Pipeline_2` types.
- **A fixed suffix for the yielding function (`PipelineFn`).** Reads better than `_2` but is a second naming scheme, and could clash with a user name in turn; `@GoName` already gives the user the choice.
- **Functions before properties.** A configuring function would keep `Config` and the field would become `Config_2`, the name Go code reads and `encoding/json` writes.

## Amendment P-336 (2026-12-16)

Where the ranking above would number a name, four common patterns get a better answer, each only for pairs that clashed before (a name that compiled stays as it is):

- A function and constructors that share an exported name (`fun newNode()`, the constructor of `Node`): the one function of the source keeps `NewNode`, the constructors are mangled by parameter count (`NewNode_1`). A user-written name outranks a generated one.
- A property and a function of one name in a class that no other package can name (a private class): the property's field is unexported (`index`), the method keeps `Index()`. In a reachable class the field is API and keeps the rank above.
- A method that `go vet`'s stdmethods would report (`writeByte(Byte)`; vet checks every `WriteByte`, `ReadByte`, ... whatever it takes, and compares the spelling `byte`, which a Kotlin `UByte` (`uint8`) is not) is mangled by its parameters (`WriteByte_Byte`); `Seek`, `Format`, `Scan`, `ReadFrom`, `WriteTo` only when vet's discriminating first parameter is there.
- A local function and a value of one name are two Go names (`w_1`).

Also: a package-level name of a test source that main code could import under (`bytes`) is escaped in the test file (`bytes_`), so the Go of a main file does not depend on test sources.

## Amendment P-809 (2026-12-29): the main sources are named first

The ranking (type, value, function) holds among the declarations of one layer: the main sources, then the test fixtures, then the tests. A later layer finds the names of the ones before it
taken and gives way whatever its kind: a `class point` of a test next to a private `fun point()` of the main code is `point_2`, a public overload `show(String)` of a test next to the main
`show(Int)` is `Show_String` while `Show` stays. Rejected: only leaving the tests out of the names that locals avoid (P-336 as it was), because the clash itself renamed main declarations.

## Amendment P-446 (2026-12-23): the builders of a DSL yield silently in a program

The usual Kotlin builder DSL clashes in Go: `inline fun options(block)` next to `class Options`, `inline fun limits(block)` next to `val limits` (nats-gokt NG-004). In a **program** (the
project has a top-level `fun main`; not the export check) an `inline` function that takes a function and yields its name is **not warned about**. No Go name changes: the
ranks above apply as before. Kotlin inlines the calls of such a function and a program has no Go consumer (the reason overload names are not reported there either, P-300).
A top-level one whose every call is inlined has no Go function at all; a member has one, `Limits_2`. A library (no `fun main`) and the export check report it as before, since
there the name is API.

### Draft, not decided (Q1140): libraries and non-inline builders

Still warned about: a DSL published as a library, and a builder that is not `inline` (`fun html { }` next to `class Html`). Each way out changes exported names, so it needs the owner:

1. **Keep** (current): `@GoName` on the builder. Nothing changes for anyone.
2. **A verb prefix for a yielding builder** (`BuildOptions`, `ConfigureLimits`). Reads well in Go; renames `Options_2` / `Limits_2` for Go callers of existing programs and
   libraries, is a second naming scheme and can clash in turn.
3. **No Go function for a public inline builder of a library.** Removes API that Go callers have today (P-177, `gokt export` lists it).

Recommendation: 1. The library author is the one who owes Go callers a good name, and `@GoName("BuildOptions")` is one line.
