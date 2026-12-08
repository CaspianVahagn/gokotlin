const val SCHEMA = """
    create table users (
        id integer primary key,
        name text not null
    )
"""
const val LIMIT = 25
const val DEBUG = false
const val BIG: Long = 12_000_000_000
const val GREETING = "hello, $LIMIT"

fun run(sql: String, limit: Int): String = sql.trim().length.toString() + "/" + limit

fun main() {
    println(run(SCHEMA, LIMIT))
    println(SCHEMA.length)
    println(LIMIT + 1)
    println(BIG)
    println(DEBUG)
    println(GREETING)
    val x = when (LIMIT) {
        25 -> "default"
        else -> "other"
    }
    println(x)
}
