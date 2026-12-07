# P-102b · Launcher: JDK discovery across SDK managers, interactive choice before any download

| Field | Value |
|---|---|
| Stage / WP | post-POC, part of P-102 |
| Depends on | P-102a |
| Route | scout |
| Spec | ADR-0033 (toolchain cache `~/.gokt`, JDK lookup order), ADR-0040 (plain mode table, `select` helper), docs/release.md "The native launcher", `launcher/src/main/kotlin/{Settings,Toolchain,Doctor}.kt` |

## Goal
`gokt` finds every JDK 25 already on the machine, lets the user pick one (and remembers it), and only downloads Temurin when the user agrees or nothing usable exists.

## Scope
- in:
  - discovery sources, each reporting path, vendor, version (from the JDK's `release` file, not by starting it) and where it came from: `GOKT_JAVA_HOME`, `JAVA_HOME`, `java` on `PATH`; SDKMAN (`$SDKMAN_DIR` or `~/.sdkman/candidates/java/*`); mise (`mise where java`, `~/.local/share/mise/installs/java/*`, project `mise.toml` / `.tool-versions` pin); asdf (`~/.asdf/installs/java/*`); jenv (`~/.jenv/versions`); IntelliJ (`~/.jdks/*`); Gradle toolchains (`~/.gradle/jdks/*`); system locations (`/usr/lib/jvm/*`, `/opt/*jdk*`; macOS `/Library/Java/JavaVirtualMachines/*/Contents/Home`, `/usr/libexec/java_home -V`, Homebrew; Windows `Program Files\{Eclipse Adoptium,Java,Microsoft,Zulu}`); the previously downloaded `~/.gokt/jdk/temurin-25`
  - choice UI (P-102a `select`): JDK 25 candidates first, others shown greyed with the reason (wrong version); options "download Temurin 25 into ~/.gokt" and "enter a path"; the choice is stored in `~/.gokt/config` (new, documented) and reused; `gokt jdk` shows and changes it; a project-local pin (`gokt.yaml` key, or the mise/SDKMAN pin of the project) wins over the global choice
  - non-interactive: no TTY / `CI` / `--yes`: the first JDK 25 in the documented order, else download (unless `--no-download`), today's messages unchanged where `launcherCheck` compares them
  - `gokt doctor` lists all found JDKs and which one is used and why
- out: installing JDKs through the managers themselves (`sdk install`, `mise use`): print the command instead

## Acceptance criteria
- [x] launcher tests with fake directory trees for every source (SDKMAN, mise, asdf, jenv, `~/.jdks`, Gradle, system, macOS layout), version parsing from `release`, ordering, the stored choice, the project pin
- [x] the existing download path tests (local mirror, checksums, no second download) still green; `launcherCheck` green
- [x] docs: docs/release.md launcher section, docs site `start/install.md` (how gokt finds a JDK), `reference/agents.md` (non-interactive flags); republished
- [x] Definition of Done (CLAUDE.md) satisfied

## Spike findings (P-102, ADR-0040 on huh)

- **The JDK choice is a huh select form** (P-102a DSL): `select<Jdk>("Which JDK?") { option(label, jdk) ... }` with JDK 25 candidates first, others listed with the reason in the label (wrong version; huh options cannot be disabled, so they are left out of the options and shown in a `note` above the select), the entries "Download Temurin 25 into ~/.gokt (190 MB)" and "Enter a path" (a following `input` with a validator that checks `release`), then `confirm` before a download. Generic `Select[T]` with a Kotlin class `Jdk` as `T` is exactly what P-108 enables; the Go prototype works.
- **Non-interactive (ADR-0040 section 2):** `--yes` takes the defaults (the first JDK 25 in the documented order, else download unless `--no-download`) and prints `gokt: using JDK 25 at <path> (non-interactive)`; `--plain` / `CI` / `TERM=dumb` / no terminal behave the same; the lines `launcherCheck` compares stay byte-identical. `--yes` does not turn off the spinner on a terminal.
- The file-based sources are plain file reads and `os/exec` calls (`mise where java`, `/usr/libexec/java_home -V`), no new interop; tests use fake directory trees. Discovery itself needs no terminal and may be built before P-102a lands.
- Stored choice `~/.gokt/config` (key=value; later also `theme`).
- Download progress: `progress(total)` of the DSL (a `\r` line, Q462), spinner for the unpack.
- **Depends on P-102a** (and so on P-107, P-108) for the select; discovery, ordering, the pin and the tests do not.

## Completion note
- Date: 2026-12-07
- Summary: JDK discovery and choice in the native launcher. `launcher/src/main/kotlin/Jdks.kt` (sources, `release` parsing, de-duplication by real path, pins, `resolveJdk`), `JdkChoose.kt` (`canAsk`, the huh select via the P-102a DSL, `gokt jdk`), `Config.kt` (`~/.gokt/config`), `Toolchain.kt` (`findJdk` / `ensureJdk` over the resolution), `Doctor.kt` (lists every JDK, `*` marks the one in use), new native command `jdk [--choose | --set <path> | --unset]` in `CommandTable.kt`. Order: GOKT_JAVA_HOME > project pin > stored choice > JAVA_HOME > java on PATH > downloaded JDK > first JDK 25 of a manager / system (only this step asks). Non-interactive: first JDK 25, one `gokt: using JDK 25 at <path> (non-interactive)` line on stderr, nothing stored, download only when nothing exists and downloads are on. The select offers at most 14 JDKs (16-option limit, Q465), older JDKs are named in a note with the reason. Tests: `JdkDiscoveryTest.kt` (16 tests, fake HOME and fake root for system locations, injected `mise` / `java_home`; every source incl. the macOS and Windows layouts, release parsing, order, de-duplication, stored choice, pins, the form via `--plain` line prompts, the 14 cap, `--set`). Docs: `docs/release.md`, `docs/dialect.md`, docs site `start/install.md`, `start/commands.md`, `reference/agents.md`, published.
- Deviations from ticket/spec (+ ADR link): (1) no `gokt.yaml` key for the pin: the JVM CLI rejects unknown keys of `gokt.yaml`, so a key would need a change of the Kotlin CLI, its schema and the Gradle plugin; the project pin is the mise / asdf / SDKMAN one (ticket allows "or"). (2) The ticket's `gokt jdk` is a native command, so the table copy lists it (`native = true`), `CommandTableTest` updated; the JVM table and `testdata/command-table.txt` are unchanged. (3) `JAVA_HOME` and `java` on `PATH` are used without a question (they are an explicit choice of the user's environment); only a JDK that is merely installed under a manager / system asks. (4) The download progress bar of the DSL (`tui.progress`) is not wired into `Http.kt`: the download messages stay byte-identical for `launcherCheck`; the ticket's acceptance does not list it. (5) A pin that names an installed JDK older than 25 is ignored, not an error (a project may pin 21 for its own tools).
- Findings / open questions added to docs/open-questions.md: Q467 (callable reference to a member function, `ArrayList.add(index, e)`, `HashSet`, `==` with a computed left operand and a nullable right one; each worked around with a `// Q467` comment or in tests).
- Verification: `./gradlew :cli:installDist`, `./gradlew launcherSync`, `./gradlew launcherCheck` (OK, stripped 9675015 bytes of 15 MB), `./gradlew check`, `(cd gokt && gofmt -l . && go vet ./...)`; manual pty check with a fake HOME (`gokt jdk --choose`: down arrow + enter stored `jdk=<mise JDK>` in the fake `~/.gokt/config`; `gokt jdk` and `gokt doctor` reuse it and mark it with `*`; `--yes setup` printed the non-interactive line and stored nothing).
