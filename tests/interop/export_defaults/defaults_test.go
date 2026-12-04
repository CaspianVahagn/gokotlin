package defaults_test

import (
	"strings"
	"testing"

	"example.com/export_defaults/gen/core"
)

// A Go consumer calls the full function and the variants of @GoOverloads; the results are those of the Kotlin calls.
func TestVariantsEqualKotlin(t *testing.T) {
	if got := core.ParseUser("abc", true); got != 6 {
		t.Errorf("ParseUser(abc, true) = %d", got)
	}
	if got := core.ParseUser1("abc"); got != 3 {
		t.Errorf("ParseUser1(abc) = %d", got)
	}
	if got := core.Scale(2, 4); got != 8 {
		t.Errorf("Scale = %d", got)
	}
	if got := core.String_shout("hi", 3, "?"); got != "HIHIHI?" {
		t.Errorf("String_shout = %q", got)
	}
	if got := core.String_shout2("hi", 1); got != "HI!" {
		t.Errorf("String_shout2 = %q", got)
	}
	if got := core.String_shout1("hi"); got != "HIHI!" {
		t.Errorf("String_shout1 = %q", got)
	}
	c := core.NewCounter(0)
	if got := c.Add(2, 3) + c.Add1(1) + c.Add0(); got != 6+7+8 {
		t.Errorf("Counter = %d", got)
	}
}

// A default expression that has an effect runs once per call, in order, only when the call leaves it out.
func TestDefaultsRunInOrder(t *testing.T) {
	tests := []struct {
		name string
		call func() string
		want string
		log  string
	}{
		{"full", func() string { return core.Configure("a", 9000, true, 2) }, "a:9000:true:2", ""},
		{"three of four", func() string { return core.Configure3("a", 9000, true) }, "a:9000:true:9", "retries;"},
		{"two of four", func() string { return core.Configure2("a", 9000) }, "a:9000:false:9", "tls;retries;"},
		{"one of four", func() string { return core.Configure1("a") }, "a:8080:false:8", "port;tls;retries;"},
		{"twice", func() string { return core.Configure1("a") + core.Configure1("b") }, "a:8080:false:8b:8080:false:8", "port;tls;retries;port;tls;retries;"},
		{"kotlin", core.ViaKotlin, "k:8080:false:8|k:1:false:0", "port;tls;retries;tls;retries;"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			core.Log = ""
			if got := tt.call(); got != tt.want {
				t.Errorf("result %q, want %q", got, tt.want)
			}
			if core.Log != tt.log {
				t.Errorf("defaults ran as %q, want %q", core.Log, tt.log)
			}
		})
	}
}

// The method variant evaluates the default of the omitted parameter on every call.
func TestMethodDefaultsHaveEffects(t *testing.T) {
	core.Log = ""
	c := core.NewCounter(0)
	c.Add0()
	c.Add0()
	c.Add1(5)
	if core.Log != "by;by;" || c.N != 7 {
		t.Errorf("log %q, n %d", core.Log, c.N)
	}
}

// A @Throws function has the wrapper in its variants too.
func TestThrowsVariant(t *testing.T) {
	if v, err := core.Divide(8, 2); v != 4 || err != nil {
		t.Errorf("Divide = %d, %v", v, err)
	}
	if v, err := core.Divide1(9); v != 9 || err != nil {
		t.Errorf("Divide1 = %d, %v", v, err)
	}
	if _, err := core.Divide(1, 0); err == nil || !strings.Contains(err.Error(), "division by zero") {
		t.Errorf("Divide(1, 0) = %v", err)
	}
}

// P-81: the constructor variants equal the Kotlin construction with defaults, and the effectful defaults run once per call.
func TestConstructorVariants(t *testing.T) {
	tests := []struct {
		name string
		call func() string
		want string
		log  string
	}{
		{"full", func() string { return core.NewConfig("a", 9000, true).Describe() }, "a:9000:true", ""},
		{"two of three", func() string { return core.NewConfig2("a", 9000).Describe() }, "a:9000:false", "ctls;"},
		{"one of three", func() string { return core.NewConfig1("a").Describe() }, "a:80:false", "cport;ctls;"},
		{"twice", func() string { return core.NewConfig1("a").Describe() + core.NewConfig1("b").Describe() }, "a:80:falseb:80:false", "cport;ctls;cport;ctls;"},
		{"named full", func() string { return core.NewSrv("h", 2).Describe() }, "h:2", ""},
		{"named variant", func() string { return core.NewSrv1("h").Describe() }, "h:4", "workers;"},
		{"kotlin", core.ConfigViaKotlin, "k:80:false|k:1:false", "cport;ctls;ctls;"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			core.Log = ""
			if got := tt.call(); got != tt.want {
				t.Errorf("result %q, want %q", got, tt.want)
			}
			if core.Log != tt.log {
				t.Errorf("defaults ran as %q, want %q", core.Log, tt.log)
			}
		})
	}
}
