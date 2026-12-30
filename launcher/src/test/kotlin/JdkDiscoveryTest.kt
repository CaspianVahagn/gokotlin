import go.os.ModePerm
import go.os.mkdirAll
import go.os.symlink
import go.path.filepath.join
import go.strings.Builder
import go.strings.newReader
import gokotlin.tui.Stream
import gokotlin.tui.Tui
import gokotlin.tui.UiFlags
import gokotlin.tui.uiMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** P-102b: the sources of the JDK discovery on fake directory trees, the order, the stored choice, the project pin and the choice form. */
class JdkDiscoveryTest : TempDirTest() {
    /** Makes a fake JDK at [home] (any directory: `release` and an empty `bin/java`). */
    private fun fakeJdkAt(home: String, version: String, vendor: String = "Eclipse Adoptium"): String {
        mkdirAll(join(home, "bin"), ModePerm)
        writeText(join(home, "bin", javaExecutable()), "#!/bin/sh\n")
        writeText(join(home, "release"), "IMPLEMENTOR=\"$vendor\"\nJAVA_VERSION=\"$version\"\n")
        return home
    }

    private fun env(userHome: String, vars: Map<String, String> = emptyMap(), goos: String = "linux", root: String = "", cwd: String = userHome, run: (String, List<String>) -> String? = { _, _ -> null }): JdkEnv =
        JdkEnv(userHome, vars, goos, root, cwd, run)

    private fun settings(home: String): Settings = Settings(home, true, null, null, null, null)

    private fun sources(list: List<JdkInfo>): List<String> = list.map { it.source + ":" + it.version }

    @Test
    fun `the version and vendor come from the release file`() {
        val j = readJdk(fakeJdkAt(tempDir(), "25.0.1", "Azul Systems, Inc."), "x")!!
        assertEquals(25, j.major)
        assertEquals("25.0.1", j.version)
        assertEquals("Azul Systems, Inc.", j.vendor)
        assertEquals(8, parseMajor("1.8.0_292"))
        assertEquals(26, parseMajor("26-ea"))
        assertEquals(25, parseMajor("25"))
        assertEquals(0, parseMajor("x"))
        assertNull(readJdk(tempDir(), "x"), "no bin/java")
        assertTrue(newerVersion("25.0.10", "25.0.9"))
        assertTrue(newerVersion("25.0.1+9", "25.0.1"))
        assertFalse(newerVersion("21.0.1", "25"))
    }

    @Test
    fun `every manager and system source is found, newest first, in the documented order`() {
        val h = tempDir()
        val root = tempDir()
        fakeJdkAt(join(h, ".sdkman", "candidates", "java", "25.0.1-tem"), "25.0.1")
        fakeJdkAt(join(h, ".sdkman", "candidates", "java", "25.0.2-tem"), "25.0.2")
        fakeJdkAt(join(h, ".local", "share", "mise", "installs", "java", "temurin-25.0.0"), "25.0.0")
        fakeJdkAt(join(h, ".asdf", "installs", "java", "zulu-25.0.3"), "25.0.3")
        fakeJdkAt(join(h, ".jenv", "versions", "21"), "21.0.5")
        fakeJdkAt(join(h, ".jdks", "openjdk-25.0.4"), "25.0.4")
        fakeJdkAt(join(h, ".gradle", "jdks", "eclipse_adoptium-25-amd64-linux"), "25.0.5")
        fakeJdkAt(join(root, "usr", "lib", "jvm", "java-25-openjdk"), "25.0.6")
        fakeJdkAt(join(root, "opt", "my-jdk"), "25.0.7")
        val found = discoverJdks(settings(tempDir()), env(h, root = root))
        assertEquals(
            listOf(
                "SDKMAN:25.0.2", "SDKMAN:25.0.1", "mise:25.0.0", "asdf:25.0.3", "jenv:21.0.5", "IntelliJ (~/.jdks):25.0.4", "Gradle toolchain:25.0.5", "system:25.0.6", "system:25.0.7",
            ),
            sources(found),
        )
        assertFalse(usable(found[4]), "21 is listed but not usable")
    }

