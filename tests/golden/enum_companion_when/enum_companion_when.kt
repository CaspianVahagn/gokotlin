// P-886: a `when` over a nullable enum whose conditions are entries does not start the enum for null; every other comparison with an entry does.
// Each `when` has an object of its own: the JVM starts the enums of all tables of a class together (enum_companion_start_warnings).
enum class Null { A, B; companion object { init { println("START Null") } } }
enum class Subject { A, B; companion object { init { println("START Subject") } } }
enum class Guard { A, B; companion object { init { println("START Guard") } } }
enum class Else { A, B; companion object { init { println("START Else") } } }
enum class AnyOf { A, B; companion object { init { println("START AnyOf") } } }
enum class NoSubject { A, B; companion object { init { println("START NoSubject") } } }
enum class InList { A, B; companion object { init { println("START InList") } } }
enum class Called { A, B; companion object { init { println("START Called") } } }
enum class Result { A, B; companion object { init { println("START Result") } } }

object Numbers {
    fun number(e: Null?) = when (e) {
        Null.A -> 1
        Null.B, null -> 2
    }
}

object Subjects {
    fun subject(e: Subject) = when (e) {
        Subject.A -> "a"
        Subject.B -> "b"
    }
}

object Guards {
    fun guarded(e: Guard?, yes: Boolean) = when (e) {
        Guard.A if yes -> "guard"
        null -> "null"
        else -> "else"
    }
}

object Elses {
    fun orElse(e: Else?) {
        when (e) {
            Else.A -> println("a")
            else -> println("else")
        }
    }
}

object Anys {
    fun any(e: Any?) = when (e) {
        AnyOf.A -> 1
        else -> 3
    }
}

object Ifs {
    fun noSubject(e: NoSubject?) = when {
        e == NoSubject.A -> 1
        else -> 3
    }
}

object Lists {
    fun inList(e: InList?) = when (e) {
        in listOf(InList.A) -> 1
        InList.B -> 2
        else -> 3
    }
}

fun find(): Called? {
    println("find")
    return null
}

fun choose(n: Int) = when (n) {
    0 -> Result.A
    else -> Result.B
}

fun main() {
    println(Numbers.number(null))
    println("x")
    println(Numbers.number(Null.B))
    println(Subjects.subject(Subject.B))
    println(Guards.guarded(null, true))
    println(Guards.guarded(Guard.A, true))
    Elses.orElse(null)
    println(Anys.any(null))
    println(Ifs.noSubject(null))
    println(Lists.inList(null))
    println(when (val c = find()) { Called.A -> "a"; null -> "null"; else -> c.name })
    println(choose(1))
}
