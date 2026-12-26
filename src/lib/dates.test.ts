import assert from "node:assert/strict";
import { test } from "node:test";
import { formatClock, formatDay } from "./dates.ts";

// Midnight on 26 December in Tokyo is still 25 December in Paris and in UTC.
const tokyoMidnight = new Date("2026-12-25T15:00:00Z");

test("a forecast day is labelled with the city's own date", () => {
  assert.match(formatDay(tokyoMidnight, "en", "Asia/Tokyo"), /Sat.*26/);
});

test("the day label survives a daylight-saving change", () => {
  // Paris leaves summer time on 25 October 2026. Open-Meteo keeps the offset of
  // the request, so later "midnights" land at 23:00 the day before.
  const shiftedMidnight = new Date("2026-10-26T22:00:00Z");
  assert.match(formatDay(shiftedMidnight, "en", "Europe/Paris"), /27/);
});

test("sunrise is shown on the city's clock", () => {
  const sunrise = new Date("2026-12-25T21:48:00Z");
  assert.equal(formatClock(sunrise, "fr", "Asia/Tokyo"), "06:48");
});