    @Test
    fun `GOKT_JAVA_HOME, JAVA_HOME, java on PATH and the downloaded JDK come first`() {
        val h = tempDir()
        val gokt = tempDir()
        val a = fakeJdkAt(join(tempDir(), "a"), "25.0.1")
        val b = fakeJdkAt(join(tempDir(), "b"), "25.0.2")
        val bin = join(tempDir(), "bin")
        val onPath = fakeJdkAt(join(tempDir(), "c"), "25.0.3")
        mkdirAll(bin, ModePerm)
        symlink(join(onPath, "bin", javaExecutable()), join(bin, javaExecutable()))
        val dl = join(gokt, "jdk", "temurin-25")
        fakeJdkAt(dl, "25.0.4")
        writeText(join(dl, ".gokt-complete"), "x\n")
        fakeJdkAt(join(h, ".jdks", "j"), "25.0.9")
        val s = Settings(gokt, true, null, null, a, null)
        val found = discoverJdks(s, env(h, mapOf("JAVA_HOME" to b, "PATH" to bin)))
        assertEquals(listOf("GOKT_JAVA_HOME", "JAVA_HOME", "java on PATH", "downloaded to $gokt", "IntelliJ (~/.jdks)"), found.map { it.source })
        assertEquals(onPath, found[2].home)
    }

    @Test
    fun `a JDK that two sources report is listed once`() {
        val h = tempDir()
        val real = fakeJdkAt(join(h, ".sdkman", "candidates", "java", "25.0.1-tem"), "25.0.1")
        symlink(real, join(h, ".sdkman", "candidates", "java", "current"))
        symlink(real, join(h, ".jenv-link"))
        mkdirAll(join(h, ".jenv", "versions"), ModePerm)
        symlink(real, join(h, ".jenv", "versions", "25"))
        val found = discoverJdks(settings(tempDir()), env(h))
        assertEquals(1, found.size)
        assertEquals("SDKMAN", found[0].source)
    }

    @Test
    fun `SDKMAN_DIR, MISE_DATA_DIR, ASDF_DATA_DIR and GRADLE_USER_HOME move the directories`() {
        val h = tempDir()
        val x = tempDir()
        fakeJdkAt(join(x, "sdk", "candidates", "java", "25-tem"), "25.0.1")
        fakeJdkAt(join(x, "mise", "installs", "java", "25"), "25.0.2")
        fakeJdkAt(join(x, "asdf", "installs", "java", "temurin-25"), "25.0.3")
        fakeJdkAt(join(x, "gradle", "jdks", "g"), "25.0.4")
        val vars = mapOf("SDKMAN_DIR" to join(x, "sdk"), "MISE_DATA_DIR" to join(x, "mise"), "ASDF_DATA_DIR" to join(x, "asdf"), "GRADLE_USER_HOME" to join(x, "gradle"))
        assertEquals(listOf("SDKMAN:25.0.1", "mise:25.0.2", "asdf:25.0.3", "Gradle toolchain:25.0.4"), sources(discoverJdks(settings(tempDir()), env(h, vars))))
    }

    @Test
    fun `mise where java is an optional source that tests inject`() {
        val h = tempDir()
        val jdk = fakeJdkAt(join(tempDir(), "elsewhere"), "25.0.1")
        var asked = ""
        val found = discoverJdks(settings(tempDir()), env(h, run = { name, args ->
            asked = name + " " + args.joinToString(" ")
            if (name == "mise") jdk + "\n" else null
        }))
        assertEquals("mise where java", asked.substringBefore("\n"))
        assertEquals(listOf("mise"), found.map { it.source })
        assertEquals(jdk, found[0].home)
    }

