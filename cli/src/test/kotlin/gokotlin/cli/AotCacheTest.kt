package gokotlin.cli

import gokotlin.driver.CompilerJvm
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.TimeUnit

/**
 * P-250: the start-up cache (a JDK 25 AOT cache) never fails a command. The JVM cases run the installed distribution (`cli/build/install/gokt`, a dependency of the test task)
 * with real caches; the training workload is [AotTrainer.VERSION] (a JVM start), so a cache takes a few seconds, not a training build.
 */
class AotCacheTest {
    private val repo = Path.of(System.getProperty("gokt.repoRoot"))
    private val install = repo.resolve("cli/build/install/gokt")
    private val javaExe = AotCache.javaExecutable()

    /** The class path of the start script, in its order. */
    private fun scriptClasspath(home: Path = install): List<Path> {
        val line = Files.readAllLines(install.resolve("bin/gokt-jvm")).first { it.startsWith("CLASSPATH=") }
        return line.removePrefix("CLASSPATH=").split(":").map { home.resolve(it.removePrefix("\$APP_HOME/")) }
    }

    private fun copyLib(to: Path): String {
        Files.createDirectories(to.resolve("lib"))
        val jars = scriptClasspath().map { jar -> to.resolve("lib").resolve(jar.fileName).also { Files.copy(jar, it, java.nio.file.StandardCopyOption.COPY_ATTRIBUTES) } }
        return jars.joinToString(java.io.File.pathSeparator)
    }

    private class Run(val exit: Int, val out: String, val err: String)

    private fun jvm(options: List<String>, classpath: String, vararg args: String, main: String = "gokotlin.cli.MainKt"): Run {
        val p = ProcessBuilder(listOf(javaExe) + options + listOf("-cp", classpath, main) + args).start()
        val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
        val err = p.errorStream.readBytes().toString(Charsets.UTF_8)
        assertTrue(p.waitFor(2, TimeUnit.MINUTES))
        return Run(p.exitValue(), out, err)
    }

    /** What the JVM started with [options] says about its cache ([AotCache.state]). */
    private fun state(options: List<String>, classpath: String): String = jvm(options, classpath, "--state", main = AotTrainer::class.java.name).also { assertEquals(0, it.exit, it.err) }.out.trim()

    private fun train(file: Path, classpath: String, notBefore: Long = 0L): Pair<Int, String> {
        val log = ByteArrayOutputStream()
        val code = AotTrainer.create(file, notBefore, AotTrainer.VERSION, CompilerJvm.ONE_SHOT, PrintStream(log, true), javaExe, classpath)
        return code to log.toString()
    }

    private val versionLine get() = "gokt ${BuildInfo.goVersion} (Kotlin ${BuildInfo.kotlin})\n"

