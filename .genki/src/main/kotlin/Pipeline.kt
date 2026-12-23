import genki.dsl.*

// Releases gokotlin: the steps 3 to 7 of docs/release.md, each stage in a container of its own that is removed when the stage ends.
// It also runs the gate of step 1 on the release commit, except the sample projects, which are repositories of their own.
// Run it on master when CHANGELOG.md has the section of the version (step 3a). A gate without a release is a run with dryRun=true.
// Everything up to `approve` stays in the run's workspace; the stages after it publish. Pushed tags are never moved or reused.

const val GO_IMAGE = "golang:1.27.2-bookworm"
const val GH_IMAGE = "gokotlin-gh-release:local"
const val REMOTE = "https://github.com/CaspianVahagn/gokotlin.git"

// Tool and dependency caches, below the ignored build/ of the workspace: shared by the stages of one run, gone with it.
const val CACHE = "/workspace/build/genki-cache"

// The JDK of mise.toml, as in the Woodpecker gate; in front of every command that needs Gradle or Java.
const val TOOLCHAIN = "set -e; . ./.woodpecker/toolchain.sh; "
const val GRADLE = "mise exec -- ./gradlew --console=plain "

fun StageScope.version(): String = param("version").removePrefix("v")

fun StageScope.publishing(): Boolean = param("dryRun") != "true"

// A fresh Go container on the workspace. The stage runs as root in a checkout of another user: git needs safe.directory.
fun StageScope.goContainer(block: DockerScope.() -> Unit) {
    docker(GO_IMAGE) {
        env("V", version())
        env("REMOTE", REMOTE)
        env("HOME", CACHE + "/home")
        env("GOPATH", CACHE + "/go")
        env("GRADLE_USER_HOME", CACHE + "/gradle")
        env("GIT_CONFIG_COUNT", "1")
        env("GIT_CONFIG_KEY_0", "safe.directory")
        env("GIT_CONFIG_VALUE_0", "*")
        block()
    }
}

// The same container with the GitHub token: git asks the inline helper, so the token is in no url, command line or file of the workspace.
fun StageScope.gitContainer(block: DockerScope.() -> Unit) {
    val token = secret("GITHUB_TOKEN")
    docker(GO_IMAGE) {
        env("V", version())
        env("REMOTE", REMOTE)
        env("GH_TOKEN", token)
        env("GIT_TERMINAL_PROMPT", "0")
        env("GIT_CONFIG_COUNT", "2")
        env("GIT_CONFIG_KEY_0", "safe.directory")
        env("GIT_CONFIG_VALUE_0", "*")
        env("GIT_CONFIG_KEY_1", "credential.https://github.com.helper")
        env("GIT_CONFIG_VALUE_1", "!f() { echo username=x-access-token; echo \"password=\$GH_TOKEN\"; }; f")
        block()
    }
}

// A gate command on the release commit. Not as root: a test needs the Go module cache to be read-only, and nothing is read-only for root.
// A debug case without dlv, or an e2e project without its modules, is a failure and not a silent skip (docs/ci.md).
fun StageScope.gate(prepare: List<String>, vararg commands: String) {
    onlyIf { param("skipTests") != "true" }
    goContainer {
        env("GOKT_STRICT_SKIP", "1")
        for (p in prepare) sh(p)
        sh("useradd -o -u 1000 -M runner && chown -R 1000:1000 /workspace")
        for (c in commands) sh("exec setpriv --reuid 1000 --regid 1000 --clear-groups sh -c '" + TOOLCHAIN + c + "'")
    }
}

// GOWORK=off: the go.work of the root does not list these projects, and go mod download would fetch the modules of the workspace instead.
// go list -m all: gokt lists the whole module graph offline, and go mod download leaves out the go.mod files of the indirect part.
const val E2E_MODULES = "for d in tests/e2e/*/ tests/interop/*/; do if [ -f \"\$d/go.mod\" ]; then (cd \"\$d\" && export GOWORK=off && go mod download && go list -m all > /dev/null) || exit 1; fi; done"

