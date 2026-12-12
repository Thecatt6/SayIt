package com.spicesfire.sayitenglish;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * In-memory state machine for item challenges. All calls must occur on the server thread.
 *
 * <p>The caller owns the item and applies each returned resolution once. The queue only stores
 * the state needed to correlate an item with its challenge and deadline.
 *
 * <p>The timer is deliberately not started at enqueue time: the caller starts it only after the
 * client reports that the speech model and microphone are ready. Before then, cancel is safe.
 */
public final class ItemChallengeQueue<T> {
	public enum Outcome { SUCCESS, EXPIRED, CANCELLED }

	public record Resolution<T>(UUID player, long id, T item, Outcome outcome) { }
	public record Challenge<T>(long id, T item, String language, boolean started, long deadline) { }

	private static final class Entry<T> {
		final long id;
		final T item;
		final String language;
		boolean started;
		long deadline;

		Entry(long id, T item, String language) {
			this.id = id;
			this.item = item;
			this.language = language;
		}

		Challenge<T> snapshot() {
			return new Challenge<>(id, item, language, started, deadline);
		}
	}

	private final Map<UUID, Deque<Entry<T>>> queues = new HashMap<>();
	private long nextId = 1;

	/** Enqueues one owned stack with its already chosen language. IDs are never reused. */
	public Challenge<T> enqueue(UUID player, T item, String language) {
		Objects.requireNonNull(player, "player");
		Objects.requireNonNull(item, "item");
		Objects.requireNonNull(language, "language");
		if (!Languages.known(language)) {
			throw new IllegalArgumentException("Unknown language: " + language);
		}
		if (nextId == Long.MAX_VALUE) {
			throw new IllegalStateException("Challenge IDs exhausted");
		}
		Entry<T> entry = new Entry<>(nextId++, item, language);
		queues.computeIfAbsent(player, ignored -> new ArrayDeque<>()).addLast(entry);
		return entry.snapshot();
	}

	public Optional<Challenge<T>> current(UUID player) {
		Entry<T> entry = head(player);
		return entry == null ? Optional.empty() : Optional.of(entry.snapshot());
	}

	/** Starts the current challenge once. Returns false for stale IDs or repeated readiness messages. */
	public boolean start(UUID player, long id, long now, long duration) {
		if (duration <= 0 || now > Long.MAX_VALUE - duration) {
			throw new IllegalArgumentException("Invalid timer duration");
		}
		Entry<T> entry = head(player);
		if (entry == null || entry.id != id || entry.started) {
			return false;
		}
		entry.started = true;
		entry.deadline = now + duration;
		return true;
	}

	/** Accepts a correct answer strictly before its deadline; a late answer expires the item. */
	public Optional<Resolution<T>> answer(UUID player, long id, long now) {
		Entry<T> entry = head(player);
		if (entry == null || entry.id != id || !entry.started) {
			return Optional.empty();
		}
		return Optional.of(removeHead(player, now >= entry.deadline ? Outcome.EXPIRED : Outcome.SUCCESS));
	}

	/** Expires the current challenge when its timer reaches the deadline. */
	public Optional<Resolution<T>> expire(UUID player, long now) {
		Entry<T> entry = head(player);
		if (entry == null || !entry.started || now < entry.deadline) {
			return Optional.empty();
		}
		return Optional.of(removeHead(player, Outcome.EXPIRED));
	}

	/** Cancels only the current challenge, allowing later pickups to continue. */
	public Optional<Resolution<T>> cancel(UUID player, long id) {
		Entry<T> entry = head(player);
		return entry == null || entry.id != id ? Optional.empty() : Optional.of(removeHead(player, Outcome.CANCELLED));
	}

	public int size(UUID player) {
		Deque<Entry<T>> queue = queues.get(player);
		return queue == null ? 0 : queue.size();
	}

	void clear() {
		queues.clear();
	}

	/** On disconnect, missing model or other technical failure, return all held items without penalty. */
	public List<Resolution<T>> cancelAll(UUID player) {
		List<Resolution<T>> result = new ArrayList<>();
		while (head(player) != null) {
			result.add(removeHead(player, Outcome.CANCELLED));
		}
		return List.copyOf(result);
	}

	private Entry<T> head(UUID player) {
		Deque<Entry<T>> queue = queues.get(Objects.requireNonNull(player, "player"));
		return queue == null ? null : queue.peekFirst();
	}

	private Resolution<T> removeHead(UUID player, Outcome outcome) {
		Deque<Entry<T>> queue = queues.get(player);
		Entry<T> entry = queue.removeFirst();
		if (queue.isEmpty()) {
			queues.remove(player);
		}
		return new Resolution<>(player, entry.id, entry.item, outcome);
	}
}