    @Test
    fun `the options of a starter name the cache, and pass it only when it exists`(@TempDir tmp: Path) {
        val dir = CompilerJvm.aotDir(mapOf("GOKT_HOME" to tmp.toString()), "/nohome")
        assertEquals(tmp.resolve("aot").toFile(), dir)
        assertEquals(java.io.File("/home/u/.gokt/aot"), CompilerJvm.aotDir(emptyMap(), "/home/u"))
        // the same key as the native gokt (launcher AotTest)
        assertEquals("5af5b913380b1b1b", CompilerJvm.aotKey("/jdk/bin/java", "/a.jar:/b.jar"))
        val file = CompilerJvm.aotFile(dir, "/jdk/bin/java", "/a.jar:/b.jar")
        assertEquals("gokt-5af5b913380b1b1b.aot", file.name)
        assertEquals(listOf("-Dgokt.aot.cache=$file"), CompilerJvm.aotArgs(file, emptyMap()))
        Files.createDirectories(dir.toPath()); Files.writeString(file.toPath(), "x")
        assertEquals(listOf("-Dgokt.aot.cache=$file", "-XX:AOTCache=$file", "-Xlog:aot*=off,cds*=off", "-Dgokt.aot.used=true"), CompilerJvm.aotArgs(file, emptyMap()))
        assertEquals(emptyList<String>(), CompilerJvm.aotArgs(file, mapOf("GOKT_AOT" to "off")))
        assertEquals("JAVA_TOOL_OPTIONS contains -Xshare", CompilerJvm.aotDisabled(mapOf("JAVA_TOOL_OPTIONS" to "-Xshare:off")))
        assertEquals("JDK_JAVA_OPTIONS contains AOTMode", CompilerJvm.aotDisabled(mapOf("JDK_JAVA_OPTIONS" to "-XX:AOTMode=off")))
        assertNull(CompilerJvm.aotDisabled(mapOf("JAVA_TOOL_OPTIONS" to "-Xmx1g", "GOKT_AOT" to "on")))
        assertEquals("GOKT_JVM_OPTS contains AOTCache", CompilerJvm.aotDisabled(mapOf("GOKT_JVM_OPTS" to "-XX:AOTCache=/mine.aot")))
        // GOKT_JVM_OPTS after gokotlin's options (the last -Xmx wins); the warm-eligible javaexec of the plugin takes the worker's heap
        assertEquals(CompilerJvm.ONE_SHOT + listOf("-Xmx6g"), CompilerJvm.forOneShot("/j", "/a.jar", mapOf("GOKT_AOT" to "off", "GOKT_JVM_OPTS" to " -Xmx6g "), "/h"))
        assertEquals(listOf("-XX:+UseParallelGC", "-Xmx2g", "-XX:MaxMetaspaceSize=512m"), CompilerJvm.forOneShot("/j", "/a.jar", mapOf("GOKT_AOT" to "off"), "/h", heap = "2g"))
        assertEquals(CompilerJvm.ONE_SHOT + CompilerJvm.aotArgs(file, emptyMap()), CompilerJvm.forOneShot("/jdk/bin/java", "/a.jar:/b.jar", mapOf("GOKT_HOME" to tmp.toString()), "/nohome"))
        // the lists of the native gokt (launcher AotTest) and of the start script (StartScriptTest)
        assertEquals(listOf("-XX:+UseParallelGC", "-Xmx1536m", "-XX:MaxMetaspaceSize=512m"), CompilerJvm.ONE_SHOT)
        assertEquals(listOf("-Xmx64m", "-XX:TieredStopAtLevel=1", "-XX:+UseSerialGC"), AotTrainer.SELF_FLAGS)
    }

    @Test
    fun `what the compiler does about its cache after a command`(@TempDir tmp: Path) {
        val file = tmp.resolve("gokt-x.aot")
        val now = System.currentTimeMillis()
        assertEquals(AotCache.State.OFF, AotCache.state { null })
        assertEquals(AotCache.State.MISSING, AotCache.state { if (it == CompilerJvm.AOT_PROPERTY) file.toString() else null })
        val props = mapOf(CompilerJvm.AOT_PROPERTY to file.toString(), CompilerJvm.AOT_USED_PROPERTY to "true")
        assertEquals(AotCache.State.USED, AotCache.state { props[it] ?: if (it == "java.vm.info") "mixed mode, sharing" else null })
        assertEquals(AotCache.State.REFUSED, AotCache.state { props[it] ?: if (it == "java.vm.info") "mixed mode" else null })

        assertEquals(AotCache.Action.NONE, AotCache.decide(AotCache.State.OFF, file, now))
        assertEquals(AotCache.Action.TRAIN, AotCache.decide(AotCache.State.MISSING, file, now))
        Files.writeString(file, "made by another process meanwhile")
        assertEquals(AotCache.Action.NONE, AotCache.decide(AotCache.State.MISSING, file, now))
        assertEquals(AotCache.Action.NONE, AotCache.decide(AotCache.State.USED, file, now))
        assertEquals(AotCache.Action.RENEW, AotCache.decide(AotCache.State.USED, file, now + 2 * AotCache.DAY))
        assertEquals(AotCache.Action.DROP_AND_TRAIN, AotCache.decide(AotCache.State.REFUSED, file, now))
        // a cache refused again within a day of the last refusal is only dropped: no endless training
        Files.writeString(AotCache.marker(file, "refused"), "")
        assertEquals(AotCache.Action.DROP, AotCache.decide(AotCache.State.REFUSED, file, now))
        assertEquals(AotCache.Action.DROP_AND_TRAIN, AotCache.decide(AotCache.State.REFUSED, file, now + 2 * AotCache.DAY))
        assertNull(AotCache.apply(AotCache.Action.DROP, file, emptyMap(), emptyList()))
        assertFalse(Files.exists(file))

        // the options of the training build are the ones of the asking JVM, without the cache, the properties and the agents
        assertEquals(listOf("-XX:+UseParallelGC", "-Xmx1536m", "-XX:MaxMetaspaceSize=512m"), AotCache.trainingFlags(
            listOf("-XX:+UseParallelGC", "-Xmx1536m", "-XX:MaxMetaspaceSize=512m", "-Dgokt.aot.cache=/x", "-XX:AOTCache=/x", "-Xlog:aot*=off,cds*=off", "-Dgokt.aot.used=true",
                "-agentlib:jdwp=transport=dt_socket", "-Dfile.encoding=UTF-8", "-XX:+HeapDumpOnOutOfMemoryError")))
        assertEquals(CompilerJvm.ONE_SHOT, AotCache.trainingFlags(null))
    }

