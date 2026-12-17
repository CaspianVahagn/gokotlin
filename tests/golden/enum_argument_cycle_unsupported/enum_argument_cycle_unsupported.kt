// P-355: an entry argument that runs code is a package variable of the entry; when it reads a property of an entry of the same enum whose table holds
// that variable (through a function or a member), Go would reject the initialisation cycle: reported at the argument. (A property whose value runs code is a
// package variable of each entry since P-359, which the argument reads: golden enum_init_leftovers, Shout)

var calls = 0

fun tick(tag: String): String {
    calls++
    return "$tag#$calls"
}

fun sOf(r: Ref) = r.s

// through a function
enum class Ref(val s: String) {
    A("a"),
    B(tick("x") + sOf(A));
}

// through a member function that reads the argument's property
enum class Member(val s: String) {
    A("a"),
    B(tick("w") + A.twice());

    fun twice() = s + s
}

fun main() {
    println(Ref.B.s + Member.B.s)
}
