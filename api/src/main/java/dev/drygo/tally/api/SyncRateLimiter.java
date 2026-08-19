package dev.drygo.tally.api;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// Caps how often one player can ask for a resync.
//
// The client's own guard is one-shot per board, but that guard lives on the client and a modified
// one simply does not run it. Each REQUEST_SYNC makes the core build and send a whole snapshot, so
// unthrottled it is cheap to send and expensive to answer.
//
// A token bucket rather than a flat cooldown: a player joining an event legitimately fires one
// request per board at once, and a flat cooldown would drop all but the first. The burst absorbs
// that, the refill rate is what a spammer is left with.
//
// Lives in api, like BoardView, because Paper and Fabric would otherwise carry two copies of it
// that drift. Nothing here touches Minecraft.
public final class SyncRateLimiter {
	// Enough for every board of an event to sync at once on join.
	public static final int DEFAULT_BURST = 6;
	public static final long DEFAULT_REFILL_MILLIS = 1000L;

	private static final long NANOS_PER_MILLI = 1_000_000L;

	private final Map<UUID, Bucket> buckets = new ConcurrentHashMap<>();

	private final int burst;
	private final long refillNanos;

	public SyncRateLimiter() {
		this(DEFAULT_BURST, DEFAULT_REFILL_MILLIS);
	}

	// refillMillis is the time to earn one token back.
	public SyncRateLimiter(int burst, long refillMillis) {
		if (burst < 1) {
			throw new IllegalArgumentException("burst must be at least 1, got " + burst);
		}

		if (refillMillis < 1) {
			throw new IllegalArgumentException("refillMillis must be at least 1, got " + refillMillis);
		}

		this.burst = burst;
		this.refillNanos = refillMillis * NANOS_PER_MILLI;
	}

	// True when the request may be served. False means drop it — silently, since logging once per
	// refused request would be the very flood being prevented.
	public boolean allow(UUID player) {
		long now = System.nanoTime();
		Bucket bucket = buckets.computeIfAbsent(player, id -> new Bucket(burst, now));

		// Plugin messages arrive on the main thread on both platforms, so this is uncontended.
		// Synchronised anyway: it costs nothing here and removes the question entirely.
		synchronized (bucket) {
			bucket.refill(now, burst, refillNanos);

			if (bucket.tokens < 1.0) {
				return false;
			}

			bucket.tokens -= 1.0;

			return true;
		}
	}

	// Called when a player disconnects, so the map does not grow with the session.
	public void forget(UUID player) {
		buckets.remove(player);
	}

	public void clear() {
		buckets.clear();
	}

	private static final class Bucket {
		private double tokens;
		private long lastRefillNanos;

		private Bucket(int burst, long now) {
			this.tokens = burst;
			this.lastRefillNanos = now;
		}

		// nanoTime is monotonic, so elapsed is never negative and the clock cannot be moved to
		// hand out free tokens.
		private void refill(long now, int burst, long refillNanos) {
			long elapsed = now - lastRefillNanos;
			lastRefillNanos = now;

			tokens = Math.min(burst, tokens + (double) elapsed / refillNanos);
		}
	}
}
