import kotlin.test.*

class DiskT : StoreT() {
    override val name = "disk"

    @Test
    override fun filled() {
        println("filled of DiskT")
    }
}

private class HiddenT : Closes

fun use(): Closes {
    val local = object : Closes {}
    class Local : Closes
    Local()
    return local
}
