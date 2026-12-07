# P-102b · Launcher: JDK discovery across SDK managers, interactive choice before any download

| Field | Value |
|---|---|
| Stage / WP | post-POC, part of P-102 |
| Depends on | P-102a |
| Route | scout |
| Spec | ADR-0033 (toolchain cache `~/.gokt`, JDK lookup order), docs/release.md "The native launcher", `launcher/src/main/kotlin/{Settings,Toolchain,Doctor}.kt` |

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
- [ ] launcher tests with fake directory trees for every source (SDKMAN, mise, asdf, jenv, `~/.jdks`, Gradle, system, macOS layout), version parsing from `release`, ordering, the stored choice, the project pin
- [ ] the existing download path tests (local mirror, checksums, no second download) still green; `launcherCheck` green
- [ ] docs: docs/release.md launcher section, docs site `start/install.md` (how gokt finds a JDK), `reference/agents.md` (non-interactive flags); republished
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
