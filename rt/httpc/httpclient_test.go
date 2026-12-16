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
