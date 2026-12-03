package rt

import "testing"

func TestLateinit(t *testing.T) {
	var l Lateinit[string]
	if l.IsSet() {
		t.Fatalf("a new Lateinit is set")
	}
	func() {
		defer func() {
			e, ok := recover().(UninitializedPropertyAccessException)
			if !ok {
				t.Fatalf("Get of an unset variable did not panic with UninitializedPropertyAccessException")
			}
			if got, want := e.Error(), "UninitializedPropertyAccessException: lateinit property config has not been initialized"; got != want {
				t.Errorf("message = %q, want %q", got, want)
			}
		}()
		l.Get("config")
	}()
	l.Set("a")
	if !l.IsSet() || l.Get("config") != "a" {
		t.Errorf("after Set: IsSet=%v value=%q", l.IsSet(), l.Get("config"))
	}
	l.Set("")
	if !l.IsSet() || l.Get("config") != "" {
		t.Errorf("an empty value is a value: IsSet=%v", l.IsSet())
	}
}