    @Test
    fun `a valid cache is used, a missing or damaged one is refused quietly, the command works either way`(@TempDir tmp: Path) {
        val cp = copyLib(tmp.resolve("toolchain"))
        val file = tmp.resolve("aot/gokt-test.aot")
        val (code, log) = train(file, cp)
        assertEquals(0, code, log)
        assertTrue(Files.size(file) > 1_000_000, "a real cache: ${Files.size(file)} bytes")
        val used = CompilerJvm.ONE_SHOT + CompilerJvm.aotArgs(file.toFile(), emptyMap())
        assertEquals("USED", state(used, cp))
        jvm(used, cp, "--version").let { assertEquals(0, it.exit); assertEquals(versionLine, it.out); assertEquals("", it.err) }

        // the file vanished between the starter's check and the JVM start
        val missing = CompilerJvm.ONE_SHOT + listOf("-Dgokt.aot.cache=${tmp.resolve("none.aot")}", "-XX:AOTCache=${tmp.resolve("none.aot")}", CompilerJvm.AOT_QUIET, "-Dgokt.aot.used=true")
        jvm(missing, cp, "--version").let { assertEquals(0, it.exit); assertEquals(versionLine, it.out, "nothing of the JVM on stdout"); assertEquals("", it.err) }
        assertEquals("REFUSED", state(missing, cp))
        // a damaged file (cut short)
        val damaged = tmp.resolve("aot/gokt-damaged.aot")
        Files.write(damaged, Files.readAllBytes(file).copyOf(100_000))
        val withDamaged = CompilerJvm.ONE_SHOT + CompilerJvm.aotArgs(damaged.toFile(), emptyMap())
        jvm(withDamaged, cp, "--version").let { assertEquals(0, it.exit); assertEquals(versionLine, it.out); assertEquals("", it.err) }
        assertEquals("REFUSED", state(withDamaged, cp))
        // without the cache: MISSING
        assertEquals("MISSING", state(CompilerJvm.ONE_SHOT + listOf("-Dgokt.aot.cache=${tmp.resolve("none.aot")}"), cp))
    }

