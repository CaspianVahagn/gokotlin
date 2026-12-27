package lib

// P-705: a library enum with a `toString` in an entry: the program reads the name from the name table, not from String()
enum class E {
    A { override fun toString(): String = "a!" },
    B,
}
