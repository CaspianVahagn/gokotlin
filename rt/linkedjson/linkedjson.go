// Package linkedjson lets encoding/json read and write a Kotlin LinkedHashMap and LinkedHashSet (`*rt.LinkedMap`, `*rt.LinkedSet`; P-506), in insertion order. It is
// imported for its init only.
package linkedjson

import (
	"bytes"
	"encoding"
	"encoding/json"
	"fmt"
	"reflect"
	"strconv"

	"github.com/CaspianVahagn/gokotlin/rt"
)

func init() {
	rt.SetJSONCodec(&rt.JSONCodec{Marshal: json.Marshal, Unmarshal: json.Unmarshal, Object: object, Key: keyName})
}

// keyName is the name that encoding/json gives the key of a Go map: the text of a string type, a TextMarshaler or an integer.
func keyName(key any) (string, error) {
	v := reflect.ValueOf(key)
	if v.Kind() == reflect.String {
		return v.String(), nil
	}
	if m, ok := key.(encoding.TextMarshaler); ok && (v.Kind() != reflect.Pointer || !v.IsNil()) {
		text, err := m.MarshalText()
		return string(text), err
	}
	switch {
	case v.CanInt():
		return strconv.FormatInt(v.Int(), 10), nil
	case v.CanUint():
		return strconv.FormatUint(v.Uint(), 10), nil
	}
	return "", fmt.Errorf("json: a map key of type %T has no JSON name", key)
}

// object walks the JSON object in data; `null` is an empty one, as it is for a Go map.
func object(data []byte, newKey func() any, put func(key any, value []byte) error) error {
	d := json.NewDecoder(bytes.NewReader(data))
	t, err := d.Token()
	if err != nil || t == nil {
		return err
	}
	if t != json.Delim('{') {
		return fmt.Errorf("json: cannot unmarshal %.20s into a LinkedHashMap: an object is needed", data)
	}
	for d.More() {
		name, err := d.Token()
		if err != nil {
			return err
		}
		key := newKey()
		if err := setKey(key, name.(string)); err != nil {
			return err
		}
		var value json.RawMessage
		if err := d.Decode(&value); err != nil {
			return err
		}
		if err := put(key, value); err != nil {
			return err
		}
	}
	return nil
}

// setKey stores the key called name where key points to.
func setKey(key any, name string) error {
	v := reflect.ValueOf(key).Elem()
	if u, ok := key.(encoding.TextUnmarshaler); ok && v.Kind() != reflect.String {
		return u.UnmarshalText([]byte(name))
	}
	switch {
	case v.Kind() == reflect.String:
		v.SetString(name)
		return nil
	case v.CanInt():
		n, err := strconv.ParseInt(name, 10, 64)
		if err != nil || v.OverflowInt(n) {
			return &json.UnmarshalTypeError{Value: "number " + name, Type: v.Type()}
		}
		v.SetInt(n)
		return nil
	case v.CanUint():
		n, err := strconv.ParseUint(name, 10, 64)
		if err != nil || v.OverflowUint(n) {
			return &json.UnmarshalTypeError{Value: "number " + name, Type: v.Type()}
		}
		v.SetUint(n)
		return nil
	}
	return &json.UnmarshalTypeError{Value: "object", Type: v.Type()}
}
