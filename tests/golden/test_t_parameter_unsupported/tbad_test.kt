// P-284: a @Test function takes no parameter or exactly one `t: T` of go.testing; anything else is a diagnostic
import go.testing.B
import go.testing.T
import kotlin.test.*

@Test
fun wrongType(name: String) {}

@Test
fun nullableT(t: T?) {}

@Test
fun twoParameters(t: T, n: Int) {}

@Test
fun withDefault(t: T = T()) {}

@Test
fun benchmark(b: B) {}

@Test
fun T.extension() {}

@Test
fun <X> generic() {}

class HookTest {
    @BeforeTest
    fun setUp(t: T) {}

    @Test
    fun fine(t: T) {}
}