    @Test
    fun `the macOS layout, java_home and Homebrew`() {
        val h = tempDir()
        val root = tempDir()
        val bundle = join(root, "Library", "Java", "JavaVirtualMachines", "temurin-25.jdk", "Contents", "Home")
        fakeJdkAt(bundle, "25.0.1")
        fakeJdkAt(join(root, "Library", "Java", "JavaVirtualMachines", "zulu-17.jdk", "Contents", "Home"), "17.0.9")
        val viaJavaHome = fakeJdkAt(join(tempDir(), "elsewhere", "Contents", "Home"), "25.0.2")
        fakeJdkAt(join(root, "opt", "homebrew", "opt", "openjdk", "libexec", "openjdk.jdk", "Contents", "Home"), "25.0.3")
        val listing = "Matching Java Virtual Machines (2):\n    25.0.2 (arm64) \"Eclipse Adoptium\" - \"OpenJDK 25.0.2\" $viaJavaHome\n"
        val found = discoverJdks(settings(tempDir()), env(h, goos = "darwin", root = root, run = { name, _ -> if (name == "/usr/libexec/java_home") listing else null }))
        assertEquals(listOf("system:25.0.1", "system:17.0.9", "java_home:25.0.2", "Homebrew:25.0.3"), sources(found))
        assertEquals(bundle, found[0].home, "the Contents/Home of the bundle is the JDK home")
    }

    @Test
    fun `the Windows Program Files layout`() {
        val h = tempDir()
        val pf = tempDir()
        fakeJdkAt(join(pf, "Eclipse Adoptium", "jdk-25.0.1.8-hotspot"), "25.0.1")
        fakeJdkAt(join(pf, "Microsoft", "jdk-25.0.2"), "25.0.2")
        fakeJdkAt(join(pf, "Zulu", "zulu-17"), "17.0.1")
        val found = discoverJdks(settings(tempDir()), env(h, mapOf("ProgramFiles" to pf), goos = "windows"))
        assertEquals(listOf("system (Eclipse Adoptium):25.0.1", "system (Microsoft):25.0.2", "system (Zulu):17.0.1"), sources(found))
    }

    @Test
    fun `GOKT_JAVA_HOME, the stored choice and the project pin decide in that order`() {
        val h = tempDir()
        val gokt = tempDir()
        val project = join(tempDir(), "proj")
        mkdirAll(project, ModePerm)
        val sdk = fakeJdkAt(join(h, ".sdkman", "candidates", "java", "25.0.1-tem"), "25.0.1")
        val mise = fakeJdkAt(join(h, ".local", "share", "mise", "installs", "java", "temurin-25.0.2"), "25.0.2")
        val chosen = fakeJdkAt(join(tempDir(), "mine"), "25.0.9")
        val e = env(h, cwd = project)
        val s = settings(gokt)
        // nothing decided yet: the first of the managers, and a person should choose
        var r = resolveJdk(s, e)
        assertTrue(r.needsChoice)
        assertEquals(sdk, r.choice!!.home)
        assertTrue(r.choice.source.endsWith("the first found"))
        // a stored choice
        setConfigValue(gokt, "jdk", chosen)
        r = resolveJdk(s, e)
        assertFalse(r.needsChoice)
        assertEquals(chosen, r.choice!!.home)
        // the project pin beats it (mise.toml)
        writeText(join(project, "mise.toml"), "[tools]\njava = \"temurin-25\"\nnode = \"22\"\n")
        r = resolveJdk(s, e)
        assertEquals(mise, r.choice!!.home)
        assertTrue(r.choice.source.startsWith("pinned by"))
        // a pin of a JDK that is not installed does not count
        writeText(join(project, "mise.toml"), "[tools]\njava = \"zulu-25\"\n")
        assertEquals(chosen, resolveJdk(s, e).choice!!.home)
        // GOKT_JAVA_HOME beats everything
        val explicit = fakeJdkAt(join(tempDir(), "explicit"), "25.0.0")
        writeText(join(project, "mise.toml"), "[tools]\njava = \"temurin-25\"\n")
        assertEquals(explicit, resolveJdk(Settings(gokt, true, null, null, explicit, null), e).choice!!.home)
        // a stored path that is gone is ignored
        setConfigValue(gokt, "jdk", join(tempDir(), "gone"))
        writeText(join(project, "mise.toml"), "")
        assertEquals(sdk, resolveJdk(s, e).choice!!.home)
    }

