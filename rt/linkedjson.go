package rt

import "errors"

// JSONCodec is what a LinkedMap, a LinkedSet and their HashMap and HashSet forms need of encoding/json (P-506). The package rt/linkedjson sets it: rt itself does not import
// encoding/json, which would make every program larger. The compiler imports rt/linkedjson where a program has a linked collection and uses encoding/json.
type JSONCodec struct {
	Marshal   func(v any) ([]byte, error)
	Unmarshal func(data []byte, into any) error
	// Object gives the entries of the JSON object in data to put, in their order, each key converted to the type that newKey points to.
	Object func(data []byte, newKey func() any, put func(key any, value []byte) error) error
	// Key is the name of key in a JSON object, as encoding/json writes the key of a Go map.
	Key func(key any) (string, error)
}

var jsonCodec *JSONCodec

// SetJSONCodec is called by the init of rt/linkedjson.
func SetJSONCodec(c *JSONCodec) { jsonCodec = c }

var errNoJSONCodec = errors.New("a LinkedHashMap or LinkedHashSet, or a Map or Set of keys with an equals of their own, needs the package github.com/CaspianVahagn/gokotlin/rt/linkedjson " +
	"for encoding/json: write @file:GoBlankImport(\"github.com/CaspianVahagn/gokotlin/rt/linkedjson\"), or pass a copy (toMap(), toList())")

// marshalJSON is the JSON object of the entries, in insertion order.
func (o *orderedEntries[K, V]) marshalJSON() ([]byte, error) {
	if jsonCodec == nil {
		return nil, errNoJSONCodec
	}
	out := []byte{'{'}
	for k, v := range o.All() {
		name, err := jsonCodec.Key(k)
		if err != nil {
			return nil, err
		}
		key, err := jsonCodec.Marshal(name)
		if err != nil {
			return nil, err
		}
		value, err := jsonCodec.Marshal(v)
		if err != nil {
			return nil, err
		}
		if len(out) > 1 {
			out = append(out, ',')
		}
		out = append(append(append(out, key...), ':'), value...)
	}
	return append(out, '}'), nil
}

// unmarshalMap puts the members of the JSON object data into a map, in their order; those that are there already stay, as in a Go map.
func unmarshalMap[K, V any](data []byte, put func(K, V)) error {
	if jsonCodec == nil {
		return errNoJSONCodec
	}
	return jsonCodec.Object(data, func() any { return new(K) }, func(key any, value []byte) error {
		var v V
		if err := jsonCodec.Unmarshal(value, &v); err != nil {
			return err
		}
		put(*key.(*K), v)
		return nil
	})
}

// marshalElements is the JSON array of the elements of a set, in insertion order.
func marshalElements[E any](o *orderedEntries[E, struct{}]) ([]byte, error) {
	if jsonCodec == nil {
		return nil, errNoJSONCodec
	}
	elements := make([]E, 0, o.n)
	for e := range o.keys() {
		elements = append(elements, e)
	}
	return jsonCodec.Marshal(elements)
}

func unmarshalElements[E any](data []byte, add func(E) bool) error {
	if jsonCodec == nil {
		return errNoJSONCodec
	}
	var elements []E
	if err := jsonCodec.Unmarshal(data, &elements); err != nil {
		return err
	}
	for _, e := range elements {
		add(e)
	}
	return nil
}

// MarshalJSON is the JSON object of the map, its members in insertion order.
func (m *LinkedMap[K, V]) MarshalJSON() ([]byte, error) { return m.marshalJSON() }

// UnmarshalJSON puts the members of a JSON object into the map, in their order.
func (m *LinkedMap[K, V]) UnmarshalJSON(data []byte) error { return unmarshalMap(data, m.Put) }

// MarshalJSON is the JSON object of the map; a key that has no form as a name is an error, as it is for a Go map.
func (m *HashMap[K, V]) MarshalJSON() ([]byte, error) { return m.marshalJSON() }

// UnmarshalJSON puts the members of a JSON object into the map, in their order.
func (m *HashMap[K, V]) UnmarshalJSON(data []byte) error { return unmarshalMap(data, m.Put) }

// MarshalJSON is the JSON array of the elements, in insertion order.
func (s *LinkedSet[E]) MarshalJSON() ([]byte, error) { return marshalElements(&s.m.orderedEntries) }

// UnmarshalJSON adds the elements of a JSON array.
func (s *LinkedSet[E]) UnmarshalJSON(data []byte) error { return unmarshalElements(data, s.Add) }

// MarshalJSON is the JSON array of the elements, in insertion order.
func (s *HashSet[E]) MarshalJSON() ([]byte, error) { return marshalElements(&s.m.orderedEntries) }

// UnmarshalJSON adds the elements of a JSON array.
func (s *HashSet[E]) UnmarshalJSON(data []byte) error { return unmarshalElements(data, s.Add) }
