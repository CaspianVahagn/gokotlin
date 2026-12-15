// Package claims has the shape of golang-jwt's MapClaims (P-316, RW-01): a defined map type with methods that read it, the Claims interface it
// satisfies, a token that holds it as that interface, and Go functions that take and return it. A defined slice type with a method as well.
package claims

import (
	"errors"
	"fmt"
	"sort"
	"strings"
)

// Claims is what a token carries, as jwt.Claims.
type Claims interface {
	GetSubject() (string, error)
}

// MapClaims is the map form of the claims, as jwt.MapClaims.
type MapClaims map[string]any

// GetSubject reads the "sub" claim, as jwt.MapClaims.GetSubject.
func (m MapClaims) GetSubject() (string, error) {
	v, ok := m["sub"]
	if !ok {
		return "", nil
	}
	s, ok := v.(string)
	if !ok {
		return "", errors.New("sub is invalid")
	}
	return s, nil
}

// Token holds its claims as the interface, as jwt.Token.
type Token struct {
	Claims Claims
}

// NewWithClaims makes a token of claims, as jwt.NewWithClaims.
func NewWithClaims(c Claims) *Token { return &Token{Claims: c} }

// Describe writes the claims in key order with the Go type of each value.
func Describe(m MapClaims) string {
	keys := make([]string, 0, len(m))
	for k := range m {
		keys = append(keys, k)
	}
	sort.Strings(keys)
	parts := make([]string, 0, len(keys))
	for _, k := range keys {
		parts = append(parts, fmt.Sprintf("%s=%v(%T)", k, m[k], m[k]))
	}
	return strings.Join(parts, " ")
}

// Subject calls the method through the interface.
func Subject(c Claims) string {
	s, err := c.GetSubject()
	if err != nil {
		return "error: " + err.Error()
	}
	return s
}

// Parse makes the claims of "k=v;k=v" (all values strings), as a parser hands them out.
func Parse(s string) MapClaims {
	m := MapClaims{}
	for _, kv := range strings.Split(s, ";") {
		k, v, _ := strings.Cut(kv, "=")
		m[k] = v
	}
	return m
}

// Stamp writes the claim "iat" into m, in place.
func Stamp(m MapClaims, at int64) { m["iat"] = at }

// Scopes is a defined slice type with a method, as a list of granted scopes.
type Scopes []string

// Has reports whether s holds scope.
func (s Scopes) Has(scope string) bool {
	for _, x := range s {
		if x == scope {
			return true
		}
	}
	return false
}

// ParseScopes splits a space separated list.
func ParseScopes(s string) Scopes { return Scopes(strings.Fields(s)) }

// JoinScopes writes the scopes back.
func JoinScopes(s Scopes) string { return strings.Join(s, " ") }

// Counts is a defined map type of plain values.
type Counts map[string]int

// Total adds up the counts.
func (c Counts) Total() int {
	t := 0
	for _, n := range c {
		t += n
	}
	return t
}
