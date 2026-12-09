package net.toadhead.ha.screensaver.updates;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import net.toadhead.ha.screensaver.config.ScreensaverProperties.Updates;
import net.toadhead.ha.screensaver.ha.DeviceRegistry;
import net.toadhead.ha.screensaver.ha.EntityState;
import tools.jackson.databind.JsonNode;

/**
 * Finds the updates waiting to be installed among Home Assistant's entity states.
 */
public final class UpdateDetector {

	private static final String SEPARATOR = " — ";

	private UpdateDetector() {
	}

	/**
	 * Lists every update entity that has an update waiting.
	 * @param states every entity state
	 * @param registry which device each entity belongs to
	 * @param settings which updates are pinned and which are never shown
	 * @return the updates, pinned ones first in configuration order, then the rest
	 * alphabetically by name
	 */
	public static List<PendingUpdate> detect(Collection<EntityState> states, DeviceRegistry registry,
			Updates settings) {
		List<EntityState> pending = states.stream()
			.filter((state) -> state.entityId().startsWith("update.") && "on".equals(state.state()))
			.filter((state) -> !settings.exclude().contains(state.entityId()))
			.toList();
		Map<String, Long> perDevice = pending.stream()
			.map((state) -> registry.deviceId(state.entityId()))
			.flatMap(Optional::stream)
			.collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
		Comparator<PendingUpdate> order = Comparator
			.comparing((PendingUpdate update) -> update.pinned() ? settings.pinned().indexOf(update.id()) : Integer.MAX_VALUE)
			.thenComparing(PendingUpdate::name, String.CASE_INSENSITIVE_ORDER);
		return pending.stream()
			.map((state) -> toUpdate(state, registry, settings, perDevice))
			.sorted(order)
			.toList();
	}

	private static PendingUpdate toUpdate(EntityState state, DeviceRegistry registry, Updates settings,
			Map<String, Long> perDevice) {
		return new PendingUpdate(state.entityId(), name(state, registry, perDevice),
				settings.pinned().contains(state.entityId()), state.attribute("installed_version").orElse(null),
				state.attribute("latest_version").orElse(null), installing(state));
	}

	private static String name(EntityState state, DeviceRegistry registry, Map<String, Long> perDevice) {
		Optional<String> deviceId = registry.deviceId(state.entityId());
		Optional<String> deviceName = deviceId.flatMap(registry::deviceName);
		if (deviceName.isEmpty()) {
			return friendlyName(state);
		}
		if (perDevice.getOrDefault(deviceId.get(), 0L) > 1) {
			return deviceName.get() + SEPARATOR + state.attribute("title").orElseGet(() -> friendlyName(state));
		}
		return deviceName.get();
	}

	private static String friendlyName(EntityState state) {
		return state.attribute("friendly_name").orElse(state.entityId());
	}

	/** {@code in_progress} is a boolean, or a percentage in older Home Assistant versions. */
	private static boolean installing(EntityState state) {
		JsonNode inProgress = (state.attributes() != null) ? state.attributes().get("in_progress") : null;
		if (inProgress == null) {
			return false;
		}
		return inProgress.isBoolean() ? inProgress.asBoolean() : inProgress.isNumber();
	}

}
