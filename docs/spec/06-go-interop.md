# 06 · Consuming Go libraries (S5)

## Goal

Kotlin code calls any Go package listed in `go.mod` through generated `external` stubs, with Go errors surfacing as Kotlin exceptions.

## Flow

```mermaid
flowchart TD
  Start([gokt build]) --> Mod[read go.mod + go.sum]
  Mod --> Key["cache key per package = modules of its import closure (path@version; a local replace by content, P-183)<br/>+ go version + gokt-bind + schema/data revision + tags + go env"]
  Key --> Hit{cache hit?}
  Hit -->|yes| Json[("build/gokt/cache/(key)/*.json<br/>(of the go.work that lists the project, P-183)")]
  Hit -->|no| Bind[gokt-bind packages...]
  Bind --> BOk{load ok?}
  BOk -->|no| Fail([report go/packages errors, exit 1])
  BOk -->|yes| Json
  Json --> Stub[stub generator]
  Stub --> Kt[(build/gokt/bindings/go/**.kt)]
  Kt --> FE[frontend: sources + stubs + stdlib]
  FE --> Codegen[codegen: calls into Go]
```

Which packages are bound: every Go import path referenced by a Kotlin `import go.<path>.*`, plus transitive types reachable from their exported API (stubbed as opaque if their package is not imported).

## Sequence: bind

```mermaid
sequenceDiagram
  autonumber
  participant D as Driver
  participant B as gokt-bind
  participant P as go/packages
  participant T as go/types

  D->>B: gokt-bind -dir <module> -out <dir> net/http encoding/json
  B->>P: Load(NeedTypes|NeedSyntax|NeedDeps)
  alt errors
    P-->>B: package errors
    B-->>D: exit 1, errors on stderr
  else ok
    P-->>B: []*Package
    B->>T: walk exported scope
    B->>T: Implements(T / *T, I) for every named type × interface in scope
    B-->>D: <pkg>.json (schema v1), exit 0
  end
```

## Bind JSON schema v1

```mermaid
erDiagram
  PACKAGE ||--o{ TYPE : declares
  PACKAGE ||--o{ FUNC : declares
  PACKAGE ||--o{ VALUE : declares
  TYPE ||--o{ FIELD : has
  TYPE ||--o{ METHOD : has
  TYPE ||--o{ TYPE_PARAM : has
  TYPE ||--o{ IMPLEMENTS : satisfies
  FUNC ||--o{ PARAM : takes
  FUNC ||--o{ RESULT : returns
  FUNC ||--o{ TYPE_PARAM : has
  METHOD ||--o{ PARAM : takes
  METHOD ||--o{ RESULT : returns
  METHOD ||--o{ TYPE_PARAM : has

  PACKAGE {
    int schemaVersion
    string path PK
    string name
    string module
    string moduleVersion
    string goVersion
  }
  TYPE {
    string name PK
    string kind "struct|interface|named|alias"
    json underlying "TypeRef"
    string doc
  }
  FIELD {
    string name
    json type "TypeRef"
    bool embedded
    string tag
  }
  METHOD {
    string name
    bool pointerRecv
    bool variadic
    string doc
  }
  FUNC {
    string name PK
    bool variadic
    string doc
  }
  PARAM {
    string name
    json type "TypeRef"
  }
  RESULT {
    string name
    json type "TypeRef"
  }
  TYPE_PARAM {
    string name
    json constraint "TypeRef"
  }
  IMPLEMENTS {
    string iface "pkg.Name"
    bool viaPointer
  }
  VALUE {
    string name PK
    string kind "const|var"
    json type "TypeRef"
    string constValue
  }
```

`TypeRef` = `{kind: basic|named|pointer|slice|array|map|chan|func|interface|struct|typeparam, …}`, recursive.

## Stub mapping

```mermaid
flowchart TD
  F([Go func F]) --> Res{results}
  Res -->|none| U["fun f(...)"]
  Res -->|R| One["fun f(...): R"]
  Res -->|error| E0["fun f(...) — throws GoError"]
  Res -->|R, error| E1["fun f(...): R — throws<br/>fun fResult(...): Result&lt;R&gt;"]
  Res -->|A, B| T2["fun f(...): Pair&lt;A,B&gt;"]
  Res -->|A, B, error| T2E["fun f(...): Pair&lt;A,B&gt; — throws<br/>fun fResult(...): Result&lt;Pair&lt;A,B&gt;&gt;"]
```

