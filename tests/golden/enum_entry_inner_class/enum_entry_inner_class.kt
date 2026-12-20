// P-414 (Q196): an inner class of an enum entry body has no Go form (the entry is a value of the enum's integer type, not a struct an inner
// class could point to): one diagnostic at the class. A nested class is not allowed there by Kotlin itself; local classes and anonymous objects
// of an entry body are lowered (golden enum_entry_body_lowered).

enum class F {
    A {
        inner class I {
            fun w() = 2
        }

        override fun g() = I().w()
    };

    abstract fun g(): Int
}

fun main() {
    println(F.A.g())
}
