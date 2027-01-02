import genki.dsl.*
import go.os.getgid
import go.os.getuid

// Releases gokotlin: the steps 3 to 7 of docs/release.md, each stage in a container of its own that is removed when the stage ends.
// It also runs the gate of step 1 on the release commit, except the sample projects, which are repositories of their own.
// Run it on master when CHANGELOG.md has the section of the version (step 3a). A gate without a release is a run with dryRun=true.
// Everything up to `approve` stays in the run's workspace; the stages after it publish. Pushed tags are never moved or reused.
// Containers.kt has the containers, Release.kt the checks and edits, Versions.kt the order of versions and the next one. A step is a command with its arguments, not a shell script.

fun main() = pipeline("gokotlin-release") {
    requiredParam("version", description = "Version to release, X.Y.Z or X.Y.Z-pre", pattern = VERSION_PATTERN) {
        suggest { nextRelease(latestRelease(gitTags()), workspace.readText("CHANGELOG.md")) }
        validate { v -> versionProblem(v, latestRelease(gitTags())) }
    }
    optionalParam("dryRun", default = "false", description = "Only the gate and the release files, nothing is published", choices = listOf("false", "true"))
    optionalParam("skipTests", default = "false", description = "Skip the gate, only with dryRun=true", choices = listOf("false", "true"))
    // An admin may start a run with a one-time token that answers `approve`.
    allowApproveTokens()

    stage("preflight") {
        checkVersion()
        checkReleaseNotes()
        goContainer {
            checkRemote(version())
            exec("scripts/github-release.sh", version(), "--print-notes")
        }
        // Proves the token and its write access now, not after an hour of tests.
        if (publishing()) pushContainer { exec("git", "push", "--dry-run", REMOTE, "HEAD:refs/heads/master") }
    }

    stage("version") {
        setProperty("gradle.properties", "gokt.version", version())
        setProperty("intellij-plugin/gradle.properties", "pluginVersion", version())
        jdkContainer {
            gradle("launcherSync", ":cli:installDist")
            mise("../../../cli/build/install/gokt/bin/gokt-jvm", "export", "--out", "../consumer/lib", dir = "tests/interop/consumer_lib")
            // the library requires the new rt: without this the go command corrects the file after the release commit
            exec("go", "mod", "edit", "-require=$MODULE/rt@${goVersion()}", "tests/interop/consumer/go.mod")
            // every test from here on runs the compiler built here
            checkCompiler(goVersion())
        }
    }

    stage("intellij-plugin") {
        jdkContainer {
            if (testing()) {
                // the editor tests load AWT, whose X11 client libraries the image does not have (no display is needed)
                exec("apt-get", "update", "-qq")
                exec("apt-get", "install", "-y", "-qq", "--no-install-recommends", "fontconfig", "libx11-6", "libxext6", "libxi6", "libxrender1", "libxtst6")
                gradle("-p", "intellij-plugin", "clean", "test", "buildPlugin")
            } else {
                gradle("-p", "intellij-plugin", "clean", "buildPlugin")
            }
        }
        // github-release.sh uploads every zip it finds there
        val zip = "intellij-plugin/build/distributions/gokt-intellij-plugin-${version()}.zip"
        val found = workspace.glob("intellij-plugin/build/distributions/*.zip")
        if (found != listOf(zip)) error("expected only $zip, found $found")
    }

    stage("commit") {
        goContainer {
            exec("git", "add", "-A")
            val changed = execOutput("git", "diff", "--cached", "--name-only")
            if (changed != "") exec("git", "commit", "-q", "-m", "Version ${version()}", env = releaseIdentity())
            exec("git", "log", "-1", "--stat", "--format=%h %s")
        }
    }

    // The gate runs on the release commit, so nothing that a test writes gets into it.
    stage("check") {
        onlyIf { testing() }
        downloadTestModules()
        goContainer { exec("go", "install", "github.com/go-delve/delve/cmd/dlv@v1.27.2") }
        gate { gradle("check") }
    }

    stage("go-modules") {
        onlyIf { testing() }
        gate {
            exec("gofmt", "-d", "rt", "bind")
            for (module in listOf("rt", "bind")) {
                exec("go", "vet", "./...", dir = module)
                exec("go", "test", "-race", "./...", dir = module)
            }
        }
    }

    // `check` does not include these three.
    stage("e2e") {
        onlyIf { testing() }
        downloadTestModules()
        gate { gradle("e2eTest") }
    }

    stage("gradle-plugin") {
        onlyIf { testing() }
        // the golang image sets GOTOOLCHAIN=local; a test sets the same value and expects a change
        gate(mapOf("GOTOOLCHAIN" to "auto")) { gradle("-p", "gradle-plugin", "check") }
    }

    stage("release-dry-run") {
        onlyIf { testing() }
        gate { gradle("releaseDryRun") }
    }

    // The files of the release are built from this tree: a test must not have changed it.
    stage("unchanged") {
        goContainer {
            exec("git", "status", "--short")
            exec("git", "diff", "--exit-code", "--stat", "HEAD")
        }
        warnOfPublishedModules()
    }

    // Built from the release commit before anything is public.
    stage("assets") {
        jdkContainer { mise("scripts/github-release.sh", version(), "--dry-run") }
        // gh comes from the repository's own pinned image
        dockerBuild(GH_IMAGE, "scripts/docker/gh-release")
        docker(GH_IMAGE) {
            exec("gh", "--version")
            exec("sha256sum", "-c", "SHA256SUMS", dir = "build/release/" + version())
        }
    }

    publish("approve") {
        input("Publish gokotlin ${version()}? This pushes master and the tags, which cannot be taken back.")
    }

    publish("push-master") {
        pushContainer { exec("git", "push", REMOTE, "HEAD:refs/heads/master") }
    }

    // rt and bind first: gokt requires rt at the same version.
    publish("go-tags") {
        pushContainer {
            for (modules in listOf(listOf("rt", "bind"), listOf("gokt"))) {
                val tags = modules.map { "$it/${goVersion()}" }
                for (tag in tags) exec("git", "tag", tag)
                exec(listOf("git", "push", REMOTE) + tags.map { "refs/tags/$it" })
            }
        }
    }

    // Without `v` (ADR-0037): JitPack builds from it and the GitHub release is made on it.
    publish("release-tag") {
        pushContainer {
            exec("git", "tag", "-a", version(), "-m", "gokotlin ${version()}", env = releaseIdentity())
            exec("git", "push", REMOTE, "refs/tags/" + version())
        }
    }

    parallel {
        publish("jitpack") {
            goContainer { exec("scripts/jitpack-prewarm.sh", version()) }
        }
        // Optional: it never fails and does not wait.
        publish("goproxy") { requestGoModules() }
    }

    publish("github-release") {
        val token = secret("GITHUB_TOKEN")
        docker(GH_IMAGE) {
            env("GH_TOKEN", token)
            exec("bash", "scripts/github-release.sh", version(), "--upload-only")
        }
    }

    post {
        // The containers write as root and the Go module cache is read-only: hand the workspace back, so that the Sentinel can delete it.
        always {
            docker(GO_IMAGE) {
                exec("chown", "-R", "${getuid()}:${getgid()}", "/workspace")
                exec("chmod", "-R", "u+rwX", "/workspace")
            }
        }
        failure { warn("the run failed. When tags were pushed already, finish by hand with docs/release.md steps 5 to 7; a new run refuses an existing tag.") }
    }
}
