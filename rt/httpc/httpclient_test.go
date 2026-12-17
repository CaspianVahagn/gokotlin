package httpc

import (
	"context"
	"errors"
	"io"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"
)

func TestJoinURL(t *testing.T) {
	for _, c := range []struct{ base, path, want string }{
		{"http://h", "/a", "http://h/a"},
		{"http://h/", "/a", "http://h/a"},
		{"http://h/", "a", "http://h/a"},
		{"http://h/api", "a/b", "http://h/api/a/b"},
		{"http://h", "", "http://h"},
		{"", "/a", "/a"},
		{"http://h", "https://o/x", "https://o/x"},
	} {
		if got := JoinURL(c.base, c.path); got != c.want {
			t.Errorf("JoinURL(%q, %q) = %q, want %q", c.base, c.path, got, c.want)
		}
	}
}

func TestHTTPClientDo(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/echo":
			b, _ := io.ReadAll(r.Body)
			w.Header().Set("X-Type", r.Header.Get("Content-Type"))
			w.Write(b)
		case "/slow":
			time.Sleep(300 * time.Millisecond)
		default:
			http.Error(w, "nope", http.StatusNotFound)
		}
	}))
	defer srv.Close()
	c := &HTTPClient{BaseURL: srv.URL + "/"}
	resp, err := c.Do(context.Background(), "POST", "echo", strings.NewReader("hi"), "text/x")
	if err != nil {
		t.Fatal(err)
	}
	b, _ := io.ReadAll(resp.Body)
	resp.Body.Close()
	if string(b) != "hi" || resp.Header.Get("X-Type") != "text/x" {
		t.Errorf("got %q %q", b, resp.Header.Get("X-Type"))
	}
	_, err = c.Do(context.Background(), "GET", "/missing", nil, "")
	var se *HTTPStatusError
	if !errors.As(err, &se) || se.Status != 404 || se.Body != "nope" || !strings.Contains(err.Error(), "404 Not Found") {
		t.Errorf("status error: %v", err)
	}
	c.Timeout = 50 * time.Millisecond
	if _, err = c.Do(context.Background(), "GET", "/slow", nil, ""); err == nil {
		t.Error("expected a timeout")
	}
}

// The requests of one timeout share their http.Client (P-357); a changed Timeout applies from the next request on, and both kinds of request still work.
func TestHTTPClientSharesClientPerTimeout(t *testing.T) {
	if sharedClient(time.Second) != sharedClient(time.Second) {
		t.Fatal("two requests with the same timeout must share one http.Client")
	}
	if sharedClient(time.Second) == sharedClient(2*time.Second) {
		t.Fatal("clients of different timeouts must differ")
	}
	if got := sharedClient(2 * time.Second).Timeout; got != 2*time.Second {
		t.Fatalf("client timeout = %v, want 2s", got)
	}
}

func TestHTTPClientChangedTimeoutApplies(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		time.Sleep(300 * time.Millisecond)
	}))
	defer srv.Close()
	c := &HTTPClient{BaseURL: srv.URL}
	resp, err := c.Do(context.Background(), "GET", "/", nil, "")
	if err != nil {
		t.Fatalf("no timeout: %v", err)
	}
	resp.Body.Close()
	c.Timeout = 50 * time.Millisecond
	if _, err = c.Do(context.Background(), "GET", "/", nil, ""); err == nil {
		t.Fatal("the changed timeout must apply to the next request")
	}
}
