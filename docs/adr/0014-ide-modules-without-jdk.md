# ADR-0014: IDE analysis modules have no module SDK (set by the gokotlin plugin)

Status: Accepted (GUI check pending user verification). Ticket S8-13, finding Q187. Amends ADR-0010.

## Problem

ADR-0010 gives the `:ide-*` / `:stdlib` modules the arguments `-Xstdlib-compilation -no-stdlib -no-jdk`. IntelliJ ignores `-no-jdk` and analyses a module against its module SDK (the toolchain JDK from the Gradle import). K2 then maps `kotlin.String` / `CharSequence` / `Iterable` / `Collection` to `java.lang` / `java.util` and adds their members: `stdlib/src/kotlin/String.kt` reports a missing `subSequence`, `"".isEmpty()` is unresolved, `iterator()` is ambiguous. `gokt` and the `-PideProbe` compile are unaffected, so the probe check of ADR-0010 cannot see this class of error (reproduced by removing `-no-jdk` from the arguments).

## Options

1. **Gradle import gives the modules no SDK.** The module SDK comes from the Gradle IDEA model (`javaLanguageSettings.jdk`: the toolchain, else the Gradle JVM); the `idea` plugin DSL has no "no SDK" value, and a Kotlin target without a JDK means Kotlin Multiplatform (common / metadata compilation), a rewrite of the 157 modules, `-PideProbe`, `ideStubs` and the per-case modules. Not attempted: no small, verifiable change exists.
2. **The gokotlin plugin clears the SDK (chosen).** `GoktModuleSdk` sets the module SDK of the analysis modules (`<root>.ide-*[.main|.test]`, and `<root>.stdlib.*` in a project that has `ide-*` modules) to none: after every Gradle import (`ProjectDataImportListener.onImportFinished` / `onFinalTasksFinished`, subscribed on the project message bus through `<projectListeners>`) and at project startup (`ProjectActivity`, for the state persisted by the last import). It is idempotent and leaves all other modules alone.
3. **Manual `<No SDK>` in Project Structure.** The next Gradle sync resets it; only a fallback for users without the plugin.

## Consequences

- The fix needs the plugin (ADR-0012); without it the stdlib files show the false errors. `docs/ide.md` states this and the manual fallback (lost on every sync).
- Tested: `GoktModuleSdkTest` (heavy fixture: modules with an SDK or inherited SDK lose it, plain modules and a `stdlib` module without `ide-*` siblings keep theirs, idempotent). Not tested headlessly: that K2 then really maps no JDK classes (the fixture cannot set `-Xstdlib-compilation` through public API), and that the import listener fires in a real Gradle sync. Both are the manual steps in `docs/ide.md` (pending user verification, S8-13).
- A module with no SDK is the expected, supported IntelliJ state; the IDE shows "Module SDK is not defined" in Project Structure only.