fun main() = pipeline("gokotlin-release") {
    param("version")
    param("dryRun", default = "false", choices = listOf("false", "true"))
    param("skipTests", default = "false", choices = listOf("false", "true"))

    stage("preflight") {
        goContainer {
            if (publishing() && param("skipTests") == "true") sh("echo 'skipTests is only for a dry run: a release runs the gate' >&2; exit 1")
            sh("printf '%s' \"\$V\" | grep -Eqx '[0-9]+\\.[0-9]+\\.[0-9]+(-[0-9A-Za-z.]+)?' || { echo \"version '\$V' is not X.Y.Z[-pre]\" >&2; exit 1; }")
            // A failed ls-remote fails the step: it must not look like "no such tag".
            sh(
                "refs=\$(git ls-remote \"\$REMOTE\") || exit 1\n" +
                    "for t in \"\$V\" \"v\$V\" \"rt/v\$V\" \"bind/v\$V\" \"gokt/v\$V\"; do\n" +
                    "  if printf '%s\\n' \"\$refs\" | cut -f2 | grep -Fqx \"refs/tags/\$t\"; then echo \"tag \$t exists already, never reuse a tag\" >&2; exit 1; fi\n" +
                    "done\n" +
                    "master=\$(printf '%s\\n' \"\$refs\" | awk '\$2 == \"refs/heads/master\" { print \$1 }')\n" +
                    "[ \"\$master\" = \"\$(git rev-parse HEAD)\" ] || { echo \"this checkout is not the head of master (\$master)\" >&2; exit 1; }",
            )
            if (publishing()) {
                sh("scripts/github-release.sh \"\$V\" --print-notes")
            } else {
                sh("scripts/github-release.sh \"\$V\" --print-notes || printf '\\n## v%s (dry run)\\n\\n- dry run\\n' \"\$V\" >> CHANGELOG.md")
            }
        }
        // Proves the token and its write access now, not after an hour of tests.
        if (publishing()) gitContainer { sh("git push --dry-run \"\$REMOTE\" HEAD:refs/heads/master") }
    }

    stage("version") {
        goContainer {
            sh("sed -i \"s/^gokt.version=.*/gokt.version=\$V/\" gradle.properties && sed -i \"s/^pluginVersion=.*/pluginVersion=\$V/\" intellij-plugin/gradle.properties")
            sh(TOOLCHAIN + GRADLE + "launcherSync :cli:installDist")
            sh(TOOLCHAIN + "cd tests/interop/consumer_lib && mise exec -- ../../../cli/build/install/gokt/bin/gokt-jvm export --out ../consumer/lib")
            // the library requires the new rt: without this the go command corrects the file after the release commit
            sh("cd tests/interop/consumer && GOWORK=off go mod edit -require=github.com/CaspianVahagn/gokotlin/rt@v\$V")
        }
    }

    stage("intellij-plugin") {
        goContainer {
            // the editor tests load AWT, whose X11 client libraries the image does not have (no display is needed)
            if (param("skipTests") != "true") {
                sh("apt-get update -qq && apt-get install -y -qq --no-install-recommends fontconfig libx11-6 libxext6 libxi6 libxrender1 libxtst6 > /dev/null")
            }
            val test = if (param("skipTests") == "true") "" else "test "
            sh(TOOLCHAIN + GRADLE + "-p intellij-plugin clean " + test + "buildPlugin")
            // github-release.sh uploads every zip it finds there
            sh("[ \"\$(ls intellij-plugin/build/distributions/*.zip)\" = \"intellij-plugin/build/distributions/gokotlin-intellij-plugin-\$V.zip\" ]")
        }
    }

    stage("commit") {
        goContainer {
            // the identity of the commit being released
            sh(
                "git add -A && git status --short && if git diff --cached --quiet; then echo \"nothing to commit\"; else " +
                    "git -c user.name=\"\$(git log -1 --format=%an)\" -c user.email=\"\$(git log -1 --format=%ae)\" commit -q -m \"Version \$V\"; fi && git log -1 --stat --format='%h %s'",
            )
        }
    }

    // The gate runs on the release commit, so nothing that a test writes gets into it.
    stage("check") {
        gate(listOf("go install github.com/go-delve/delve/cmd/dlv@v1.27.2", E2E_MODULES), GRADLE + "check")
    }

    stage("go-modules") {
        gate(
            emptyList(),
            "test -z \"\$(gofmt -l rt bind)\"",
            "cd rt && go vet ./... && go test -race ./...",
            "cd bind && go vet ./... && go test -race ./...",
        )
    }

    // `check` does not include these three.
    stage("e2e") {
        gate(listOf(E2E_MODULES), GRADLE + "e2eTest")
    }

    stage("gradle-plugin") {
        // the golang image sets GOTOOLCHAIN=local; a test sets the same value and expects a change
        gate(emptyList(), "unset GOTOOLCHAIN; " + GRADLE + "-p gradle-plugin check")
    }

    stage("release-dry-run") {
        gate(emptyList(), GRADLE + "releaseDryRun")
    }

    // The files of the release are built from this tree: a test must not have changed it.
    stage("unchanged") {
        goContainer { sh("git status --short && git diff --exit-code --stat HEAD") }
    }

    // Built from the release commit before anything is public.
    stage("assets") {
        goContainer { sh(TOOLCHAIN + "mise exec -- scripts/github-release.sh \"\$V\" --dry-run") }
        // The one step on the host: gh comes from the repository's own pinned image, and genki cannot build an image in a container.
        sh("docker build -q -t " + GH_IMAGE + " scripts/docker/gh-release")
        docker(GH_IMAGE) {
            env("V", version())
            sh("gh --version && cd \"build/release/\$V\" && sha256sum -c SHA256SUMS")
        }
    }

    stage("approve") {
        onlyIf { publishing() }
        input("Publish gokotlin " + version() + "? This pushes master and the tags, which cannot be taken back.")
    }

    stage("push-master") {
        onlyIf { publishing() }
        gitContainer { sh("git push \"\$REMOTE\" HEAD:refs/heads/master") }
    }

    // rt and bind first: gokt requires rt at the same version.
    stage("go-tags") {
        onlyIf { publishing() }
        gitContainer {
            sh("git tag \"rt/v\$V\" && git tag \"bind/v\$V\" && git push \"\$REMOTE\" \"refs/tags/rt/v\$V\" \"refs/tags/bind/v\$V\"")
            sh("git tag \"gokt/v\$V\" && git push \"\$REMOTE\" \"refs/tags/gokt/v\$V\"")
        }
    }

    // Without `v` (ADR-0037): JitPack builds from it and the GitHub release is made on it.
    stage("release-tag") {
        onlyIf { publishing() }
        gitContainer {
            sh("git -c user.name=\"\$(git log -1 --format=%an)\" -c user.email=\"\$(git log -1 --format=%ae)\" tag -a \"\$V\" -m \"gokotlin \$V\" && git push \"\$REMOTE\" \"refs/tags/\$V\"")
        }
    }

    parallel {
        stage("jitpack") {
            onlyIf { publishing() }
            goContainer { sh("scripts/jitpack-prewarm.sh \"\$V\"") }
        }
        // A slow Go proxy is a warning: the release goes on.
        stage("goproxy") {
            onlyIf { publishing() }
            goContainer { sh("scripts/goproxy-prewarm.sh \"v\$V\" || echo \"WARNING: the Go proxy did not confirm v\$V, run scripts/goproxy-prewarm.sh v\$V later\" >&2") }
        }
    }

    stage("github-release") {
        onlyIf { publishing() }
        val token = secret("GITHUB_TOKEN")
        docker(GH_IMAGE) {
            env("V", version())
            env("GH_TOKEN", token)
            sh("bash scripts/github-release.sh \"\$V\" --upload-only")
        }
    }

    post {
        // The containers write as root and the Go module cache is read-only: hand the workspace back, so that the Sentinel can delete it.
        always { docker(GO_IMAGE) { sh("chown -R \"\$(stat -c %u:%g gradlew)\" /workspace && chmod -R u+rwX /workspace") } }
        failure { sh("echo 'Failed. When tags were pushed already, finish by hand with docs/release.md steps 5 to 7; a new run refuses an existing tag.'") }
    }
}
