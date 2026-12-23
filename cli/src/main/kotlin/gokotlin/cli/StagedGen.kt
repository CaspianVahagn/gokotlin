package gokotlin.cli

import gokotlin.driver.PackageTarget
import gokotlin.driver.OutputFiles
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.FileTime

/**
 * P-451 (MQ-020): the tree a compile writes before `gen/` ([gen]) gets it: `.gen-staging-<n>` next to it, a directory of its own for every build (two builds of one
 * project do not meet). Go ignores a directory whose name starts with a dot.
 */
class StagedGen private constructor(private val gen: Path, val dir: Path) {
    /** Where [path], a file or directory of `gen/`, is written by the compile; a path outside `gen/` stays. */
    fun path(path: Path): Path {
        val abs = path.toAbsolutePath().normalize()
        return if (abs.startsWith(gen)) dir.resolve(gen.relativize(abs)) else path
    }

    /** [target] with every package directory moved into the staging tree. */
    fun targets(target: (String) -> PackageTarget): (String) -> PackageTarget = { kotlin ->
        val t = target(kotlin)
        PackageTarget(t.importPath, t.name, path(t.dir))
    }

    /** Brings `gen/` to the [outputs] of the compile, files of the staging tree: the changed ones are written, the others of `gen/` removed. */
    fun publish(outputs: List<Path>) {
        val targets = outputs.map { file ->
            val abs = file.toAbsolutePath().normalize()
            val target = gen.resolve(dir.relativize(abs))
            OutputFiles.copy(abs, target)
            target
        }
        OutputFiles.prune(gen, targets, removeEmptyRoot = true)
    }

    fun delete() {
        dir.toFile().deleteRecursively()
    }

    companion object {
        private const val STALE_MILLIS = 60 * 60 * 1000L

        fun create(gen: Path): StagedGen {
            val abs = gen.toAbsolutePath().normalize()
            val parent = abs.parent
            Files.createDirectories(parent)
            val prefix = ".${abs.fileName}-staging-"
            // the tree of a build that was killed; an hour old, so that it is not the one of a build that runs now
            val now = System.currentTimeMillis()
            Files.list(parent).use { s -> s.filter { it.fileName.toString().startsWith(prefix) && Files.isDirectory(it, LinkOption.NOFOLLOW_LINKS) }.toList() }
                .filter { Files.getLastModifiedTime(it) < FileTime.fromMillis(now - STALE_MILLIS) }
                .forEach { it.toFile().deleteRecursively() }
            return StagedGen(abs, Files.createTempDirectory(parent, prefix))
        }
    }
}