Type mapping follows plan §S5.3 table, with the decisions of [ADR-0009](../adr/0009-go-binding-stubs.md) (`Tuple2` is the stdlib `Pair`, three results a `Triple`; nullability; integers; `error` is `GoError?`, as a parameter `GoErrorValue?`, ADR-0066 amendment P-868). Package `net/http` → Kotlin `package go.net.http`; names lowerCamel for funcs, unchanged for types. Every stub member carries `@gokotlin.GoName` (Go name, package, receiver kind, error shape) for the call codegen of S5-07.

Package qualifier (P-295, [ADR-0051](../adr/0051-go-package-qualifier.md)): a package with functions, variables or constants also gets the object `` `package` `` at the end of its file (the same declarations once more, `@GoName(recv = "package")`) and, in `go/<path>@qualifier.kt`, ``typealias sha256 = go.crypto.sha256.`package` `` in the Kotlin package above, so `import go.crypto.sha256` then `sha256.new()` resolves; the first lowering calls the top-level declaration instead. P-303: only for the packages that a source imports as a qualifier (`BindRequest.qualifiers`: an import without `.*` whose names are the Kotlin package of the package it binds); the set is part of the stub-set cache key and is listed in `<stubs>/qualifiers.txt` for `gokt doctor`.

Defined map and slice types (P-158, P-316): a `type X map[K]V` / `type X []T` with methods Kotlin calls is a class held as the Go value (`recv = "value"`), `X()` is `make(X)` / `X{}`. When it is not generic and needs no conversion of its keys / elements, the stub adds the map members `get` / `set` / `contains` / `containsKey` / `remove` / `clear` / `size` / `isEmpty` / `keys` / `values` (a slice: `get` / `set` / `size` / `isEmpty`) as `@GoIntrinsic` templates (those of `Map` / `List`), and `operator fun iterator()` with `@GoName(recv = "range")`, which `ForLoopsLowering` turns into Go's `range` and which is reported when called; a name a Go method of the type has is left to the method. A slice type whose elements have a conversion also gets `constructor(elements)` and `toList()` / `toByteArray()` (`recv = "elements"`, the token of the whole slice in `params` / `returns`) and `add(element)` (a `"pointer"` method with the name `append`, which `GoPointerReceiverLowering` reports where only a copy would grow) (P-799). A `"pointer"` method of such a class changes the place its receiver was read from: a variable, a field, or what the box of a `T?` holds (`GoValuePlaces` puts the place where the inliner made a temporary); a copy is a warning (P-816).

```mermaid
flowchart LR
  I["import go.crypto.sha256<br/>sha256.new()"] --> TA["typealias go.crypto.sha256<br/>(go/crypto/sha256@qualifier.kt)"]
  TA --> O["object go.crypto.sha256.package<br/>member new()"]
  O -->|GoPackageQualifierLowering| F["top-level go.crypto.sha256.new()"]
  F --> G["Go: sha256.New()"]
```

## Sequence: call into Go returning error

```mermaid
sequenceDiagram
  participant K as Kotlin code (generated Go)
  participant G as os.ReadFile
  K->>G: rt.Must(os.ReadFile(path))
  G-->>K: data, err
  alt err != nil
    K->>K: panic(rt.NewGoError(err))
  else ok
    K->>K: use data
  end
```

`rt.Must(f())` (`Check` for an error only, `Must2` / `Must3` for a `Pair` / `Triple`) is the generated form: Go passes the results of one call on as the arguments of another, so the call stays one expression wherever the Kotlin call stood, and `val (a, b) = f()` is `a, b, _t1 := f(); rt.Check(_t1)`. The `fResult` twin is `rt.ResultOf(f())` (S5-07). A read that may return data together with `io.EOF` (`Read`, `ReadAt`, `ReadString`, `ReadBytes`, `ReadSlice` of a Go method receiver) is filtered first, `rt.Must(rt.EOFLater(r.Read(buf)))`: the data now, the `io.EOF` thrown by the next call ([ADR-0054](../adr/0054-go-read-data-with-eof.md), P-341).

## Kotlin class implementing a Go interface

