import assert from "node:assert/strict";
import { test } from "node:test";
import {
  DEFAULT_ALERT_SETTINGS,
  parseAlertSettings,
} from "./alert-settings.ts";

test("alerts enabled before the settings existed stay enabled", () => {
  assert.equal(parseAlertSettings(null, "true").enabled, true);
  assert.equal(parseAlertSettings(null, null).enabled, false);
});

test("saved settings survive a round trip", () => {
  const saved = {
    ...DEFAULT_ALERT_SETTINGS,
    enabled: true,
    sensitivity: "heavy",
    leadMinutes: 60,
    quietEnd: 0,
    clearing: false,
  } as const;
  assert.deepEqual(parseAlertSettings(JSON.stringify(saved)), saved);
});

test("invalid values fall back to the defaults", () => {
  assert.deepEqual(
    parseAlertSettings(
      '{"sensitivity":"x","leadMinutes":7,"quietStart":24,"rain":"yes"}',
    ),
    DEFAULT_ALERT_SETTINGS,
  );
  assert.deepEqual(parseAlertSettings("not json"), DEFAULT_ALERT_SETTINGS);
});
