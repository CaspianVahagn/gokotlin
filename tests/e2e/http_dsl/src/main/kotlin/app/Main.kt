// The program: serves the tic-tac-toe game of package game on :8080.
package app

import game.newServer

fun main() {
    val srv = newServer()
    srv.addr = ":8080"
    srv.listenAndServe()
}