```mermaid
classDiagram
  class Writer { <<external interface go.io.Writer>> write(p: List~Byte~): Int }
  class Upper { <<Kotlin class>> override write(p) }
  class UpperGo { <<emitted Go>> Write(p []byte) (int, error) }
  Writer <|.. Upper
  Upper ..> UpperGo : emits exact Go method set
```

- method on Go interface implemented in Kotlin: thrown exception → returned `error` (recover wrapper); normal return → `nil` error
- `@GoTag("json", "name")`, `@GoTag.Json("name")`, `@GoTags("json", "yaml")` on property or class → struct tag (S5-09, P-20, ADR-0016)

## Interop intrinsics (S5-05, S5-06)

| Kotlin | Go |
|---|---|
| `defer { … }` | `defer func() { … }()` |
| `go { … }` | `go func() { … }()` |
| `Chan<T>(cap)`, `ch.send(v)`, `ch.receive()`, `ch.close()`, `for (x in ch)` | `make(chan T, cap)`, `ch <- v`, `<-ch`, `close(ch)`, `for x := range ch` |
| `select { onReceive(ch) { v -> }; onSend(ch, v) { }; default { } }` | `select { case v := <-ch: …; case ch <- v: …; default: … }` |
| `ptr(x)` / `deref(p)` | `&x` / `*p` |
| `var v = zeroValue<T>()` (reified `T`, P-289, ADR-0050) | `var v T`; a Go struct `v := &pkg.T{}`; a non-null array or hash-keyed `Set` / `Map` the empty value (`[]int{}`, P-410); stored or returned elsewhere the Go literal (`return 0`, `x = int64(0)`); a class of the program is a diagnostic |

## Constraints

- bind JSON is deterministic (sorted keys and members) → golden-testable
- bind JSON encoding notes (schema v1): one file per package named `<import path with "/" replaced by "_">.json`; `goVersion` is major.minor only; struct fields keep declaration order, all other members are sorted by name; variadic params keep the slice type `[]T` with `variadic: true`; `IMPLEMENTS.iface` is `<import path>.<Name>`; constraint unions are recorded in `TypeRef.unions`, embedded interfaces in `embeds`, interfaces with unexported methods carry `sealed: true`; a named `TypeRef` has `pkgName` (the package clause name) only when it differs from the last element of `pkg` (a `/vN` element skipped), an additive optional key (P-103, no version bump; the cache revision changes); `TYPE.methodSet` (additive, P-540, ADR-0066) is the method set of the value that Kotlin holds as sorted identity lines (`Read([]uint8)(int,error)`), from which the stub generator finds the interfaces of all bound packages that a type satisfies; `hidden` (additive, P-660) lists by package (`path`, `name`, `types`) the types that the package exports an alias of and that Go code outside cannot name, of an internal package or not exported, each described as an entry of `types`: the stub generator puts them into the stub file of their package under the `@GoName` of the alias; generic type params are `TYPE.typeParams` / `FUNC.typeParams` / `METHOD.typeParams` (Go 1.27 generic methods, P-441)
- stubs never hand-edited; regenerated when cache key changes
- cache key and place (P-183, GK-042): a package is keyed by the Go modules of its import closure (`go list -mod=mod -deps` on a copy of `go.mod` / `go.sum`, `-modfile`: path and version of each, a replacement by path and version, a local replacement by the content of its directory without nested modules) plus Go version, `gokt-bind` identity, schema / data revision, tags and `GOFLAGS` / `GOTOOLCHAIN` / `GOPROXY`, not by the bytes of the project's `go.mod`; so the projects of a workspace share the entries. A package of the main module or with a `go list` error in its closure, a listing that would add a requirement to `go.mod`, a module with a `vendor` directory and a `GOFLAGS` with other flags than `-mod=mod` / `-mod=readonly` keep the key over `go.mod` and the local replace targets. The cache directory is `build/gokt/cache` below the nearest `go.work` (at the project or above) that lists the project in a `use` directive, else the project's own `build/gokt/cache`. Entries are written atomically (temp file, rename), so two builds may share the directory
- untranslatable API (unsafe.Pointer, complex generics constraints) → stub omitted + comment in stub file, never a frontend error; a stub declaration that Kotlin rejects all the same is left out of the analysis with a warning (P-441)
