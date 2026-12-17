package rt

import (
	"sync"
	"testing"
)

func TestMutexIsLocked(t *testing.T) {
	tests := []struct {
		name   string
		locked bool
		want   bool
	}{
		{name: "free", locked: false, want: false},
		{name: "held", locked: true, want: true},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			var m sync.Mutex
			if tc.locked {
				m.Lock()
				defer m.Unlock()
			}
			if got := MutexIsLocked(&m); got != tc.want {
				t.Fatalf("MutexIsLocked = %v, want %v", got, tc.want)
			}
			if tc.locked {
				return
			}
			// the probe must not leave the lock taken
			if !m.TryLock() {
				t.Fatal("MutexIsLocked left the lock held")
			}
			m.Unlock()
		})
	}
}

func TestNewMutexLocked(t *testing.T) {
	tests := []struct {
		name   string
		locked bool
	}{
		{name: "free", locked: false},
		{name: "held", locked: true},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := MutexIsLocked(NewMutexLocked(tc.locked)); got != tc.locked {
				t.Fatalf("MutexIsLocked(NewMutexLocked(%v)) = %v", tc.locked, got)
			}
		})
	}
}
