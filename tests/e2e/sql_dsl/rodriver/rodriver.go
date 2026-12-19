// Package rodriver wraps a database/sql driver whose BeginTx ignores TxOptions.ReadOnly (modernc.org/sqlite does) so that a read-only
// transaction is one, as the PostgreSQL and MySQL drivers make it: `PRAGMA query_only = 1` while the transaction runs. Test support for
// P-407 (e2e sql_dsl: a write inside readTransaction fails with the driver's error).
package rodriver

import (
	"context"
	"database/sql"
	"database/sql/driver"
	"errors"
)

// Open opens dsn with the registered driver driverName and wraps its connections.
func Open(driverName, dsn string) (*sql.DB, error) {
	db, err := sql.Open(driverName, dsn)
	if err != nil {
		return nil, err
	}
	d := db.Driver()
	if err := db.Close(); err != nil {
		return nil, err
	}
	return sql.OpenDB(connector{d: d, dsn: dsn}), nil
}

type connector struct {
	d   driver.Driver
	dsn string
}

func (c connector) Connect(context.Context) (driver.Conn, error) {
	inner, err := c.d.Open(c.dsn)
	if err != nil {
		return nil, err
	}
	return &conn{Conn: inner}, nil
}

func (c connector) Driver() driver.Driver { return c.d }

type conn struct{ driver.Conn }

var errUnsupported = errors.New("rodriver: the wrapped driver lacks ExecerContext, QueryerContext or ConnBeginTx")

func (c *conn) pragma(on bool) error {
	q := "PRAGMA query_only = 0"
	if on {
		q = "PRAGMA query_only = 1"
	}
	_, err := c.ExecContext(context.Background(), q, nil)
	return err
}

// BeginTx starts the wrapped driver's transaction; a read-only one runs with query_only on.
func (c *conn) BeginTx(ctx context.Context, opts driver.TxOptions) (driver.Tx, error) {
	b, ok := c.Conn.(driver.ConnBeginTx)
	if !ok {
		return nil, errUnsupported
	}
	if !opts.ReadOnly {
		return b.BeginTx(ctx, opts)
	}
	if err := c.pragma(true); err != nil {
		return nil, err
	}
	t, err := b.BeginTx(ctx, opts)
	if err != nil {
		_ = c.pragma(false)
		return nil, err
	}
	return &tx{Tx: t, c: c}, nil
}

// ExecContext forwards to the wrapped driver.
func (c *conn) ExecContext(ctx context.Context, query string, args []driver.NamedValue) (driver.Result, error) {
	e, ok := c.Conn.(driver.ExecerContext)
	if !ok {
		return nil, errUnsupported
	}
	return e.ExecContext(ctx, query, args)
}

// QueryContext forwards to the wrapped driver.
func (c *conn) QueryContext(ctx context.Context, query string, args []driver.NamedValue) (driver.Rows, error) {
	q, ok := c.Conn.(driver.QueryerContext)
	if !ok {
		return nil, errUnsupported
	}
	return q.QueryContext(ctx, query, args)
}

// CheckNamedValue lets the wrapped driver convert the arguments as it does without the wrapper.
func (c *conn) CheckNamedValue(nv *driver.NamedValue) error {
	if ch, ok := c.Conn.(driver.NamedValueChecker); ok {
		return ch.CheckNamedValue(nv)
	}
	return driver.ErrSkip
}

type tx struct {
	driver.Tx
	c *conn
}

// Commit commits and turns query_only off again.
func (t *tx) Commit() error {
	err := t.Tx.Commit()
	if perr := t.c.pragma(false); err == nil {
		err = perr
	}
	return err
}

// Rollback rolls back and turns query_only off again.
func (t *tx) Rollback() error {
	err := t.Tx.Rollback()
	if perr := t.c.pragma(false); err == nil {
		err = perr
	}
	return err
}
