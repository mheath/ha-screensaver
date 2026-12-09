import type { PaletteName } from './palette';

/** Matches net.toadhead.ha.screensaver.config.SceneType ids. */
export type SceneType = 'clock' | 'snakes' | 'calendar' | 'low-batteries' | 'updates';

export interface SceneConfig {
  type: SceneType;
  weight: number;
  durationMs: number;
}

export interface SnakeDef {
  id: string;
  label: string;
  color: PaletteName | null;
  /** Overrides the entity's unit when set. */
  unit: string | null;
  precision: number;
  min: number;
  max: number;
}

export interface SnakeOptions {
  guestCount: number;
  minLength: number;
  maxLength: number;
  minSpeed: number;
  maxSpeed: number;
  pinned: SnakeDef[];
  guests: SnakeDef[];
}

export interface CalendarDef {
  id: string;
  label: string;
  /** Block color, as CSS. */
  color: string;
  /** Text color on the block, as CSS. */
  textColor: string;
}

export interface CalendarOptions {
  /** `HH:mm`: after this, an all-day event alone no longer keeps today on screen. */
  allDayUntil: string;
  calendars: CalendarDef[];
}

/** The stream's `config` event (net.toadhead.ha.screensaver.kiosk.KioskConfig). */
export interface KioskConfig {
  kiosk: string;
  scenes: SceneConfig[];
  clock: { use24Hour: boolean };
  snakes: SnakeOptions;
  calendar: CalendarOptions;
}

export interface SnakeValue {
  id: string;
  value: number | null;
  unit: string | null;
  available: boolean;
}

/** The stream's `state` event (net.toadhead.ha.screensaver.stream.WorldState). */
export interface WorldState {
  haConnected: boolean;
  snakes: SnakeValue[];
  calendar: { events: CalendarEvent[] };
  lowBatteries: LowBattery[];
  updates: PendingUpdate[];
}

/** One update waiting to be installed (net.toadhead.ha.screensaver.updates.PendingUpdate). */
export interface PendingUpdate {
  /** The update entity id. */
  id: string;
  name: string;
  /** Configured to be shown first and highlighted. */
  pinned: boolean;
  installedVersion: string | null;
  latestVersion: string | null;
  installing: boolean;
}

/** One battery that is dead or below the threshold (net.toadhead.ha.screensaver.batteries.LowBattery). */
export interface LowBattery {
  id: string;
  name: string;
  status: 'dead' | 'low';
  /** Percent, or null for binary sensors that report no level. */
  level: number | null;
}

/** One calendar event (net.toadhead.ha.screensaver.calendar.CalendarEvent). */
export interface CalendarEvent {
  title: string;
  /** `2026-10-09` for all-day events, otherwise an ISO date-time with offset. */
  start: string;
  /** Exclusive, like `start`. */
  end: string;
  allDay: boolean;
  calendar: string;
}
