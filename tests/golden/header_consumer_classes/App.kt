package app

import go.bytes.trimSpace
import model.AppError
import model.Coord
import model.Gen
import model.Level
import model.Marker
import model.NotFound
import model.Outer
import model.Repo
import model.Result
import model.Scaler
import model.Session
import model.Source
import model.Version
import model.Zero
import model.apply
import model.counter
import model.countBytes
import model.loud
import model.named

class Named(val name: String)

class NameRepo : Repo<Named>() {
    var last = ""
    override fun add(x: Named) {
        last = x.name
        super.add(x)
    }

    override val title: String get() = "names"
}

class Fatal(val code: Int) : AppError("fatal $code")

@Marker("program")
data class Cell(val at: Coord, val tag: String)

fun Outer.twice() = n * 2

class Holder {
    companion object {
        val v = loud(5)
    }
}

fun describe(r: Result) = when (r) {
    is Result.Ok -> "ok ${r.value}"
    Result.Missing -> "missing"
}

fun total(s: Source, times: Int): Int {
    var t = 0
    repeat(times) { t += s.next() }
    return t
}

fun main() {
    val repo = NameRepo()
    repo.add(Named("a"))
    repo.add(Named("b"))
    println("${repo.count()} ${repo.last} ${repo.title}")
    for (e in listOf<AppError>(NotFound("k"), Fatal(2))) {
        try {
            throw e
        } catch (n: NotFound) {
            println("nf ${n.key} ${n.message}")
        } catch (a: AppError) {
            println("app ${a.message}")
        }
    }
    println(describe(Result.Ok(1)) + " " + describe(Result.Missing))
    println(Outer.Inner(2).sum(Outer(3)) + Outer(4).twice())
    println(Level.valueOf("HIGH").ordinal + Level.entries.size)
    val vs = listOf(Version(1, 2), Version(1, 0), Version(0, 9)).sorted()
    println("$vs ${Version(1, 0) == Version(1, 0)}")
    counter += 5
    named = "  spaced  "
    println("$counter [$named]")
    val s = Session()
    s.user = "ann"
    println(s.check())
    println(total(Zero, 3) + total(Gen, 2) + Gen(1).start)
    val cells = mapOf(Cell(Coord(1, 2), "a") to 1)
    println(cells[Cell(Coord(1, 2), "a")])
    val sc = Scaler(3)
    println(apply(listOf(1, 2), sc::scale) + apply(listOf(3)) { it + 1 })
    println(countBytes(*trimSpace(byteArrayOf(32))))
    println("before")
    println(Holder.v)
}
