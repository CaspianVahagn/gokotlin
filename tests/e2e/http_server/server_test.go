package httpserver_test

import (
	"io"
	"net"
	"net/http"
	"net/http/httptest"
	"testing"

	"example.com/http_server/gen/server"
)

func TestHello(t *testing.T) {
	srv := httptest.NewServer(server.NewMux()) // ephemeral port
	defer srv.Close()

	res, err := http.Get(srv.URL + "/hello")
	if err != nil {
		t.Fatal(err)
	}
	defer res.Body.Close()
	body, _ := io.ReadAll(res.Body)
	if res.StatusCode != 200 || string(body) != "hello GET" {
		t.Fatalf("got %d %q, want 200 \"hello GET\"", res.StatusCode, body)
	}
	if ct := res.Header.Get("Content-Type"); ct != "text/plain" {
		t.Fatalf("Content-Type = %q", ct)
	}
}

func TestNotFound(t *testing.T) {
	srv := httptest.NewServer(server.NewMux())
	defer srv.Close()
	res, err := http.Get(srv.URL + "/nope")
	if err != nil {
		t.Fatal(err)
	}
	res.Body.Close()
	if res.StatusCode != 404 {
		t.Fatalf("status %d, want 404", res.StatusCode)
	}
}

// A real listener on a free port, as http.listenAndServe would use it.
func TestServeOnFreePort(t *testing.T) {
	l, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	s := &http.Server{Handler: server.NewMux()}
	go s.Serve(l)
	defer s.Close()
	res, err := http.Post("http://"+l.Addr().String()+"/hello", "text/plain", nil)
	if err != nil {
		t.Fatal(err)
	}
	defer res.Body.Close()
	body, _ := io.ReadAll(res.Body)
	if string(body) != "hello POST" {
		t.Fatalf("body %q", body)
	}
}
