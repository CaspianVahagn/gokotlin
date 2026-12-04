import go.slices.*

class Person(val name: String, val age: Int)

fun main() {
    // P-26 (Q157): `S ~[]E` is `List<E>`; `cmp.Ordered` is `Comparable<E>`; the instantiation writes the Go slice type of the Kotlin argument
    val numbers = mutableListOf(3, 1, 2)
    sort(numbers)
    println(numbers)
    println(index(numbers, 2))
    println(max(numbers))
    println(indexFunc(numbers) { it > 1 })

    // a class as the element: written as the pointer `*Person` (the Go signature uses `E` bare, and a `List<Person>` is a `[]*Person`)
    val people = mutableListOf(Person("Eve", 31), Person("Bob", 25), Person("Ann", 40))
    sortFunc(people) { a, b -> a.age - b.age }
    for (p in people) println("${p.name} ${p.age}")
    println(indexFunc(people) { it.name == "Ann" })
    println(contains(people.map { it.name }, "Bob"))
}
