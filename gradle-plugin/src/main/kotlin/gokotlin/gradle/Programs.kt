package gokotlin.gradle

import gokotlin.driver.ConfigException
import gokotlin.driver.MainDeclaration
import gokotlin.driver.ProjectConfig
import org.gradle.api.Project
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import java.io.File
import java.io.Serializable

/**
 * The terminal of the build (P-169): `goktRun` and `goktDebug` use it, one task at a time, so that two programs of a build with several gokotlin projects never share stdin and
 * stdout, and two Delve servers never race for one port (the configuration cache runs tasks of different projects in parallel).
 */
abstract class GoktTerminal : BuildService<BuildServiceParameters.None>

/**
 * The `gen/` and `build/gokt` of one project (P-761): every [GoktCommandTask] of the project uses it, one at a time. Without it `goktRun`, a build without the tests, removed
 * the `_test.go` files that `goktTest` was about to run, and the build stayed green.
 */
abstract class GoktProjectOutput : BuildService<BuildServiceParameters.None>

/**
 * The `.kt` file of the gokotlin project in [dir] (a `go.mod` there) that declares `fun main`, relative to [dir]; null for a library or a directory that is no gokotlin project.
 *
 * P-206 (Q553): the text rule [MainDeclaration] (shared with the driver, the native `gokt add` has a copy), which agrees with the parse of `gokt build` on the corpus
 * `tests/main-detection`: a `suspend`, annotated, indented `fun main` makes a program, one in a comment, string or class body does not. Not the CLI: the selection runs
 * for every `goktRun` / `goktDebug` of the build, a JVM (or the worker) per project only to tell a program from a library would cost more than the rule's corner cases.
 */
internal fun programFile(dir: File): String? {
    if (!dir.resolve("go.mod").isFile) return null
    val source = try { ProjectConfig.load(dir.toPath()).source } catch (e: ConfigException) { ProjectConfig.DEFAULT_SOURCE }
    val root = dir.resolve(source)
    if (!root.isDirectory) return null
    return root.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }.sortedBy { it.path }.firstOrNull { MainDeclaration.declaredIn(it.readText()) }?.relativeTo(dir)?.path
}

/**
 * Which `goktRun` / `goktDebug` runs when the task is selected by its name in a build with several gokotlin projects (P-169, P-170). Gradle's rule selects the task of the project
 * where Gradle is invoked and of every project below it; for a program that means several programs at once. So, for a task selected by name (not by its path):
 *
 * - a library (no `fun main`) has nothing to run: the task is skipped with a line, not failed (`./gradlew goktRun` in a workspace runs its apps);
 * - when the project where Gradle is invoked is itself a gokotlin program (a single project that grew projects next to it, P-170), only its program runs: the subprojects' tasks
 *   are skipped with a line that names their path (`./gradlew :app1:goktRun`).
 *
 * A task named by its path (`:app1:goktRun`, the IDE run configurations of `gokt add`) always runs, a library's too (it fails with gokt's "nothing to run"). Computed while the
 * task graph is built from the requested task names and the invocation directory (both part of the configuration-cache key); the sources are read when the task would run.
 */
internal class ProgramSelection(
    private val taskPath: String,
    private val byName: Boolean,
    private val projectDir: File,
    private val invokedIn: File,
) : Serializable {
    /** Whether the task runs; [log] gets the reason when it does not. */
    fun shouldRun(log: (String) -> Unit): Boolean {
        if (!byName) return true
        programFile(projectDir) ?: run {
            log("$taskPath skipped: this project is a library (no fun main), it has nothing to run")
            return false
        }
        if (invokedIn != projectDir && projectDir.toPath().startsWith(invokedIn.toPath()) && programFile(invokedIn) != null) {
            log("$taskPath skipped: Gradle runs in the gokotlin program $invokedIn, so only that program runs; ./gradlew $taskPath runs this one")
            return false
        }
        return true
    }

    companion object {
        private const val serialVersionUID = 1L

        fun of(project: Project, name: String): ProgramSelection {
            val start = project.gradle.startParameter
            val taskPath = if (project.path == ":") ":$name" else "${project.path}:$name"
            val requested = start.taskNames
            val byName = name in requested && taskPath !in requested && taskPath.removePrefix(":") !in requested
            val root = project.rootDir.canonicalFile
            val dir = (start.projectDir ?: start.currentDir).canonicalFile
            // Gradle's default project: the one whose directory is the invocation directory, else the root project
            val isProject = dir.resolve("build.gradle.kts").isFile || dir.resolve("build.gradle").isFile
            val invoked = if (dir.toPath().startsWith(root.toPath()) && isProject) dir else root
            return ProgramSelection(taskPath, byName, project.projectDir.canonicalFile, invoked)
        }
    }
}
