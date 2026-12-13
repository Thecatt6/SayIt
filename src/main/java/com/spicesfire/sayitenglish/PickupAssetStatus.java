package com.spicesfire.sayitenglish;

/** File availability reported by a client, separate from the ability to open its microphone. */
public record PickupAssetStatus(Stage stage, int percent) {
	public enum Stage { UNKNOWN, READY, DOWNLOADING, QUEUED, FAILED, UNAVAILABLE }

	public PickupAssetStatus {
		percent = stage == Stage.DOWNLOADING && percent >= 0 && percent <= 100 ? percent : -1;
	}

	public static PickupAssetStatus of(Stage stage) {
		return new PickupAssetStatus(stage, -1);
	}

	public record Language(String code, PickupAssetStatus model, PickupAssetStatus voice) { }
}
