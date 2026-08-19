package dev.drygo.tally.api;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// No sleeping anywhere below. A refill of an hour makes the tokens earned back during a test run
// indistinguishable from zero, so the burst is the only thing under test and the result cannot
// depend on how busy the machine is.
class SyncRateLimiterTest {
	private static final long NO_REFILL_IN_PRACTICE = 3_600_000L;

	private static final UUID ALICE = UUID.fromString("11111111-2222-3333-4444-555555555555");
	private static final UUID BOB = UUID.fromString("66666666-7777-8888-9999-000000000000");

	@Test
	void theBurstIsServedAndTheNextRequestIsRefused() {
		SyncRateLimiter limiter = new SyncRateLimiter(6, NO_REFILL_IN_PRACTICE);

		// A player joining an event legitimately fires one request per board at once, which is
		// what the burst is sized for.
		for (int request = 1; request <= 6; request++) {
			assertTrue(limiter.allow(ALICE), "request " + request + " is within the burst");
		}

		assertFalse(limiter.allow(ALICE));
	}

	@Test
	void oneSpammerDoesNotThrottleAnyoneElse() {
		SyncRateLimiter limiter = new SyncRateLimiter(2, NO_REFILL_IN_PRACTICE);

		assertTrue(limiter.allow(ALICE));
		assertTrue(limiter.allow(ALICE));
		assertFalse(limiter.allow(ALICE));

		assertTrue(limiter.allow(BOB));
	}

	@Test
	void forgettingAPlayerRearmsTheirBucket() {
		SyncRateLimiter limiter = new SyncRateLimiter(1, NO_REFILL_IN_PRACTICE);

		assertTrue(limiter.allow(ALICE));
		assertFalse(limiter.allow(ALICE));

		// What a reconnect does. Rejoining is not a way to dodge the limit either: the bucket only
		// resets because the player's session ended.
		limiter.forget(ALICE);

		assertTrue(limiter.allow(ALICE));
	}

	@Test
	void tokensComeBackWithTime() {
		// One token, refilled every millisecond, so the wait is bounded by the clock rather than
		// by a sleep this test has to guess the length of.
		SyncRateLimiter limiter = new SyncRateLimiter(1, 1L);

		assertTrue(limiter.allow(ALICE));

		long deadline = System.nanoTime() + 2_000_000_000L;

		while (System.nanoTime() < deadline) {
			if (limiter.allow(ALICE)) {
				return;
			}
		}

		throw new AssertionError("a token should have been refilled within two seconds");
	}

	@Test
	void nonsensicalSettingsAreRejected() {
		assertThrows(IllegalArgumentException.class, () -> new SyncRateLimiter(0, 1000L));
		assertThrows(IllegalArgumentException.class, () -> new SyncRateLimiter(6, 0L));
	}
}
