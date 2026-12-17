package gin_sqlite_test

import (
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	"example.com/gin_sqlite/gen/app/store"
	"example.com/gin_sqlite/gen/app/web"
)

type todo struct {
	ID    int64  `json:"id"`
	Title string `json:"title"`
	Done  bool   `json:"done"`
}

type errBody struct {
	Error string `json:"error"`
}

func newServer(t *testing.T) *httptest.Server {
	t.Helper()
	db := store.OpenDb(":memory:")
	store.Migrate(db)
	srv := httptest.NewServer(web.NewRouter(store.NewTodoStore(db)))
	t.Cleanup(srv.Close)
	return srv
}

// do sends a request and decodes the JSON answer into out (when it is not nil).
func do(t *testing.T, srv *httptest.Server, method, path, body string, out any) *http.Response {
	t.Helper()
	req, err := http.NewRequest(method, srv.URL+path, strings.NewReader(body))
	if err != nil {
		t.Fatal(err)
	}
	req.Header.Set("Content-Type", "application/json")
	res, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	defer res.Body.Close()
	if out != nil {
		if err := json.NewDecoder(res.Body).Decode(out); err != nil {
			t.Fatalf("%s %s: decoding the body: %v", method, path, err)
		}
	}
	return res
}

func TestTodoFlow(t *testing.T) {
	srv := newServer(t)

	var empty []todo
	if res := do(t, srv, "GET", "/todos", "", &empty); res.StatusCode != 200 || len(empty) != 0 {
		t.Fatalf("empty list: %d %v", res.StatusCode, empty)
	}

	var created todo
	res := do(t, srv, "POST", "/todos", `{"title":"write tests"}`, &created)
	if res.StatusCode != 201 || created.ID != 1 || created.Title != "write tests" || created.Done {
		t.Fatalf("create: %d %+v", res.StatusCode, created)
	}
	do(t, srv, "POST", "/todos", `{"title":"ship it"}`, nil)

	var all []todo
	if res := do(t, srv, "GET", "/todos", "", &all); res.StatusCode != 200 || len(all) != 2 || all[1].Title != "ship it" {
		t.Fatalf("list: %d %+v", res.StatusCode, all)
	}

	var one todo
	if res := do(t, srv, "GET", "/todos/1", "", &one); res.StatusCode != 200 || one != created {
		t.Fatalf("get: %d %+v", res.StatusCode, one)
	}

	var updated todo
	if res := do(t, srv, "PATCH", "/todos/1", `{"done":true}`, &updated); res.StatusCode != 200 || !updated.Done || updated.Title != "write tests" {
		t.Fatalf("patch: %d %+v", res.StatusCode, updated)
	}

	if res := do(t, srv, "DELETE", "/todos/1", "", nil); res.StatusCode != 204 {
		t.Fatalf("delete: %d", res.StatusCode)
	}
	var gone errBody
	if res := do(t, srv, "GET", "/todos/1", "", &gone); res.StatusCode != 404 || gone.Error != "todo 1 not found" {
		t.Fatalf("get after delete: %d %+v", res.StatusCode, gone)
	}
	if res := do(t, srv, "DELETE", "/todos/1", "", &gone); res.StatusCode != 404 {
		t.Fatalf("second delete: %d", res.StatusCode)
	}
}

func TestBadRequests(t *testing.T) {
	srv := newServer(t)
	cases := []struct {
		name, method, path, body string
		status                   int
	}{
		{"missing title", "POST", "/todos", `{}`, 400},
		{"not json", "POST", "/todos", `nope`, 400},
		{"bad id", "GET", "/todos/abc", "", 400},
		{"patch without done", "PATCH", "/todos/1", `{}`, 400},
		{"patch unknown", "PATCH", "/todos/99", `{"done":true}`, 404},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			var e errBody
			if res := do(t, srv, c.method, c.path, c.body, &e); res.StatusCode != c.status || e.Error == "" {
				t.Fatalf("%d %+v, want %d with an error body", res.StatusCode, e, c.status)
			}
		})
	}
}

func TestMiddlewareCountsRequests(t *testing.T) {
	srv := newServer(t)
	do(t, srv, "GET", "/todos", "", nil)
	res := do(t, srv, "GET", "/todos", "", nil)
	if got := res.Header.Get("X-Request-Count"); got != "2" {
		t.Fatalf("X-Request-Count = %q, want 2", got)
	}
}

// TestXMLOfKotlinBuiltH: the handler answers c.XML with a Kotlin-built gin.H; encoding/xml encodes a map only through gin.H.MarshalXML (Q186).
// The nested H values (in an Any? value and in a List<H>) are gin.H as well (P-137, Q201): a plain map would fail with "unsupported type".
func TestXMLOfKotlinBuiltH(t *testing.T) {
	srv := newServer(t)
	do(t, srv, "POST", "/todos", `{"title":"write tests"}`, nil)
	res, err := http.Get(srv.URL + "/todos/1/xml")
	if err != nil {
		t.Fatal(err)
	}
	defer res.Body.Close()
	var sb strings.Builder
	if _, err := io.Copy(&sb, res.Body); err != nil {
		t.Fatal(err)
	}
	body := sb.String()
	if res.StatusCode != 200 || !strings.Contains(res.Header.Get("Content-Type"), "xml") {
		t.Fatalf("xml: %d %q %q", res.StatusCode, res.Header.Get("Content-Type"), body)
	}
	// the outer H and the three nested ones (meta, two list elements) are all <map> elements: a plain map would not encode at all (map order is random, so only the count is checked)
	if n := strings.Count(body, "<map>"); n != 4 {
		t.Fatalf("xml body %q has %d <map> elements, want 4", body, n)
	}
	for _, want := range []string{"<title>write tests</title>", "<done>false</done>", "<kind>meta</kind>", "<name>one</name>", "<name>two</name>"} {
		if !strings.Contains(body, want) {
			t.Fatalf("xml body %q lacks %s", body, want)
		}
	}
}

// P-235 (GK-073): a ByteArray written with exec(sql, bytes) is a BLOB and reads back with scan(ptr(ct)); scanned into an Any? it is a ByteArray.
func TestBlobRoundTrip(t *testing.T) {
	db := store.OpenDb(":memory:")
	tests := []struct {
		name string
		in   []int8
	}{
		{"text bytes", []int8{104, 105}},
		{"signed bytes", []int8{0, 1, -1, 127, -128}},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			data, kind := store.BlobRoundTrip(db, tc.in) // a Pair result is Go results (P-349)
			if kind != "blob" || fmt.Sprint(data) != fmt.Sprint(tc.in) {
				t.Fatalf("round trip = %v as %s, want %v as blob", data, kind, tc.in)
			}
			if n := store.BlobAsAny(db, tc.in); n != len(tc.in) {
				t.Fatalf("scanned into an Any?: %d, want %d", n, len(tc.in))
			}
		})
	}
}
