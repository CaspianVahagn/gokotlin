// @BeforeTest / @AfterTest around every test of their class (and of the file, for top-level hooks), also when the test fails; @Ignore skips a test or a class
import kotlin.test.*

@BeforeTest
fun fileSetUp() {
    println("file before")
}

@AfterTest
fun fileTearDown() {
    println("file after")
}

@Test
fun topLevelTest() {
    println("top-level test")
    assertEquals("hello kotlin", greet("kotlin"))
}

class GreetTest {
    @BeforeTest
    fun setUp() {
        println("before")
    }

    @AfterTest
    fun tearDown() {
        println("after")
    }

    @Test
    fun passes() {
        println("test passes")
        assertEquals("hello go", greet("go"))
    }

    @Test
    fun fails() {
        println("test fails")
        assertEquals("hello nobody", greet("somebody"))
    }

    @Ignore
    @Test
    fun skipped() {
        println("never printed")
        fail("an ignored test does not run")
    }
}

@Ignore
class IgnoredTest {
    @Test
    fun one() {
        fail("an ignored class does not run")
    }

    @Test
    fun two() {
        fail("an ignored class does not run")
    }
}
