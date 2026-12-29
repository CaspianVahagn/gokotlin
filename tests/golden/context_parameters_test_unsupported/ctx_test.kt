// P-810: a test and its hooks take no context parameters
import go.testing.T
import kotlin.test.*

context(t: T)
@Test
fun contextT() {}

context(n: Int)
@Test
fun contextInt(t: T) {}

class HookTest {
    context(t: T)
    @BeforeTest
    fun setUp() {}

    @Test
    fun fine() {}
}
