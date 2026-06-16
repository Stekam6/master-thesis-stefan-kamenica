package staticDetection.cache;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CacheMissTrackerTest {

    @BeforeEach
    void clear() {
        CacheMissTracker.reset();
    }

    @Test
    void initiallyEmpty() {
        assertEquals(0, CacheMissTracker.totalCount());
        assertTrue(CacheMissTracker.drainPending().isEmpty());
        assertTrue(CacheMissTracker.snapshotAll().isEmpty());
    }

    @Test
    void recordAddsToPendingAndAll() {
        CacheMissTracker.record("maven", "org.foo:bar", "1.2.3");
        CacheMissTracker.record("npm", "lodash", "4.17.21");

        assertEquals(2, CacheMissTracker.totalCount());
        List<CacheMissTracker.Miss> pending = CacheMissTracker.drainPending();
        assertEquals(2, pending.size());
        assertEquals("maven", pending.get(0).registry());
        assertEquals("org.foo:bar", pending.get(0).dependency());
        assertEquals("1.2.3", pending.get(0).version());
        assertEquals("npm lodash@4.17.21", pending.get(1).toString());
    }

    @Test
    void drainPendingClearsBufferButKeepsTotal() {
        CacheMissTracker.record("maven", "a:b", "1");
        CacheMissTracker.drainPending();
        CacheMissTracker.record("maven", "a:b", "2");

        List<CacheMissTracker.Miss> pending = CacheMissTracker.drainPending();
        assertEquals(1, pending.size());
        assertEquals("2", pending.get(0).version());

        // snapshotAll must still contain both entries.
        assertEquals(2, CacheMissTracker.totalCount());
        assertEquals(2, CacheMissTracker.snapshotAll().size());
    }

    @Test
    void snapshotAllIsImmutable() {
        CacheMissTracker.record("pypi", "requests", "2.31.0");
        List<CacheMissTracker.Miss> snap = CacheMissTracker.snapshotAll();
        assertThrows(UnsupportedOperationException.class,
                () -> snap.add(new CacheMissTracker.Miss("x", "y", "z")));
    }

    @Test
    void resetClearsEverything() {
        CacheMissTracker.record("maven", "a:b", "1");
        CacheMissTracker.reset();
        assertEquals(0, CacheMissTracker.totalCount());
        assertTrue(CacheMissTracker.drainPending().isEmpty());
        assertTrue(CacheMissTracker.snapshotAll().isEmpty());
    }
}
