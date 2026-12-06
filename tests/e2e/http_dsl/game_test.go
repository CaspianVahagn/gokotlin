package game_test

import (
	"encoding/json"
	"io"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	"example.com/http_dsl/gen/game"
)

// reply is every JSON answer of the game: a board or an error object.
type reply struct {
	X      string   `json:"x"`
	O      string   `json:"o"`
	Cells  []string `json:"cells"`
	Next   string   `json:"next"`
	Winner string   `json:"winner"`
	State  string   `json:"state"`
	Error  string   `json:"error"`
}

// board is the expected board of a step; cells is nine characters, X, O or '.' for an empty cell.
type board struct {
	x, o, cells, next, winner, state string
}

// step is one request and what the answer must be.
type step struct {
	name   string
	method string
	path   string
	body   string
	want   int
	board  *board // the answer is a board
	err    string // the answer is {"error": err}
}

func boardOf(x, o, cells, next, winner, state string) *board {
	return &board{x: x, o: o, cells: cells, next: next, winner: winner, state: state}
}

func empty() string { return "........." }

func run(t *testing.T, base string, steps []step) {
	t.Helper()
	for _, s := range steps {
		t.Run(s.name, func(t *testing.T) {
			req, err := http.NewRequest(s.method, base+s.path, strings.NewReader(s.body))
			if err != nil {
				t.Fatal(err)
			}
			if s.body != "" {
				req.Header.Set("Content-Type", "application/json")
			}
			res, err := http.DefaultClient.Do(req)
			if err != nil {
				t.Fatal(err)
			}
			defer res.Body.Close()
			raw, err := io.ReadAll(res.Body)
			if err != nil {
				t.Fatal(err)
			}
			if res.StatusCode != s.want {
				t.Fatalf("%s %s: status %d, want %d (body %q)", s.method, s.path, res.StatusCode, s.want, raw)
			}
			if s.want == http.StatusMethodNotAllowed {
				return // the mux answers this one itself, as text
			}
			if ct := res.Header.Get("Content-Type"); ct != "application/json" {
				t.Fatalf("Content-Type = %q, want application/json", ct)
			}
			var got reply
			if err := json.Unmarshal(raw, &got); err != nil {
				t.Fatalf("answer is not JSON: %v (body %q)", err, raw)
			}
			if s.err != "" && got.Error != s.err {
				t.Fatalf("error = %q, want %q", got.Error, s.err)
			}
			if s.board != nil {
				checkBoard(t, got, *s.board)
			}
		})
	}
}

func checkBoard(t *testing.T, got reply, want board) {
	t.Helper()
	if got.X != want.x || got.O != want.o || got.Next != want.next || got.Winner != want.winner || got.State != want.state {
		t.Fatalf("board x=%q o=%q next=%q winner=%q state=%q, want x=%q o=%q next=%q winner=%q state=%q",
			got.X, got.O, got.Next, got.Winner, got.State, want.x, want.o, want.next, want.winner, want.state)
	}
	if len(got.Cells) != 9 {
		t.Fatalf("cells has %d entries, want 9", len(got.Cells))
	}
	for i, c := range want.cells {
		w := string(c)
		if w == "." {
			w = ""
		}
		if got.Cells[i] != w {
			t.Fatalf("cell %d = %q, want %q (cells %q)", i, got.Cells[i], w, got.Cells)
		}
	}
}

func newGame(t *testing.T) (*httptest.Server, string) {
	t.Helper()
	srv := game.NewServer()
	ts := httptest.NewServer(srv.Handler)
	t.Cleanup(ts.Close)
	return ts, ts.URL
}

