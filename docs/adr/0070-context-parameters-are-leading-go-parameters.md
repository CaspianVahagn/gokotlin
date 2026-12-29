# 0070 · Context parameters are leading parameters of the Go function

## Status

Accepted (the owner decided the support of context parameters on 2026-12-29, P-810). Replaces the diagnostic of P-801.

## Context

Kotlin 2.5 has context parameters: `context(l: Log) fun work(n: Int)` asks for a `Log` that the compiler finds where the function is called. On the JVM the context is an ordinary parameter of the method. Go has no implicit arguments; `context.Context` is Go's own idea of a context and is passed by hand, as the first parameter.

The place of the parameter is visible to Go code that calls an exported function, and in `api.txt`. It cannot be changed later without breaking such callers.

## Decision

1. **A context parameter is an ordinary Go parameter, and the contexts come first**, in the order of the source: `func Work(l *Log, n int)`. The full order is receiver of the method, Go's `ctx` of a `suspend` function, contexts, extension receiver, the other parameters: `context(l: Log) suspend fun String.send(n: Int)` is `func String_send(ctx context.Context, l *Log, s string, n int)`. It is the order of the JVM, with `ctx` where Go wants it. A function type is the same: `context(Log) String.(Int) -> Unit` is `func(*Log, string, int)`.
2. **The property accessors take the contexts too**: `GetSize(l)`, `SetMark(l, s, v)`, also for a property that would be a field without them.
3. **An unnamed context has a Go name only when it is used.** `context(_: Log)` that nothing reads is `_`; one that is handed on to another function is named after its type (`log`), and gets a number where the function already has that name. The names of the program never change because of it.
4. **A context is not put into `context.Context`.** Its type would be lost and a missing value would be an error at run time.
5. **A function and its twin with the context as an ordinary parameter** (`context(l: Log) fun work()` beside `fun work(l: Log)`) are both kept: the later one is `Work_Log_2`, with the warning that recommends `@GoName` (ADR-0047). The JVM refuses the pair, because both have one JVM signature; Go code only needs two names.
6. **A callable reference (`::work`) stays an error.** Kotlin 2.5 allows it only with the experimental flag `-Xcallable-references-to-contextual`. The message names the lambda to write.

## Alternatives

| Alternative | Why not |
|---|---|
| Contexts after the other parameters | a trailing `vararg` must be last in Go, and defaults would stand in front of the contexts |
| The extension receiver first, then the contexts | `String_send(s, l, n)` reads well, but function values with contexts and Kotlin's own order (contexts first, `f(log, "x", 1)`) would differ from it |
| One struct for all contexts | a type that the source does not have, at every call from Go |
| Go's `context.Context` with keys | no types, errors at run time |

## Consequences

- The pass `ContextParameterLowering` runs first and makes the parameters ordinary ones; no other pass and nothing in the code generation knows contexts.
- To add, remove or reorder a context of an exported function changes its Go API, as for any parameter.
- A library header keeps the contexts as they are written.
- Kotlin decides which value is passed: the innermost scope that has one. Nothing is looked up at run time.
