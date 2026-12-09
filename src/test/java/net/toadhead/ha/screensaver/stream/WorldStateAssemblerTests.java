package net.toadhead.ha.screensaver.stream;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.toadhead.ha.screensaver.batteries.LowBattery;
import net.toadhead.ha.screensaver.calendar.CalendarEvent;
import net.toadhead.ha.screensaver.config.ScreensaverProperties;
import net.toadhead.ha.screensaver.config.ScreensaverProperties.Snake;
import net.toadhead.ha.screensaver.config.TestProperties;
import net.toadhead.ha.screensaver.ha.EntityState;
import net.toadhead.ha.screensaver.ha.HomeAssistantState;
import net.toadhead.ha.screensaver.stream.WorldState.SnakeValue;
import net.toadhead.ha.screensaver.updates.PendingUpdate;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class WorldStateAssemblerTests {

	private final HomeAssistantState ha = new HomeAssistantState();

	@Test
	void numericStateBecomesValueWithUnit() {
		this.ha.markConnected(List.of(entity("sensor.power", "8.25", "{\"unit_of_measurement\":\"kW\"}")));
		WorldState state = WorldStateAssembler.assemble(properties("power", "sensor.power"), this.ha, List.of(), Instant.now());
		assertThat(state.haConnected()).isTrue();
		assertThat(state.snakes()).containsExactly(new SnakeValue("power", 8.25, "kW", true));
	}

	@Test
	void entityWithoutUnitHasNullUnit() {
		this.ha.markConnected(List.of(entity("zone.home", "3", "{}")));
		WorldState state = WorldStateAssembler.assemble(properties("people", "zone.home"), this.ha, List.of(), Instant.now());
		assertThat(state.snakes()).containsExactly(new SnakeValue("people", 3.0, null, true));
	}

	@Test
	void nonNumericStatesAreUnavailable() {
		for (String raw : List.of("unavailable", "unknown", "on", "", "NaN", "Infinity")) {
			this.ha.markConnected(List.of(entity("sensor.x", raw, "{}")));
			WorldState state = WorldStateAssembler.assemble(properties("x", "sensor.x"), this.ha, List.of(), Instant.now());
			assertThat(state.snakes()).as(raw).containsExactly(new SnakeValue("x", null, null, false));
		}
	}

	@Test
	void missingEntityIsUnavailable() {
		this.ha.markConnected(List.of());
		WorldState state = WorldStateAssembler.assemble(properties("x", "sensor.missing"), this.ha, List.of(), Instant.now());
		assertThat(state.snakes()).containsExactly(new SnakeValue("x", null, null, false));
	}

	@Test
	void keepsLastKnownValuesButReportsDisconnected() {
		this.ha.markConnected(List.of(entity("sensor.power", "5", "{}")));
		this.ha.markDisconnected();
		WorldState state = WorldStateAssembler.assemble(properties("power", "sensor.power"), this.ha, List.of(), Instant.now());
		assertThat(state.haConnected()).isFalse();
		assertThat(state.snakes().get(0).value()).isEqualTo(5.0);
	}

	@Test
	void listsPinnedSnakesBeforeGuests() {
		Map<String, Snake> pinned = new LinkedHashMap<>();
		pinned.put("b", TestProperties.snake("sensor.b", "B"));
		pinned.put("a", TestProperties.snake("sensor.a", "A"));
		ScreensaverProperties properties = TestProperties.withSnakes(pinned,
				Map.of("g", TestProperties.snake("sensor.g", "G")));
		WorldState state = WorldStateAssembler.assemble(properties, this.ha, List.of(), Instant.now());
		assertThat(state.snakes()).extracting(SnakeValue::id).containsExactly("b", "a", "g");
	}

	private static ScreensaverProperties properties(String id, String entity) {
		return TestProperties.withSnakes(Map.of(id, TestProperties.snake(entity, id)), Map.of());
	}

	@Test
	void includesCalendarEvents() {
		CalendarEvent birthday = new CalendarEvent("Birthday", "2026-10-09", "2026-10-10", true, "family");
		WorldState state = WorldStateAssembler.assemble(properties("power", "sensor.power"), this.ha, List.of(birthday), Instant.now());
		assertThat(state.calendar().events()).containsExactly(birthday);
	}

	@Test
	void serializesCalendarEventsForTheBrowser() {
		CalendarEvent soccer = new CalendarEvent("Soccer", "2026-10-09T15:00:00-06:00", "2026-10-09T17:00:00-06:00",
				false, "school");
		WorldState state = WorldStateAssembler.assemble(properties("power", "sensor.power"), this.ha, List.of(soccer), Instant.now());
		JsonNode json = JsonMapper.shared().readTree(JsonMapper.shared().writeValueAsString(state));
		JsonNode event = json.path("calendar").path("events").get(0);
		assertThat(event.path("title").asString("")).isEqualTo("Soccer");
		assertThat(event.path("start").asString("")).isEqualTo("2026-10-09T15:00:00-06:00");
		assertThat(event.path("end").asString("")).isEqualTo("2026-10-09T17:00:00-06:00");
		assertThat(event.path("allDay").asBoolean(true)).isFalse();
		assertThat(event.path("calendar").asString("")).isEqualTo("school");
	}

	@Test
	void includesLowBatteries() {
		this.ha.markConnected(List.of(new EntityState("sensor.porch_battery", "4",
				json("{\"device_class\":\"battery\",\"unit_of_measurement\":\"%\",\"friendly_name\":\"Porch motion\"}"),
				Instant.now())));
		WorldState state = WorldStateAssembler.assemble(TestProperties.withSnakes(Map.of(), Map.of()), this.ha,
				List.of(), Instant.now());
		assertThat(state.lowBatteries())
			.containsExactly(new LowBattery("sensor.porch_battery", "Porch motion", LowBattery.Status.LOW, 4));
	}

	@Test
	void serializesLowBatteriesForTheBrowser() {
		WorldState state = new WorldState(true, List.of(), new WorldState.Calendar(List.of()),
				List.of(new LowBattery("d1", "Back door lock", LowBattery.Status.DEAD, null)), List.of());
		JsonNode battery = JsonMapper.shared().valueToTree(state).path("lowBatteries").path(0);
		assertThat(battery.path("status").asString("")).isEqualTo("dead");
		assertThat(battery.path("level").isNull()).isTrue();
		assertThat(battery.path("name").asString("")).isEqualTo("Back door lock");
	}

	@Test
	void includesPendingUpdates() {
		this.ha.markConnected(List.of(new EntityState("update.router", "on",
				json("{\"friendly_name\":\"Router\",\"installed_version\":\"1.0\",\"latest_version\":\"1.1\"}"),
				Instant.now())));
		WorldState state = WorldStateAssembler.assemble(TestProperties.withSnakes(Map.of(), Map.of()), this.ha,
				List.of(), Instant.now());
		assertThat(state.updates())
			.containsExactly(new PendingUpdate("update.router", "Router", false, "1.0", "1.1", false));
	}

	@Test
	void serializesUpdatesForTheBrowser() {
		WorldState state = new WorldState(true, List.of(), new WorldState.Calendar(List.of()), List.of(),
				List.of(new PendingUpdate("update.router", "Dream Machine Pro", true, "4.1.13", null, true)));
		JsonNode update = JsonMapper.shared().valueToTree(state).path("updates").path(0);
		assertThat(update.path("id").asString("")).isEqualTo("update.router");
		assertThat(update.path("name").asString("")).isEqualTo("Dream Machine Pro");
		assertThat(update.path("pinned").isBoolean()).isTrue();
		assertThat(update.path("pinned").asBoolean()).isTrue();
		assertThat(update.path("installedVersion").asString("")).isEqualTo("4.1.13");
		assertThat(update.path("latestVersion").isNull()).isTrue();
		assertThat(update.path("installing").asBoolean()).isTrue();
	}

	private static JsonNode json(String json) {
		return JsonMapper.shared().readTree(json);
	}

	static EntityState entity(String id, String state, String attributesJson) {
		return new EntityState(id, state, JsonMapper.shared().readTree(attributesJson), Instant.EPOCH);
	}

}
