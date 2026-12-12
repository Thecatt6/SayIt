package com.spicesfire.sayitenglish;

import java.util.UUID;

/** Standalone state-machine smoke tests. Run with assertions enabled. */
public final class ItemChallengeQueueTest {
	public static void main(String[] args) {
		var queue = new ItemChallengeQueue<String>();
		UUID alex = UUID.randomUUID(), steve = UUID.randomUUID();
		var first = queue.enqueue(alex, "diamonds", "ja");
		var second = queue.enqueue(alex, "wood", "it");
		var other = queue.enqueue(steve, "stone", "en");
		assert queue.answer(alex, first.id(), 0).isEmpty(); // not ready
		assert !queue.start(alex, second.id(), 0, 10); // queued, not active
		assert queue.start(alex, first.id(), 100, 10);
		assert !queue.start(alex, first.id(), 105, 10); // can't extend deadline
		assert queue.expire(alex, 109).isEmpty();
		assert queue.answer(alex, first.id(), 109).orElseThrow().outcome() == ItemChallengeQueue.Outcome.SUCCESS;
		assert queue.answer(alex, first.id(), 109).isEmpty(); // replay cannot release twice
		assert queue.current(alex).orElseThrow().id() == second.id();
		assert queue.start(alex, second.id(), 110, 10);
		assert queue.answer(alex, second.id(), 120).orElseThrow().outcome() == ItemChallengeQueue.Outcome.EXPIRED;
		assert queue.current(alex).isEmpty();
		assert queue.current(steve).orElseThrow().id() == other.id();
		queue.enqueue(steve, "iron", "ko");
		var cancelled = queue.cancelAll(steve);
		assert cancelled.size() == 2;
		assert cancelled.stream().allMatch(r -> r.outcome() == ItemChallengeQueue.Outcome.CANCELLED);
		assert queue.cancelAll(steve).isEmpty();
		var beforeReady = queue.enqueue(alex, "custom pickaxe", "it");
		var afterCancel = queue.enqueue(alex, "stone", "en");
		assert queue.size(alex) == 2;
		assert queue.cancel(alex, afterCancel.id()).isEmpty();
		assert queue.cancel(alex, beforeReady.id()).orElseThrow().item().equals("custom pickaxe");
		assert queue.current(alex).orElseThrow().id() == afterCancel.id();
		assert queue.cancel(alex, beforeReady.id()).isEmpty();
		try {
			queue.enqueue(alex, "item", "missing");
			throw new AssertionError("unknown language accepted");
		} catch (IllegalArgumentException expected) {
			// No ownership transferred on invalid input.
		}
		System.out.println("ItemChallengeQueue tests passed");
	}
}