    @Test
    fun `a toolchain update makes the JVM refuse the cache, and the compiler drops it and creates it again`(@TempDir tmp: Path) {
        val cp = copyLib(tmp.resolve("toolchain"))
        val file = tmp.resolve("aot/gokt-test.aot")
        assertEquals(0, train(file, cp).first)
        // a new jar of the same name (a toolchain update in place, `./gradlew :cli:installDist`): the JVM checks size and time of every jar of the class path
        val jar = tmp.resolve("toolchain/lib").resolve(scriptClasspath().first().fileName)
        Files.setLastModifiedTime(jar, java.nio.file.attribute.FileTime.fromMillis(Files.getLastModifiedTime(jar).toMillis() + 60_000))
        val options = CompilerJvm.ONE_SHOT + CompilerJvm.aotArgs(file.toFile(), emptyMap())
        jvm(options, cp, "--version").let { assertEquals(0, it.exit); assertEquals(versionLine, it.out); assertEquals("", it.err) }
        assertEquals("REFUSED", state(options, cp))

        val action = AotCache.decide(AotCache.State.REFUSED, file, System.currentTimeMillis())
        assertEquals(AotCache.Action.DROP_AND_TRAIN, action)
        // the trainer runs with the test JVM's class path; the toolchain under test is the copy: start it the way afterCommand does, with the copy's class path
        assertTrue(Files.deleteIfExists(file))
        val p = ProcessBuilder(listOf(javaExe) + AotTrainer.SELF_FLAGS + listOf("-cp", cp, AotTrainer::class.java.name, file.toString(), System.currentTimeMillis().toString(), AotTrainer.VERSION) + CompilerJvm.ONE_SHOT)
            .redirectErrorStream(true).start()
        val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
        assertTrue(p.waitFor(2, TimeUnit.MINUTES)); assertEquals(0, p.exitValue(), out)
        assertEquals("USED", state(CompilerJvm.ONE_SHOT + CompilerJvm.aotArgs(file.toFile(), emptyMap()), cp), out)
    }

    @Test
    fun `the background training puts a cache in place, detached from the command`(@TempDir tmp: Path) {
        val cp = copyLib(tmp.resolve("toolchain"))
        val file = tmp.resolve("aot/gokt-bg.aot")
        val process = AotCache.startTraining(file, System.getenv(), CompilerJvm.ONE_SHOT, AotTrainer.VERSION, javaExe, cp)
        assertNotNull(process)
        assertTrue(process!!.waitFor(2, TimeUnit.MINUTES))
        val log = Files.readString(file.resolveSibling("gokt-bg.aot.log"))
        assertEquals(0, process.exitValue(), log)
        assertTrue(log.contains("start-up cache $file created"), log)
        assertEquals("USED", state(CompilerJvm.ONE_SHOT + CompilerJvm.aotArgs(file.toFile(), emptyMap()), cp))
    }

    @Test
    fun `the training does not depend on the working directory of the command, which may be gone by then`(@TempDir tmp: Path) {
        // the JVM assembles the cache in a child process at exit; in a deleted working directory that child cannot start
        val cp = copyLib(tmp.resolve("toolchain"))
        val file = tmp.resolve("aot/gokt-cwd.aot")
        val project = Files.createDirectories(tmp.resolve("project"))
        val p = ProcessBuilder(listOf(javaExe) + AotTrainer.SELF_FLAGS + listOf("-cp", cp, AotTrainer::class.java.name, file.toString(), "0", AotTrainer.VERSION) + CompilerJvm.ONE_SHOT)
            .directory(project.toFile()).redirectErrorStream(true).start()
        val lock = file.resolveSibling("gokt-cwd.aot.lock")
        val until = System.nanoTime() + TimeUnit.MINUTES.toNanos(1)
        while (!Files.exists(lock) && System.nanoTime() < until) Thread.sleep(10)
        Files.delete(project) // the build that asked for the cache is over and its directory removed
        val out = p.inputStream.bufferedReader().readText()
        assertTrue(p.waitFor(2, TimeUnit.MINUTES))
        assertEquals(0, p.exitValue(), out)
        assertTrue(out.contains("start-up cache $file created"), out)
        assertEquals("USED", state(CompilerJvm.ONE_SHOT + CompilerJvm.aotArgs(file.toFile(), emptyMap()), cp))
    }

    @Test
    fun `a training that fails leaves no cache and is not tried again for a day`(@TempDir tmp: Path) {
        // the test JVM's class path holds directories: JDK 25 refuses to dump a cache for it ("Cannot have non-empty directory in paths")
        val file = tmp.resolve("aot/gokt-dirs.aot")
        val process = AotCache.startTraining(file, System.getenv(), CompilerJvm.ONE_SHOT, AotTrainer.VERSION)
        assertNotNull(process)
        assertTrue(process!!.waitFor(2, TimeUnit.MINUTES))
        val log = Files.readString(file.resolveSibling("gokt-dirs.aot.log"))
        assertEquals(1, process.exitValue(), log)
        assertFalse(Files.exists(file), log)
        assertTrue(Files.isRegularFile(AotCache.marker(file, "failed")), log)
        assertEquals(listOf("gokt-dirs.aot.failed", "gokt-dirs.aot.lock", "gokt-dirs.aot.log"), Files.list(file.parent).use { s -> s.map { it.fileName.toString() }.toList() }.sorted(), "no temporary files")
        assertNull(AotCache.startTraining(file, System.getenv(), CompilerJvm.ONE_SHOT, AotTrainer.VERSION), "no second try within a day")
    }

