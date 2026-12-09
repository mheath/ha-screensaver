package net.toadhead.ha.screensaver.updates;

import java.util.List;
import java.util.Map;

import net.toadhead.ha.screensaver.config.ScreensaverProperties.Updates;
import net.toadhead.ha.screensaver.ha.DeviceRegistry;
import net.toadhead.ha.screensaver.ha.EntityState;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class UpdateDetectorTests {

	private static final Updates NONE = new Updates(List.of(), List.of());

	@Test
	void listsUpdatesThatAreOn() {
		assertThat(detect(update("update.router", "on", """
				{"friendly_name":"Router firmware","installed_version":"4.1.13","latest_version":"4.3.6"}""")))
			.containsExactly(new PendingUpdate("update.router", "Router firmware", false, "4.1.13", "4.3.6", false));
	}

	@Test
	void ignoresOtherStatesAndDomains() {
		for (String state : List.of("off", "unavailable", "unknown", "")) {
			assertThat(detect(update("update.router", state, "{\"friendly_name\":\"Router\"}"))).as(state).isEmpty();
		}
		assertThat(detect(update("sensor.router", "on", "{\"friendly_name\":\"Router\"}"))).isEmpty();
	}

	@Test
	void excludedUpdatesAreNeverListed() {
		Updates settings = new Updates(List.of(), List.of("update.mushroom"));
		assertThat(UpdateDetector.detect(List.of(update("update.mushroom", "on", "{\"friendly_name\":\"Mushroom\"}"),
				update("update.router", "on", "{\"friendly_name\":\"Router\"}")), DeviceRegistry.EMPTY, settings))
			.extracting(PendingUpdate::id)
			.containsExactly("update.router");
	}

	@Test
	void namesByDeviceThenFriendlyNameThenEntityId() {
		DeviceRegistry registry = new DeviceRegistry(Map.of("update.router", "dev1"), Map.of("dev1", "Dream Machine Pro"));
		assertThat(UpdateDetector.detect(List.of(update("update.router", "on", "{\"friendly_name\":\"Router firmware\"}")),
				registry, NONE))
			.extracting(PendingUpdate::name)
			.containsExactly("Dream Machine Pro");
		assertThat(detect(update("update.router", "on", "{\"friendly_name\":\"Router firmware\"}")))
			.extracting(PendingUpdate::name)
			.containsExactly("Router firmware");
		assertThat(detect(update("update.router", "on", "{}"))).extracting(PendingUpdate::name)
			.containsExactly("update.router");
	}

	@Test
	void twoUpdatesOnOneDeviceAddTheTitle() {
		assertThat(UpdateDetector.detect(List.of(update("update.hue_firmware", "on", """
				{"friendly_name":"Hue firmware","title":"Hue Bridge firmware"}"""),
				update("update.hue_app", "on", "{\"friendly_name\":\"Hue app\"}")), hueRegistry(), NONE))
			.extracting(PendingUpdate::name)
			.containsExactly("Hue Bridge — Hue app", "Hue Bridge — Hue Bridge firmware");
	}

	@Test
	void suffixOnlyCountsListedUpdates() {
		EntityState firmware = update("update.hue_firmware", "on", "{\"title\":\"Hue Bridge firmware\"}");
		assertThat(UpdateDetector.detect(List.of(firmware, update("update.hue_app", "off", "{\"title\":\"Hue app\"}")),
				hueRegistry(), NONE))
			.extracting(PendingUpdate::name)
			.containsExactly("Hue Bridge");
		assertThat(UpdateDetector.detect(List.of(firmware, update("update.hue_app", "on", "{\"title\":\"Hue app\"}")),
				hueRegistry(), new Updates(List.of(), List.of("update.hue_app"))))
			.extracting(PendingUpdate::name)
			.containsExactly("Hue Bridge");
	}

	@Test
	void pinnedComeFirstInConfigurationOrderThenAlphabetical() {
		Updates settings = new Updates(List.of("update.switch", "update.router"), List.of());
		List<PendingUpdate> updates = UpdateDetector.detect(List.of(
				update("update.core", "on", "{\"friendly_name\":\"Home Assistant Core\"}"),
				update("update.router", "on", "{\"friendly_name\":\"Router\"}"),
				update("update.zz", "on", "{\"friendly_name\":\"awesome cards\"}"),
				update("update.switch", "on", "{\"friendly_name\":\"Switch\"}"),
				update("update.esphome", "on", "{\"friendly_name\":\"ESPHome\"}")), DeviceRegistry.EMPTY, settings);
		assertThat(updates).extracting(PendingUpdate::name)
			.containsExactly("Switch", "Router", "awesome cards", "ESPHome", "Home Assistant Core");
		assertThat(updates).extracting(PendingUpdate::pinned).containsExactly(true, true, false, false, false);
	}

	@Test
	void pinnedEntitiesThatAreNotPendingAreSkipped() {
		Updates settings = new Updates(List.of("update.gone", "update.router", "update.ap"), List.of());
		assertThat(UpdateDetector.detect(List.of(update("update.ap", "off", "{\"friendly_name\":\"AP\"}"),
				update("update.router", "on", "{\"friendly_name\":\"Router\"}")), DeviceRegistry.EMPTY, settings))
			.containsExactly(new PendingUpdate("update.router", "Router", true, null, null, false));
	}

	@Test
	void missingVersionsAreNull() {
		assertThat(detect(update("update.a", "on", "{\"friendly_name\":\"A\",\"installed_version\":null}")))
			.containsExactly(new PendingUpdate("update.a", "A", false, null, null, false));
	}

	@Test
	void installingFromInProgress() {
		assertThat(installing("true")).isTrue();
		assertThat(installing("42")).isTrue();
		assertThat(installing("false")).isFalse();
		assertThat(installing("null")).isFalse();
		assertThat(detect(update("update.a", "on", "{}"))).extracting(PendingUpdate::installing).containsExactly(false);
	}

	private static boolean installing(String inProgress) {
		return detect(update("update.a", "on", "{\"in_progress\":" + inProgress + "}")).get(0).installing();
	}

	private static DeviceRegistry hueRegistry() {
		return new DeviceRegistry(Map.of("update.hue_firmware", "hue", "update.hue_app", "hue"),
				Map.of("hue", "Hue Bridge"));
	}

	private static List<PendingUpdate> detect(EntityState... states) {
		return UpdateDetector.detect(List.of(states), DeviceRegistry.EMPTY, NONE);
	}

	private static EntityState update(String id, String state, String attributes) {
		return new EntityState(id, state, JsonMapper.shared().readTree(attributes), null);
	}

}
