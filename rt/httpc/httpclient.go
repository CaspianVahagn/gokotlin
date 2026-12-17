package httpc

import (
	"context"
	"fmt"
	"io"
	"net/http"
	"strings"
	"sync"
	"time"
)

// HTTPClient is the receiver of `gokotlin.http.client { }` (P-292, spec 08): a base URL and a timeout around net/http. It exists as a Go type because the
// extension sources are all-inline (ADR-0038) and a Kotlin class would emit Go of its own into every program; the zero value is a usable client without a
// base URL and without a timeout. The requests go through http.DefaultTransport, so connections are shared with every other zero-config client.
type HTTPClient struct {
	BaseURL string
	Timeout time.Duration
}

// HTTPStatusError is the error of a response with a status outside 200..299. It is a Go error (a Kotlin program sees it as the `GoError` that wraps it, and reads
// `e.httpStatus`); Body is the start of the response body (at most 4 KiB).
type HTTPStatusError struct {
	Status int
	Method string
	URL    string
	Body   string
}

func (e *HTTPStatusError) Error() string {
	s := fmt.Sprintf("%s %s: status %d", e.Method, e.URL, e.Status)
	if t := http.StatusText(e.Status); t != "" {
		s = fmt.Sprintf("%s %s: %d %s", e.Method, e.URL, e.Status, t)
	}
	if e.Body != "" {
		s += ": " + e.Body
	}
	return s
}

// JoinURL joins a base URL and a path with exactly one slash between them; a path that is an absolute URL (http:// or https://) is returned as it is.
func JoinURL(base, path string) string {
	if strings.HasPrefix(path, "http://") || strings.HasPrefix(path, "https://") || base == "" {
		return path
	}
	if path == "" {
		return base
	}
	return strings.TrimRight(base, "/") + "/" + strings.TrimLeft(path, "/")
}

// clients holds one http.Client per timeout value: a request reuses the client of its timeout instead of making one (P-357). The key is the Timeout
// read at each request, so a changed Timeout field applies from the next request on; a client has no state beyond its Timeout, so sharing is safe. The
// map grows only with the distinct timeouts a program uses.
var clients = struct {
	sync.Mutex
	byTimeout map[time.Duration]*http.Client
}{byTimeout: map[time.Duration]*http.Client{}}

// sharedClient is the http.Client with timeout d, made on first use.
func sharedClient(d time.Duration) *http.Client {
	clients.Lock()
	defer clients.Unlock()
	c, ok := clients.byTimeout[d]
	if !ok {
		c = &http.Client{Timeout: d}
		clients.byTimeout[d] = c
	}
	return c
}

// Do sends the request and returns the response of a 2xx status; the caller closes its body. Any other status closes the body and returns a *HTTPStatusError.
// contentType is set when it is not empty. The timeout covers the whole exchange including reading the body, as http.Client.Timeout does. The client of the request is shared by
// the requests with the same Timeout (sharedClient), so a changed Timeout applies from the next request on.
func (c *HTTPClient) Do(ctx context.Context, method, path string, body io.Reader, contentType string) (*http.Response, error) {
	url := JoinURL(c.BaseURL, path)
	req, err := http.NewRequestWithContext(ctx, method, url, body)
	if err != nil {
		return nil, err
	}
	if contentType != "" {
		req.Header.Set("Content-Type", contentType)
	}
	resp, err := sharedClient(c.Timeout).Do(req)
	if err != nil {
		return nil, err
	}
	if resp.StatusCode < 200 || resp.StatusCode > 299 {
		snippet, _ := io.ReadAll(io.LimitReader(resp.Body, 4096))
		resp.Body.Close()
		return nil, &HTTPStatusError{Status: resp.StatusCode, Method: method, URL: url, Body: strings.TrimSpace(string(snippet))}
	}
	return resp, nil
}

// Fetch is Do followed by reading the whole body: the bytes of a 2xx response. The body is closed here on every way out (a release only, the error of the
// close is dropped).
func (c *HTTPClient) Fetch(ctx context.Context, method, path string, body io.Reader, contentType string) ([]byte, error) {
	resp, err := c.Do(ctx, method, path, body, contentType)
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()
	return io.ReadAll(resp.Body)
}
