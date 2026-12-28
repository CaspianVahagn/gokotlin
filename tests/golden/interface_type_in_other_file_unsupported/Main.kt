fun main() {
    val a = arrayOf({ println("a") })
    Log().named(a)
    use(Log())
}
