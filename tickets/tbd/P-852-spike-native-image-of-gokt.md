# P-852 · Spike: GraalVM native image of compiler and backend

| Field | Value |
|---|---|
| Stage / WP | S9, starts after the release of 0.22.9, alongside 0.23.0 |
| Depends on | - |
| Route | major |
| Spec | docs/research/2026-12-30-kotlin-compiler-go.md, ADR-0032, ADR-0033 |

## Goal
Know with numbers whether gokt can run without a JDK as a native image of the JVM compiler and the gokt backend.

## Scope
- in: start time and memory of JetBrains' own native image of kotlinc 2.5.0 as a first look; then `gokt-jvm` as a native image that builds hello and gokt-realworld with the same Go output; size, build time and memory of the image; cold and repeated compile time against the JVM with AOT cache and with the daemon
- out: shipping it, other platforms than Linux x86_64

## Acceptance criteria
- [ ] numbers for the points above, or the exact point at which it fails
- [ ] licence and cost of Oracle GraalVM against the community edition stated (G1, profile-guided optimisation)
- [ ] recommendation as an ADR draft; ADR-0033 and Q27 corrected where they say that the compiler does not support it
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
All builds in a throwaway container with a memory limit. Owner, 2026-12-30: a future ticket; the 0.22.4 tickets come first. Wanted result: gokt released as a native binary too, if it works.

**What JetBrains has** (read 2026-12-30, `prepare/compiler-native-image` of the tag `v2.5.0`, Apache 2.0): `reachability-metadata.json` for exactly `kotlin-compiler-embeddable`, our dependency (331 reflection entries, 23 resource entries, 54 KB, from about 3 to 4 hours of box tests under the tracing agent), and the options in its `build.gradle.kts`: `-H:+AddAllCharsets -H:+UnlockExperimentalVMOptions -H:+AllowJRTFileSystem --enable-native-access=ALL-UNNAMED --sun-misc-unsafe-memory-access=allow` and five `--add-opens`. It wants a GraalVM 25.1.3 or newer. At run time it still gets `-Djava.home`: find out whether gokt, which compiles against no JDK classes, needs that. The file is not in the published jar (KT-86355).

**Our own code** is close to ready (grep over `src/main`): reflection only over the Go tree in `goast/ScopeNames.kt` and `goast/Qualifiers.kt` (replace by a visitor or register the node classes), resources read in `StdlibSources`, `ExtSources`, `Relocate`, `BuildInfo` and `AotCache`, and the parts that start a JVM of their own (`AotCache`, `ServeMain`, `BindSetup` looks for its jar), which a native program does not need or has to do in another way. The backend goes through paths of the compiler that the box tests may not reach: run the tracing agent over our goldens too.
