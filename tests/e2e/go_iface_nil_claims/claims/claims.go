// Package claims has the shape of golang-jwt's claims (P-315, RW-03): an interface whose methods return (*NumericDate, error), where (nil, nil) means that
// the claim is not there, and a validator that checks the results with == nil, as jwt.Validator does.
package claims

import (
	"errors"
	"fmt"
)

// NumericDate is a time in seconds.
type NumericDate struct {
	Unix int64
}

// NewNumericDate makes a NumericDate.
func NewNumericDate(unix int64) *NumericDate { return &NumericDate{Unix: unix} }

// Claims is what a token carries, as jwt.Claims.
type Claims interface {
	GetExpirationTime() (*NumericDate, error)
	GetNotBefore() (*NumericDate, error)
	GetIssuer() (string, error)
	// GetWindow returns the not-before and expiration times at once; either can be nil.
	GetWindow() (*NumericDate, *NumericDate)
}

var (
	// ErrTokenExpired is the error of an expired token.
	ErrTokenExpired = errors.New("token is expired")
	// ErrTokenNotValidYet is the error of a token used before its nbf.
	ErrTokenNotValidYet = errors.New("token is not valid yet")
	// ErrTokenRequiredClaimMissing is the error of a missing claim that the validator requires.
	ErrTokenRequiredClaimMissing = errors.New("token is missing required claim")
)

// Validator checks claims at a time, as jwt.Validator.
type Validator struct {
	Now        int64
	RequireExp bool
}

// Validate checks the expiration and not-before times of c: a nil time is a claim that is not there.
func (v *Validator) Validate(c Claims) error {
	exp, err := c.GetExpirationTime()
	if err != nil {
		return fmt.Errorf("exp: %w", err)
	}
	if exp == nil {
		if v.RequireExp {
			return fmt.Errorf("%w: exp claim is required", ErrTokenRequiredClaimMissing)
		}
	} else if v.Now >= exp.Unix {
		return ErrTokenExpired
	}
	nbf, err := c.GetNotBefore()
	if err != nil {
		return fmt.Errorf("nbf: %w", err)
	}
	if nbf != nil && v.Now < nbf.Unix {
		return ErrTokenNotValidYet
	}
	return nil
}

// Describe tells what Go sees of each claim.
func Describe(c Claims) string {
	exp, err := c.GetExpirationTime()
	nbf, _ := c.GetNotBefore()
	iss, _ := c.GetIssuer()
	from, to := c.GetWindow()
	return fmt.Sprintf("exp=%s err=%v nbf=%s iss=%q window=%s..%s", show(exp), err, show(nbf), iss, show(from), show(to))
}

func show(d *NumericDate) string {
	if d == nil {
		return "nil"
	}
	return fmt.Sprint(d.Unix)
}

// Registered is Go's implementation, as jwt.RegisteredClaims.
type Registered struct {
	ExpiresAt *NumericDate
	NotBefore *NumericDate
	Issuer    string
}

// GetExpirationTime implements the Claims interface.
func (r Registered) GetExpirationTime() (*NumericDate, error) { return r.ExpiresAt, nil }

// GetNotBefore implements the Claims interface.
func (r Registered) GetNotBefore() (*NumericDate, error) { return r.NotBefore, nil }

// GetIssuer implements the Claims interface.
func (r Registered) GetIssuer() (string, error) { return r.Issuer, nil }

// GetWindow implements the Claims interface.
func (r Registered) GetWindow() (*NumericDate, *NumericDate) { return r.NotBefore, r.ExpiresAt }