    @Test
    fun `the pins of SDKMAN and asdf, and the match of names`() {
        val h = tempDir()
        val project = join(tempDir(), "p")
        mkdirAll(join(project, "src", "deep"), ModePerm)
        val tem = fakeJdkAt(join(h, ".sdkman", "candidates", "java", "25.0.1-tem"), "25.0.1")
        fakeJdkAt(join(h, ".sdkman", "candidates", "java", "25.0.2-zulu"), "25.0.2")
        val asdf = fakeJdkAt(join(h, ".asdf", "installs", "java", "temurin-25.0.3+9"), "25.0.3")
        val e = env(h, cwd = join(project, "src", "deep"))
        val s = settings(tempDir())
        writeText(join(project, ".sdkmanrc"), "# comment\njava=25.0.1-tem\n")
        assertEquals(tem, resolveJdk(s, e).choice!!.home, "found from a subdirectory")
        writeText(join(project, ".sdkmanrc"), "")
        writeText(join(project, ".tool-versions"), "nodejs 22.1.0\njava temurin-25.0.3+9\n")
        assertEquals(asdf, resolveJdk(s, e).choice!!.home)
        assertEquals("temurin-25.0.3+9", findJdkPin(e.cwd, h)!!.value)
        assertTrue(pinMatches("temurin-25.0.1", "temurin-25"))
        assertTrue(pinMatches("25.0.1-tem", "25"))
        assertTrue(pinMatches("25.0.1-tem", "25.0.1-tem"))
        assertFalse(pinMatches("zulu-25.0.1", "temurin-25"))
        assertFalse(pinMatches("temurin-250.1", "temurin-25"))
    }

    @Test
    fun `config keeps other lines and comments`() {
        val gokt = tempDir()
        assertNull(configValue(gokt, "jdk"))
        writeText(configFile(gokt), "# mine\ntheme=dark\n\njdk=/old\n")
        setConfigValue(gokt, "jdk", "/new")
        assertEquals("# mine\ntheme=dark\n\njdk=/new\n", readText(configFile(gokt)))
        assertEquals("/new", configValue(gokt, "jdk"))
        setConfigValue(gokt, "jdk", null)
        assertEquals("# mine\ntheme=dark\n", readText(configFile(gokt)))
        setConfigValue(gokt, "other", "1")
        assertEquals("1", configValue(gokt, "other"))
    }

    private class Run(val tui: Tui, val out: Builder)

    private fun asking(input: String, flags: UiFlags = UiFlags(plain = true)): Run {
        val out = Builder()
        val tty = Stream(true)
        val u = uiMode(emptyMap(), tty, tty, flags)
        return Run(Tui(u, emptyMap(), newReader(input), out), out)
    }

    @Test
    fun `without a person the first JDK is used, with the one line, and nothing is stored`() {
        val h = tempDir()
        val gokt = tempDir()
        fakeJdkAt(join(h, ".sdkman", "candidates", "java", "25.0.1-tem"), "25.0.1")
        val e = env(h)
        // no tui (a pipe, CI) and --yes: the same
        val c = ensureJdk(settings(gokt), null, e)
        assertEquals("SDKMAN, the first found", c.source)
        assertNull(configValue(gokt, "jdk"))
        val r = asking("", UiFlags(yes = true))
        assertFalse(canAsk(r.tui))
        assertEquals(c.home, ensureJdk(settings(gokt), r.tui, e).home)
    }

    @Test
    fun `with downloads off and no JDK the error says so`() {
        val e = env(tempDir())
        val ex = assertFailsWith<GoktException> { ensureJdk(settings(tempDir()), null, e) }
        assertTrue(ex.message!!.contains("downloads are off") && ex.message.contains("no JDK 25 found"))
    }

