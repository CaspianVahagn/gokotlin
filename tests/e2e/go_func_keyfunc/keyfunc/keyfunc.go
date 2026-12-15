// Package keyfunc has the shape of golang-jwt's key lookup (P-314): a named func type with the results (any, error) that the parser calls to get the
// key of a token, the parse functions that take it (one before variadic options, as jwt.ParseWithClaims), a field of it, and Go functions that make one.
package keyfunc

import (
	"crypto/hmac"
	"crypto/sha256"
	"encoding/hex"
	"errors"
	"fmt"
	"strings"
)

// Token is a parsed token: "kid.payload.signature".
type Token struct {
	Raw   string
	Kid   string
	Valid bool
}

// Claims is filled from the payload of a valid token.
type Claims struct {
	Sub string
}

// Keyfunc returns the key that verifies the token, as jwt.Keyfunc.
type Keyfunc func(*Token) (any, error)

// ParserOption changes a Parser.
type ParserOption func(*Parser)

// Parser parses with its KeyFunc.
type Parser struct {
	KeyFunc Keyfunc
	Strict  bool
}

var (
	// ErrTokenUnverifiable wraps every error of the key lookup.
	ErrTokenUnverifiable = errors.New("token is unverifiable")
	// ErrSignatureInvalid is the error of a signature that does not match.
	ErrSignatureInvalid = errors.New("signature is invalid")
	// ErrUnknownKid is what a Keyfunc may return for a key id it does not know.
	ErrUnknownKid = errors.New("unknown kid")
)

// WithStrict makes the parser strict.
func WithStrict() ParserOption { return func(p *Parser) { p.Strict = true } }

// Sign makes the token of kid and payload, signed with HMAC-SHA256 under key.
func Sign(kid, payload string, key []byte) string {
	mac := hmac.New(sha256.New, key)
	mac.Write([]byte(kid + "." + payload))
	return kid + "." + payload + "." + hex.EncodeToString(mac.Sum(nil))
}

// ParseWithClaims checks the signature of s with the key that keyFunc returns and fills claims.
func ParseWithClaims(s string, claims *Claims, keyFunc Keyfunc, options ...ParserOption) (*Token, error) {
	p := &Parser{KeyFunc: keyFunc}
	for _, o := range options {
		o(p)
	}
	return p.ParseWithClaims(s, claims)
}

// Parse is ParseWithClaims without claims and options; the Keyfunc is the last parameter.
func Parse(s string, keyFunc Keyfunc) (*Token, error) {
	return ParseWithClaims(s, &Claims{}, keyFunc)
}

// NewParser is a parser without a KeyFunc.
func NewParser(options ...ParserOption) *Parser {
	p := &Parser{}
	for _, o := range options {
		o(p)
	}
	return p
}

// ParseWithClaims parses with the parser's KeyFunc.
func (p *Parser) ParseWithClaims(s string, claims *Claims) (*Token, error) {
	parts := strings.Split(s, ".")
	if len(parts) != 3 {
		return nil, errors.New("malformed token")
	}
	t := &Token{Raw: s, Kid: parts[0]}
	if p.KeyFunc == nil {
		return t, fmt.Errorf("%w: no Keyfunc was provided", ErrTokenUnverifiable)
	}
	key, err := p.KeyFunc(t)
	if err != nil {
		return t, fmt.Errorf("%w: error while executing keyfunc: %w", ErrTokenUnverifiable, err)
	}
	if key == nil {
		return t, fmt.Errorf("%w: the key is nil", ErrTokenUnverifiable)
	}
	b, ok := key.([]byte)
	if !ok {
		return t, fmt.Errorf("%w: key is of invalid type %T", ErrTokenUnverifiable, key)
	}
	mac := hmac.New(sha256.New, b)
	mac.Write([]byte(parts[0] + "." + parts[1]))
	sig, err := hex.DecodeString(parts[2])
	if err != nil || !hmac.Equal(sig, mac.Sum(nil)) {
		return t, ErrSignatureInvalid
	}
	claims.Sub = parts[1]
	t.Valid = true
	return t, nil
}

// StaticKey is a Keyfunc that Go makes: it always returns key.
func StaticKey(key []byte) Keyfunc { return func(*Token) (any, error) { return key, nil } }

// Rejecting is a Keyfunc that always fails with msg.
func Rejecting(msg string) Keyfunc { return func(*Token) (any, error) { return nil, errors.New(msg) } }
