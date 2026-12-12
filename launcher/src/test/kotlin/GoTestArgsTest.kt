import kotlin.test.Test
import kotlin.test.assertEquals

/** P-239 (GK-084), moved by P-252a: the package arguments of `gokt test -- ...` (the cases of cli/.../GoTestArgsTest.kt, which keeps the JVM's copy until P-252c). */
class GoTestArgsTest {
    @Test
    fun `a package pattern after -- replaces the default, flags and their values are no packages`() {
        // args after `gokt test --` -> the packages go test reads in them
        val cases = listOf(
            Pair(listOf<String>(), listOf<String>()),
            Pair(listOf("-count=1", "-race", "./gen/a/"), listOf("./gen/a/")),
            Pair(listOf("-run", "X"), listOf<String>()),
            Pair(listOf("-run", "X", "-v"), listOf<String>()),
            Pair(listOf("-count", "1", "./gen/a/", "./gen/b/..."), listOf("./gen/a/", "./gen/b/...")),
            Pair(listOf("./gen/a/", "-v"), listOf("./gen/a/")),
            Pair(listOf("-v", "./gen/a/", "-run", "TestX"), listOf("./gen/a/")),
            Pair(listOf("-tags", "a,b", "-timeout", "1m", "-bench", ".", "-o", "out.test"), listOf<String>()),
            Pair(listOf("-test.run", "X", "-test.count", "2"), listOf<String>()),
            Pair(listOf("-run=X", "example.com/app/gen/..."), listOf("example.com/app/gen/...")),
            Pair(listOf("--run", "X", "--count=1", "./gen/a"), listOf("./gen/a")),
            Pair(listOf("-race", "-short", "-failfast", "-cover", "-json", "./gen/a"), listOf("./gen/a")),
            Pair(listOf("-vet", "off", "-shuffle", "on", "-coverpkg", "./...", "-covermode", "atomic"), listOf<String>()),
            // a run of packages ends at the next flag: a later non-flag is an argument of the test binary
            Pair(listOf("./gen/a", "-v", "./gen/b"), listOf("./gen/a")),
            // `--`, `-args` and everything after them go to the test binary
            Pair(listOf("-v", "--", "./gen/a"), listOf<String>()),
            Pair(listOf("-args", "./gen/a"), listOf<String>()),
            Pair(listOf("./gen/a", "-args", "./gen/b"), listOf("./gen/a")),
            // a flag of the test program itself ends the package list; its separate value is not a package
            Pair(listOf("-myflag", "value"), listOf<String>()),
            Pair(listOf("-myflag=value", "./gen/a"), listOf<String>()),
            Pair(listOf("./gen/a", "-myflag", "value", "-v"), listOf("./gen/a")),
            // a value flag takes the next argument whatever it looks like
            Pair(listOf("-run", "-v", "./gen/a"), listOf("./gen/a")),
            Pair(listOf("-run", "./gen/a"), listOf<String>()),
            // a test.<name> that is no flag of the test binary is the program's own
            Pair(listOf("-test.frob", "./gen/a"), listOf<String>()),
        )
        for (c in cases) assertEquals(c.second, goTestPackages(c.first), "${c.first}")
    }

    @Test
    fun `the go test arguments keep the default package pattern in front only when no package is given`() {
        assertEquals(listOf("-count=1", "-race", "./gen/a/"), goTestCommandArgs(listOf("-count=1", "-race", "./gen/a/")))
        assertEquals(listOf("./...", "-run", "X"), goTestCommandArgs(listOf("-run", "X")))
        assertEquals(listOf("./..."), goTestCommandArgs(emptyList()))
        assertEquals(listOf("./gen/x"), goTestCommandArgs(listOf("./gen/x")))
        // before -args, so go test still reads ./... as the packages
        assertEquals(listOf("./...", "-args", "-myflag"), goTestCommandArgs(listOf("-args", "-myflag")))
        assertEquals(listOf("-tags=a,b"), tagArgs(listOf("a", "b")))
        assertEquals(emptyList<String>(), tagArgs(emptyList()))
    }
}
