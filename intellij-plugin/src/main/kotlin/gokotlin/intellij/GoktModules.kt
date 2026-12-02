package gokotlin.intellij

import com.intellij.openapi.module.ModuleUtilCore
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile

/**
 * Which `.kt` files belong to a gokotlin module (S8-09; the one place, used by the breakpoint type, the run producer and the gutter icons).
 *
 * No S8-06 Gradle-plugin model exists yet, so the detection follows ADR-0010 and spec 07:
 *  1. a gokotlin project is a directory with a `go.mod` and sources below `src/main/kotlin` ([projectDir]);
 *  2. the golden/debug cases of the repository (`tests/golden/<case>/`, `tests/debug/<case>/`) have no `go.mod`; they are the Gradle modules `:ide-*` ([isIdeModule]).
 * The Kotlin compiler arguments of the module (`-Xstdlib-compilation`, `-no-jdk`) are not consulted: the Kotlin plugin offers no stable API to read them.
 */
object GoktModules {
    const val SOURCE_ROOT = "src/main/kotlin"

    /** The project directory (the one with `go.mod`) whose `src/main/kotlin` contains [file]; null for anything else. */
    fun projectDir(file: VirtualFile): VirtualFile? {
        if (file.extension != "kt") return null
        var dir = file.parent
        while (dir != null) {
            if (dir.findChild("go.mod")?.isDirectory == false) {
                val sources = dir.findFileByRelativePath(SOURCE_ROOT)
                if (sources != null && VfsUtilCore.isAncestor(sources, file, true)) return dir
            }
            dir = dir.parent
        }
        return null
    }

    /** The IDE-analysis modules of ADR-0010: a Gradle module named `ide-...` (IntelliJ names them `<root>.ide-e2e-io_writer`, plus `.main` for the source set). */
    fun isIdeModule(project: Project, file: VirtualFile): Boolean {
        val module = ModuleUtilCore.findModuleForFile(file, project) ?: return false
        return module.name.split('.').any { it.startsWith("ide-") }
    }

    fun isGoktFile(project: Project, file: VirtualFile): Boolean = file.extension == "kt" && (projectDir(file) != null || isIdeModule(project, file))
}
