fun main() {
    Log().named(arrayOf({ println("class") }))
    use(Log())
}