    @Test
    fun `the choice form lists JDK 25 candidates first, keeps older ones out, stores the choice and reuses it`() {
        val h = tempDir()
        val gokt = tempDir()
        fakeJdkAt(join(h, ".jenv", "versions", "21"), "21.0.5")
        val sdk = fakeJdkAt(join(h, ".sdkman", "candidates", "java", "25.0.1-tem"), "25.0.1")
        val mise = fakeJdkAt(join(h, ".local", "share", "mise", "installs", "java", "temurin-25.0.2"), "25.0.2")
        val e = env(h)
        val s = settings(gokt)
        // the options are: 1) SDKMAN 25.0.1  2) mise 25.0.2 (only 25 and newer; the one of 21 is in the note)  then "Enter a path"; the answer is 2
        val r = asking("2\n")
        val picked = ensureJdk(s, r.tui, e)
        assertEquals(mise, picked.home)
        val text = r.out.string()
        assertTrue(text.contains("1) JDK 25.0.1"), text)
        assertTrue(text.contains("2) JDK 25.0.2"), text)
        assertTrue(text.contains("Enter a path"), text)
        assertFalse(text.contains("Download Temurin"), "downloads are off in these settings: " + text)
        assertTrue(text.contains("JDK 21.0.5") && text.contains("too old"), text)
        assertFalse(text.contains("\u001b"), "no escape sequence in plain output")
        assertEquals(mise, configValue(gokt, "jdk"))
        // the next run reuses it without asking
        val again = asking("")
        assertEquals(mise, ensureJdk(s, again.tui, e).home)
        assertEquals("", again.out.string())
        assertTrue(sdk != mise)
    }

    @Test
    fun `entering a path checks the release file and the version`() {
        val h = tempDir()
        val gokt = tempDir()
        val typed = fakeJdkAt(join(tempDir(), "typed"), "25.0.0")
        val old = fakeJdkAt(join(tempDir(), "old"), "21.0.0")
        // no JDK at all and downloads off: the only option is "Enter a path"; a JDK 21, a missing path, then the good one
        val r = asking("1\n$old\n/no/such/place\n$typed\n")
        val c = chooseJdk(settings(gokt), r.tui, discoverJdks(settings(gokt), env(h)))!!
        assertEquals(typed, c.home)
        val text = r.out.string()
        assertTrue(text.contains("that is JDK 21"), text)
        assertTrue(text.contains("no JDK there"), text)
        assertEquals(typed, configValue(gokt, "jdk"))
    }

    @Test
    fun `every JDK found is offered, no cap (P-115)`() {
        val h = tempDir()
        for (i in 0 until 17) fakeJdkAt(join(h, ".jdks", "j$i"), "25.0.$i")
        val s = settings(tempDir())
        val r = asking("1\n")
        val c = chooseJdk(s, r.tui, discoverJdks(s, env(h)))!!
        assertNotNull(c)
        val text = r.out.string()
        assertTrue(text.contains("17) JDK") && !text.contains("18) JDK"), text)
        assertTrue(!text.contains("not listed"), text)
        assertTrue(text.contains("18) Enter a path"), text)
    }

    @Test
    fun `gokt jdk --set stores a path and refuses a JDK that is too old`() {
        val gokt = tempDir()
        val good = fakeJdkAt(join(tempDir(), "g"), "25.0.1")
        val old = fakeJdkAt(join(tempDir(), "o"), "17.0.1")
        val s = settings(gokt)
        val r = asking("")
        val e = env(tempDir())
        assertEquals(0, jdkCommand(s, r.tui, e, mapOf("--set" to good)))
        assertEquals(good, configValue(gokt, "jdk"))
        assertFailsWith<GoktException> { jdkCommand(s, r.tui, e, mapOf("--set" to old)) }
        assertFailsWith<GoktException> { jdkCommand(s, r.tui, e, mapOf("--set" to "/no/such")) }
        assertEquals(good, configValue(gokt, "jdk"))
        assertEquals(0, jdkCommand(s, r.tui, e, mapOf("--unset" to "")))
        assertNull(configValue(gokt, "jdk"))
    }
}
