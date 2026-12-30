package com.invoicescanner.invoice;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.invoicescanner.security.Caller;

import org.springframework.stereotype.Component;

/**
 * The stages of the uploads being handled now. Kept in memory, as an upload does not outlive the
 * server either. Users can only see their own uploads.
 */
@Component
class ScanProgress {

	private record Key(String userId, UUID uploadId) {

		static Key of(Caller caller, UUID uploadId) {
			return new Key(caller.isMachine() ? null : caller.user().id(), uploadId);
		}

	}

	private final Map<Key, ScanStage> stages = new ConcurrentHashMap<>();

	void set(Caller caller, UUID uploadId, ScanStage stage) {
		stages.put(Key.of(caller, uploadId), stage);
	}

	/** Returns null for an upload that is unknown, finished or still on its way. */
	ScanStage get(Caller caller, UUID uploadId) {
		return stages.get(Key.of(caller, uploadId));
	}

	void remove(Caller caller, UUID uploadId) {
		stages.remove(Key.of(caller, uploadId));
	}

}