// TestTicTacToe plays one server through every rule of the table: errors, a row win by X, the end of the game, a reset with
// and without a body, a diagonal win by O, a draw, and a second game with new names that wins by X on a diagonal.
func TestTicTacToe(t *testing.T) {
	_, base := newGame(t)
	run(t, base, []step{
		// a fresh server has no game
		{name: "board waiting", method: "GET", path: "/board", want: 200, board: boardOf("", "", empty(), "", "", "waiting")},
		{name: "turn without players", method: "POST", path: "/turn", body: `{"mark":"X","cell":4}`, want: 409, err: "no players"},
		{name: "turn cell 9 is 400", method: "POST", path: "/turn", body: `{"mark":"X","cell":9}`, want: 400, err: "cell must be 0..8"},
		{name: "turn cell -1 is 400", method: "POST", path: "/turn", body: `{"mark":"X","cell":-1}`, want: 400, err: "cell must be 0..8"},
		{name: "turn mark Z is 400", method: "POST", path: "/turn", body: `{"mark":"Z","cell":4}`, want: 400, err: "mark must be X or O"},
		{name: "turn bad JSON is 400", method: "POST", path: "/turn", body: `not json`, want: 400, err: "invalid JSON"},
		{name: "players bad JSON is 400", method: "POST", path: "/players", body: `{"x":`, want: 400, err: "invalid JSON"},
		{name: "wrong method on board", method: "DELETE", path: "/board", want: 405},
		{name: "wrong method on turn", method: "GET", path: "/turn", want: 405},
		{name: "wrong method on reset", method: "GET", path: "/reset", want: 405},

		// row win by X
		{name: "players set", method: "POST", path: "/players", body: `{"x":"Ann","o":"Bob"}`, want: 201, board: boardOf("Ann", "Bob", empty(), "X", "", "playing")},
		{name: "players already set", method: "POST", path: "/players", body: `{"x":"Cy","o":"Di"}`, want: 409, err: "players already set"},
		{name: "O is not first", method: "POST", path: "/turn", body: `{"mark":"O","cell":0}`, want: 409, err: "not your turn"},
		{name: "X takes 0", method: "POST", path: "/turn", body: `{"mark":"X","cell":0}`, want: 200, board: boardOf("Ann", "Bob", "X........", "O", "", "playing")},
		{name: "O takes 0 again", method: "POST", path: "/turn", body: `{"mark":"O","cell":0}`, want: 409, err: "cell taken"},
		{name: "X again is not its turn", method: "POST", path: "/turn", body: `{"mark":"X","cell":1}`, want: 409, err: "not your turn"},
		{name: "O takes 3", method: "POST", path: "/turn", body: `{"mark":"O","cell":3}`, want: 200, board: boardOf("Ann", "Bob", "X..O.....", "X", "", "playing")},
		{name: "X takes 1", method: "POST", path: "/turn", body: `{"mark":"X","cell":1}`, want: 200, board: boardOf("Ann", "Bob", "XX.O.....", "O", "", "playing")},
		{name: "O takes 4", method: "POST", path: "/turn", body: `{"mark":"O","cell":4}`, want: 200, board: boardOf("Ann", "Bob", "XX.OO....", "X", "", "playing")},
		{name: "X takes 2 and wins the row", method: "POST", path: "/turn", body: `{"mark":"X","cell":2}`, want: 200, board: boardOf("Ann", "Bob", "XXXOO....", "", "X", "won")},
		{name: "board won", method: "GET", path: "/board", want: 200, board: boardOf("Ann", "Bob", "XXXOO....", "", "X", "won")},
		{name: "turn after the end is blocked", method: "POST", path: "/turn", body: `{"mark":"O","cell":5}`, want: 409, err: "game over"},
		{name: "turn of X after the end is blocked", method: "POST", path: "/turn", body: `{"mark":"X","cell":5}`, want: 409, err: "game over"},
		{name: "players after the end is blocked", method: "POST", path: "/players", body: `{"x":"Cy","o":"Di"}`, want: 409, err: "game over"},
		{name: "reset with a body is 400", method: "POST", path: "/reset", body: `{}`, want: 400, err: "reset takes an empty body"},
		{name: "reset with any body is 400", method: "POST", path: "/reset", body: `x`, want: 400, err: "reset takes an empty body"},
		{name: "reset empty clears the game", method: "POST", path: "/reset", want: 200, board: boardOf("", "", empty(), "", "", "waiting")},
		{name: "board after reset", method: "GET", path: "/board", want: 200, board: boardOf("", "", empty(), "", "", "waiting")},
		{name: "turn after reset has no players", method: "POST", path: "/turn", body: `{"mark":"X","cell":0}`, want: 409, err: "no players"},

		// diagonal win by O, new names
		{name: "second game players", method: "POST", path: "/players", body: `{"x":"Eve","o":"Max"}`, want: 201, board: boardOf("Eve", "Max", empty(), "X", "", "playing")},
		{name: "X takes 0 of the diagonal game", method: "POST", path: "/turn", body: `{"mark":"X","cell":0}`, want: 200, board: boardOf("Eve", "Max", "X........", "O", "", "playing")},
		{name: "O takes 2", method: "POST", path: "/turn", body: `{"mark":"O","cell":2}`, want: 200, board: boardOf("Eve", "Max", "X.O......", "X", "", "playing")},
		{name: "X takes 1", method: "POST", path: "/turn", body: `{"mark":"X","cell":1}`, want: 200, board: boardOf("Eve", "Max", "XXO......", "O", "", "playing")},
		{name: "O takes 4", method: "POST", path: "/turn", body: `{"mark":"O","cell":4}`, want: 200, board: boardOf("Eve", "Max", "XXO.O....", "X", "", "playing")},
		{name: "X takes 8", method: "POST", path: "/turn", body: `{"mark":"X","cell":8}`, want: 200, board: boardOf("Eve", "Max", "XXO.O...X", "O", "", "playing")},
		{name: "O takes 6 and wins the diagonal", method: "POST", path: "/turn", body: `{"mark":"O","cell":6}`, want: 200, board: boardOf("Eve", "Max", "XXO.O.O.X", "", "O", "won")},
		{name: "turn after the diagonal win is blocked", method: "POST", path: "/turn", body: `{"mark":"X","cell":3}`, want: 409, err: "game over"},
		{name: "reset with a body is 400 again", method: "POST", path: "/reset", body: `{"x":"Eve"}`, want: 400, err: "reset takes an empty body"},
		{name: "reset empty again", method: "POST", path: "/reset", want: 200, board: boardOf("", "", empty(), "", "", "waiting")},

		// draw
		{name: "draw game players", method: "POST", path: "/players", body: `{"x":"Ann","o":"Bob"}`, want: 201, board: boardOf("Ann", "Bob", empty(), "X", "", "playing")},
		{name: "draw X0", method: "POST", path: "/turn", body: `{"mark":"X","cell":0}`, want: 200, board: boardOf("Ann", "Bob", "X........", "O", "", "playing")},
		{name: "draw O1", method: "POST", path: "/turn", body: `{"mark":"O","cell":1}`, want: 200, board: boardOf("Ann", "Bob", "XO.......", "X", "", "playing")},
		{name: "draw X2", method: "POST", path: "/turn", body: `{"mark":"X","cell":2}`, want: 200, board: boardOf("Ann", "Bob", "XOX......", "O", "", "playing")},
		{name: "draw O4", method: "POST", path: "/turn", body: `{"mark":"O","cell":4}`, want: 200, board: boardOf("Ann", "Bob", "XOX.O....", "X", "", "playing")},
		{name: "draw X3", method: "POST", path: "/turn", body: `{"mark":"X","cell":3}`, want: 200, board: boardOf("Ann", "Bob", "XOXXO....", "O", "", "playing")},
		{name: "draw O5", method: "POST", path: "/turn", body: `{"mark":"O","cell":5}`, want: 200, board: boardOf("Ann", "Bob", "XOXXOO...", "X", "", "playing")},
		{name: "draw X7", method: "POST", path: "/turn", body: `{"mark":"X","cell":7}`, want: 200, board: boardOf("Ann", "Bob", "XOXXOO.X.", "O", "", "playing")},
		{name: "draw O6", method: "POST", path: "/turn", body: `{"mark":"O","cell":6}`, want: 200, board: boardOf("Ann", "Bob", "XOXXOOOX.", "X", "", "playing")},
		{name: "draw X8 fills the board", method: "POST", path: "/turn", body: `{"mark":"X","cell":8}`, want: 200, board: boardOf("Ann", "Bob", "XOXXOOOXX", "", "", "draw")},
		{name: "board drawn", method: "GET", path: "/board", want: 200, board: boardOf("Ann", "Bob", "XOXXOOOXX", "", "", "draw")},
		{name: "turn after the draw is blocked", method: "POST", path: "/turn", body: `{"mark":"O","cell":0}`, want: 409, err: "game over"},
		{name: "reset empty after the draw", method: "POST", path: "/reset", want: 200, board: boardOf("", "", empty(), "", "", "waiting")},

		// second game with new names, to a win by X on a diagonal
		{name: "third game players", method: "POST", path: "/players", body: `{"x":"Gia","o":"Hal"}`, want: 201, board: boardOf("Gia", "Hal", empty(), "X", "", "playing")},
		{name: "X takes 4", method: "POST", path: "/turn", body: `{"mark":"X","cell":4}`, want: 200, board: boardOf("Gia", "Hal", "....X....", "O", "", "playing")},
		{name: "O takes 0", method: "POST", path: "/turn", body: `{"mark":"O","cell":0}`, want: 200, board: boardOf("Gia", "Hal", "O...X....", "X", "", "playing")},
		{name: "X takes 2", method: "POST", path: "/turn", body: `{"mark":"X","cell":2}`, want: 200, board: boardOf("Gia", "Hal", "O.X.X....", "O", "", "playing")},
		{name: "O takes 1", method: "POST", path: "/turn", body: `{"mark":"O","cell":1}`, want: 200, board: boardOf("Gia", "Hal", "OOX.X....", "X", "", "playing")},
		{name: "X takes 6 and wins the diagonal", method: "POST", path: "/turn", body: `{"mark":"X","cell":6}`, want: 200, board: boardOf("Gia", "Hal", "OOX.X.X..", "", "X", "won")},
		{name: "last board shows the winner", method: "GET", path: "/board", want: 200, board: boardOf("Gia", "Hal", "OOX.X.X..", "", "X", "won")},
	})
}

// TestServerFields checks the server fields that the block sets.
func TestServerFields(t *testing.T) {
	srv := game.NewServer()
	if srv.ReadTimeout != 5*time.Second {
		t.Errorf("ReadTimeout = %v, want 5s", srv.ReadTimeout)
	}
	if srv.WriteTimeout != 10*time.Second {
		t.Errorf("WriteTimeout = %v, want 10s", srv.WriteTimeout)
	}
	if srv.MaxHeaderBytes != 1<<16 {
		t.Errorf("MaxHeaderBytes = %d, want %d", srv.MaxHeaderBytes, 1<<16)
	}
	if srv.Handler == nil {
		t.Error("Handler is nil")
	}
}
