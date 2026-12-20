import kotlin.test.*

class FakeStore : Store {
    override fun load(key: String): String = "fake:$key"
}

@Test
fun fetchUsesTheStore() {
    assertEquals("fake:k@1", fetch(FakeStore(), SystemClock()))
    assertEquals("file:k@1", fetch(FileStore(), SystemClock()))
}
