// Tic-tac-toe over HTTP (P-98 e2e): the net/http DSL of gokotlin.http, the plain Go JSON and sync API, one game guarded by a mutex.
// The library package: `main` lives in app/Main.kt, a package of its own, so that this package is importable from the Go tests.
package game

import go.encoding.json.*
import go.io.*
import go.net.http.*
import go.sync.*
import gokotlin.GoTags
import gokotlin.concurrent.seconds
import gokotlin.http.*

@GoTags("json")
data class PlayersBody(var x: String = "", var o: String = "")

@GoTags("json")
data class TurnBody(var mark: String = "", var cell: Int = 0)

@GoTags("json")
data class Board(
    var x: String = "",
    var o: String = "",
    var cells: List<String> = emptyList(),
    var next: String = "",
    var winner: String = "",
    var state: String = "",
)

@GoTags("json")
data class ErrorBody(var error: String = "")

/** The one game. Every handler and the middleware take [mu] around the reads and writes of the fields. */
object Game {
    val mu = Mutex()
    var x = ""
    var o = ""
    var cells: List<String> = blank()
    var next = ""
    var winner = ""
    var state = "waiting"

    /** Sets the names and starts the game (X moves first). False when the players are already set. Caller holds [mu]. */
    fun start(px: String, po: String): Boolean {
        if (state != "waiting") {
            return false
        }
        x = px
        o = po
        cells = blank()
        next = "X"
        winner = ""
        state = "playing"
        return true
    }

    /** Places [mark] at [cell]. Returns "" when the move is made, else the 409 message. Caller holds [mu]. */
    fun turn(mark: String, cell: Int): String {
        if (state == "won" || state == "draw") {
            return "game over"
        }
        if (state == "waiting") {
            return "no players"
        }
        if (mark != next) {
            return "not your turn"
        }
        if (cells[cell] != "") {
            return "cell taken"
        }
        cells = cells.mapIndexed { i, c -> if (i == cell) mark else c }
        if (wins(mark)) {
            winner = mark
            next = ""
            state = "won"
        } else if (cells.none { it == "" }) {
            next = ""
            state = "draw"
        } else {
            next = if (mark == "X") "O" else "X"
        }
        return ""
    }

    /** Clears the game: no players, the empty board. Caller holds [mu]. */
    fun reset() {
        x = ""
        o = ""
        cells = blank()
        next = ""
        winner = ""
        state = "waiting"
    }

    /** A copy of the board that the handlers can encode after the lock is released. Caller holds [mu]. */
    fun snapshot(): Board = Board(x, o, cells, next, winner, state)

    /** True once the game is won or drawn. Takes [mu] itself. */
    fun ended(): Boolean {
        mu.lock()
        val done = state == "won" || state == "draw"
        mu.unlock()
        return done
    }

    fun wins(mark: String): Boolean {
        for (line in LINES) {
            if (cells[line[0]] == mark && cells[line[1]] == mark && cells[line[2]] == mark) {
                return true
            }
        }
        return false
    }
}

fun blank(): List<String> = listOf("", "", "", "", "", "", "", "", "")

val LINES: List<List<Int>> = listOf(
    listOf(0, 1, 2), listOf(3, 4, 5), listOf(6, 7, 8),
    listOf(0, 3, 6), listOf(1, 4, 7), listOf(2, 5, 8),
    listOf(0, 4, 8), listOf(2, 4, 6),
)

/** Decodes the JSON body of [r] into [v]; false when it is not JSON of that shape (a Go decode error is a GoError). */
fun decodeBody(r: Request, v: Any): Boolean {
    try {
        newDecoder(r.body).decode(v)
        return true
    } catch (e: GoError) {
        return false
    }
}

fun newServer(): Server = server {
    readTimeout = 5.seconds
    writeTimeout = 10.seconds
    maxHeaderBytes = 1 shl 16

    routes {
        post("/players") { w, r ->
            val body = PlayersBody()
            if (!decodeBody(r, body)) {
                w.json(ErrorBody("invalid JSON"), 400)
            } else {
                Game.mu.lock()
                val started = Game.start(body.x, body.o)
                val board = Game.snapshot()
                Game.mu.unlock()
                if (started) {
                    w.json(board, 201)
                } else {
                    w.json(ErrorBody("players already set"), 409)
                }
            }
        }

        get("/board") { w, _ ->
            Game.mu.lock()
            val board = Game.snapshot()
            Game.mu.unlock()
            w.json(board, 200)
        }

        post("/turn") { w, r ->
            val body = TurnBody()
            if (!decodeBody(r, body)) {
                w.json(ErrorBody("invalid JSON"), 400)
            } else if (body.cell !in 0..8) {
                w.json(ErrorBody("cell must be 0..8"), 400)
            } else if (body.mark != "X" && body.mark != "O") {
                w.json(ErrorBody("mark must be X or O"), 400)
            } else {
                Game.mu.lock()
                val problem = Game.turn(body.mark, body.cell)
                val board = Game.snapshot()
                Game.mu.unlock()
                if (problem == "") {
                    w.json(board, 200)
                } else {
                    w.json(ErrorBody(problem), 409)
                }
            }
        }

        post("/reset") { w, r ->
            var raw = ByteArray(0)
            var readOk = true
            try {
                raw = readAll(r.body)
            } catch (e: GoError) {
                readOk = false
            }
            if (!readOk || raw.isNotEmpty()) {
                w.json(ErrorBody("reset takes an empty body"), 400)
            } else {
                Game.mu.lock()
                Game.reset()
                val board = Game.snapshot()
                Game.mu.unlock()
                w.json(board, 200)
            }
        }
    }

    // every POST but reset is refused once the game is over; GET /board keeps working
    use { w, r, next ->
        if (r.method == "POST" && r.url.path != "/reset" && Game.ended()) {
            w.json(ErrorBody("game over"), 409)
        } else {
            next.serveHTTP(w, r)
        }
    }
}

// P-237 (GK-063): the request-side helpers of gokotlin.http, on a server of their own (the game's middleware refuses POSTs once a game is over)

@GoTags("json")
data class Order(var item: String = "", var count: Int = 1, var note: String = "none")

@GoTags("json")
data class QueryEcho(var limit: String? = null, var page: String? = null, var missing: Boolean = false)

fun newHelperServer(): Server = server {
    routes {
        // r.json(target, maxBytes): MaxBytesReader + ReadAll + Unmarshal into the target; an over-limit or invalid body throws the Go error
        post("/orders") { w, r ->
            try {
                val order = r.json(Order(), 64)
                w.json(order, 201)
            } catch (e: GoError) {
                w.json(ErrorBody(e.message ?: "?"), 400)
            }
        }

        // r.query(name): the value, "" for a parameter without one, null when absent
        get("/query") { w, r ->
            val limit = r.query("limit")
            w.json(QueryEcho(limit, r.query("page"), r.query("missing") == null), 200)
        }
    }
}
