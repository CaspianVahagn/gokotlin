# Spike S0-01 (throwaway): K2 frontend with a source-only stdlib

Status: **KEEP as reference until S0-02 lands, then delete** (S0-02 owner removes `spikes/` and the `include(":spikes:s0-01")` line in `settings.gradle.kts`). The code is not product code: it lives outside the `compiler/frontend-bridge` boundary on purpose and is not tested.

Decision record: `docs/adr/0001-frontend-configuration.md`. Builtin list: `docs/research/s0-01-builtins.md`.

## What it does

`src/main/kotlin/Main.kt` takes source directories (stub stdlib first, then user code) and runs, in-process and with an **empty library list**:

1. `CompilerConfiguration.create(...)` + language settings with `-Xstdlib-compilation` / `-Xallow-kotlin-package` as analysis flags,
2. `prepareWasmSessions` (one source session, no klibs) and LightTree FIR build + resolve + common checkers,
3. optionally `runPlatformCheckers` (Wasm-JS or Wasm-WASI set),
4. `convertToIrAndActualize` (FIR to `IrModuleFragment`),
5. optionally a `FunctionInlining` run (`--inline`),
6. prints `IrModuleFragment.dump()` and the list of external package fragments referenced from the IR (must be empty).

## Tasks

```
mise exec -- ./gradlew :spikes:s0-01:run                       # hello: IR dump of fun main() { println("hi") }
mise exec -- ./gradlew :spikes:s0-01:runMin                    # same with the greedy-minimised stdlib (stdlib-min/)
mise exec -- ./gradlew :spikes:s0-01:runInline                 # stdlib `inline fun run` inlined into user code
mise exec -- ./gradlew :spikes:s0-01:runFold                   # where Int constants are folded
mise exec -- ./gradlew :spikes:s0-01:runExternalJs|Wasi        # platform checkers reject `external`
mise exec -- ./gradlew :spikes:s0-01:runExternalNoPlatformCheckers
```

## Layout

| Dir | Content |
|---|---|
| `stdlib/kotlin/` | stub stdlib (16 files): the minimal builtin set plus the declarations that fir2ir resolves lazily (see builtins doc) |
| `stdlib-min/kotlin/` | greedy-minimised subset that still passes hello |
| `stdlib-inline/` | adds `Function0` and `inline fun <R> run(block: () -> R)` for the inliner proof |
| `hello/`, `inline-demo/`, `fold-demo/`, `external-demo/` | user sources |