    @Test
    fun `two creators of the same cache at once leave one valid file and no temporary ones`(@TempDir tmp: Path) {
        val cp = copyLib(tmp.resolve("toolchain"))
        val file = tmp.resolve("aot/gokt-twice.aot")
        val since = System.currentTimeMillis()
        val trainers = (1..2).map {
            ProcessBuilder(listOf(javaExe) + AotTrainer.SELF_FLAGS + listOf("-cp", cp, AotTrainer::class.java.name, file.toString(), since.toString(), AotTrainer.VERSION) + CompilerJvm.ONE_SHOT)
                .redirectErrorStream(true).start()
        }
        val logs = trainers.map { p -> p.inputStream.readBytes().toString(Charsets.UTF_8).also { assertTrue(p.waitFor(2, TimeUnit.MINUTES)); assertEquals(0, p.exitValue(), it) } }
        assertEquals(1, logs.count { it.contains("created") }, logs.toString())
        assertEquals("USED", state(CompilerJvm.ONE_SHOT + CompilerJvm.aotArgs(file.toFile(), emptyMap()), cp))
        val left = Files.list(file.parent).use { s -> s.map { it.fileName.toString() }.toList() }.sorted()
        assertEquals(listOf("gokt-twice.aot", "gokt-twice.aot.lock"), left)
    }

    @Test
    fun `a read-only cache directory - an existing cache is used, a missing one is not created, the command works`(@TempDir tmp: Path) {
        assumeFalse(System.getProperty("os.name").lowercase().startsWith("windows"), "POSIX permissions")
        val cp = copyLib(tmp.resolve("toolchain"))
        val dir = tmp.resolve("aot")
        val file = dir.resolve("gokt-ro.aot")
        assertEquals(0, train(file, cp).first)
        Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("r-xr-xr-x"))
        try {
            assumeFalse(Files.isWritable(dir), "running as root: the directory stays writable")
            val used = CompilerJvm.ONE_SHOT + CompilerJvm.aotArgs(file.toFile(), emptyMap())
            assertEquals("USED", state(used, cp))
            val other = dir.resolve("gokt-other.aot")
            assertNull(AotCache.startTraining(other, emptyMap(), CompilerJvm.ONE_SHOT, AotTrainer.VERSION), "nothing is started for a directory that cannot be written")
            val (code, log) = train(other, cp)
            assertEquals(1, code, log)
            assertTrue(log.contains("cannot be written"), log)
            jvm(CompilerJvm.ONE_SHOT + CompilerJvm.aotArgs(other.toFile(), emptyMap()), cp, "--version").let { assertEquals(0, it.exit); assertEquals(versionLine, it.out) }
            assertFalse(Files.exists(other))
        } finally {
            Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwxr-xr-x"))
        }
    }

    @Test
    fun `caches of other toolchains unused for 30 days are pruned, with their files`(@TempDir tmp: Path) {
        val now = System.currentTimeMillis()
        fun file(name: String, ageDays: Long): Path = tmp.resolve(name).also { Files.writeString(it, name); Files.setLastModifiedTime(it, java.nio.file.attribute.FileTime.fromMillis(now - ageDays * AotCache.DAY)) }
        val keep = file("gokt-keep.aot", 40)
        file("gokt-old.aot", 31); file("gokt-old.aot.log", 31); file("gokt-old.aot.lock", 31)
        file("gokt-recent.aot", 29)
        file("gokt-recent.aot.123.tmp", 2)
        file("other.txt", 400)
        AotTrainer.prune(tmp, keep, now)
        assertEquals(listOf("gokt-keep.aot", "gokt-recent.aot", "other.txt"), Files.list(tmp).use { s -> s.map { it.fileName.toString() }.toList() }.sorted())
    }
}
