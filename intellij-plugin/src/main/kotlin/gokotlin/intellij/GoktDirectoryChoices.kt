package gokotlin.intellij

import com.intellij.openapi.application.PathManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.RoamingType
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import com.intellij.openapi.util.io.NioFiles
import com.intellij.util.io.DigestUtil
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/**
 * P-683 (ADR-0067): the answers to "Set up gokotlin in <dir>?", by the real path of the directory. `gokt bind` runs `go`, so a yes is a permission of this user on this machine:
 * it is stored in the IDE's configuration directory, never in the project (a repository could bring its own yes along), and not shared by Settings Sync.
 */
@Service(Service.Level.APP)
@State(name = "GoktDirectories", storages = [Storage(value = "gokotlin-directories.xml", roamingType = RoamingType.DISABLED)])
class GoktDirectoryChoices : PersistentStateComponent<GoktDirectoryChoices.State> {
    class State {
        var setUp: MutableList<String> = mutableListOf()
        var refused: MutableList<String> = mutableListOf()
    }

    private val answers = sortedMapOf<String, Boolean>()

    @Synchronized override fun getState(): State = State().also { s -> answers.forEach { (dir, yes) -> (if (yes) s.setUp else s.refused).add(dir) } }

    @Synchronized override fun loadState(state: State) {
        answers.clear()
        state.setUp.forEach { answers[it] = true }
        state.refused.forEach { answers[it] = false } // a directory in both lists (edited by hand) is refused
    }

    /** The answer for the directory with the real path [dir]; null: not asked, or not answered. */
    @Synchronized operator fun get(dir: Path): Boolean? = answers[dir.toString()]

    @Synchronized operator fun set(dir: Path, yes: Boolean) { answers[dir.toString()] = yes }

    /** The directories at or below [base] that the user agreed to. */
    @Synchronized fun setUpBelow(base: Path): List<Path> = answers.filterValues { it }.keys.mapNotNull(::path).filter { it.startsWith(base) }

    private fun path(text: String): Path? = runCatching { Path.of(text) }.getOrNull()

    /** Forgets the directories that are gone: another project may come to the same path, and it has to be asked for. */
    @Synchronized fun prune() { answers.keys.removeIf { dir -> path(dir)?.let { Files.isDirectory(it) } != true } }

    companion object {
        fun getInstance(): GoktDirectoryChoices = service()
    }
}

/**
 * P-683 (ADR-0067, owner decision 1): the work directory of a gokotlin directory without Gradle, below `<IDE system directory>/gokotlin/projects/`: [out] is what `gokt bind --out`
 * writes, `project.txt` next to it names the directory it belongs to.
 */
class GoktWorkDirectory(val root: Path) {
    val out: Path get() = root.resolve("gokt")

    /** A `gokt bind --out` succeeded here once: `sources.txt` is the last file it writes. */
    val isComplete: Boolean get() = Files.isRegularFile(out.resolve("sources.txt"))

    fun create(project: Path) {
        Files.createDirectories(root)
        val owner = root.resolve(OWNER)
        if (!Files.isRegularFile(owner)) Files.writeString(owner, project.toString())
    }

    companion object {
        private const val OWNER = "project.txt"

        fun parent(): Path = PathManager.getSystemDir().resolve("gokotlin").resolve("projects")

        /** The work directory of the gokotlin directory with the real path [dir]: a readable name and a digest of the path. */
        fun of(dir: Path, parent: Path = parent()): GoktWorkDirectory {
            val name = dir.fileName?.toString().orEmpty().filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(40)
            return GoktWorkDirectory(parent.resolve("${name.ifEmpty { "project" }}-${DigestUtil.sha256Hex(dir.toString().toByteArray()).take(16)}"))
        }

        /** Deletes the work directories whose project directory is gone. */
        fun prune(parent: Path = parent()) {
            if (!Files.isDirectory(parent)) return
            for (root in Files.newDirectoryStream(parent).use { it.toList() }) {
                val owner = try { Files.readString(root.resolve(OWNER)) } catch (_: IOException) { continue }
                if (owner.isNotBlank() && runCatching { Path.of(owner) }.getOrNull()?.let { Files.isDirectory(it) } != true) delete(root)
            }
        }

        fun delete(root: Path) { try { NioFiles.deleteRecursively(root) } catch (_: IOException) {} }
    }
}
