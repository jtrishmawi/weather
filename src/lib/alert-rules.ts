// Pure rules engine for the local weather alerts (Android phase 2 of
// docs/android-plan.md). It computes over the hourly data already fetched —
// no network call, no native plugin — so the notification bridge in
// src/services/weather-alerts.ts stays a thin layer and the rules can be
// reasoned about (and unit-tested) in isolation.

export type WeatherAlert =
  | { kind: "rain"; startsAt: Date; rainAt: Date; probability: number }
  | { kind: "clearing"; clearsAt: Date };

// WMO codes meaning "wet right now" (drizzle, rain, showers, thunderstorms);
// the clearing rule only fires while the current code is one of these.
const RAIN_WMO_CODES: readonly number[] = [
  51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82, 95, 96, 99,
];

// A slot counts as "rain" above either threshold; a code of 0-3 counts as
// clear ("éclaircies").
const RAIN_PROBABILITY_THRESHOLD = 60; // %
const RAIN_AMOUNT_THRESHOLD = 0.5; // mm/h
const CLEAR_MAX_WMO_CODE = 3;

const HORIZON_MS = 6 * 60 * 60 * 1000;
// Fire the rain notification this long before the rain actually starts.
const RAIN_LEAD_MS = 30 * 60 * 1000;
// Never schedule in the past; when the event is imminent the notification
// fires a few minutes from now instead ("imminent" is the point).
const MIN_LEAD_MS = 3 * 60 * 1000;

const isRainCode = (code: number) => RAIN_WMO_CODES.includes(code);

export const computeWeatherAlerts = (
  weather: WeatherObject,
  now: Date = new Date(),
): WeatherAlert[] => {
  const alerts: WeatherAlert[] = [];
  const { time, precipitation, precipitationProbability, weatherCode } =
    weather.hourly;
  const horizonEnd = now.getTime() + HORIZON_MS;

  const upcoming: { index: number; at: number }[] = [];
  for (let i = 0; i < time.length; i++) {
    const at = time[i].getTime();
    if (at > now.getTime() && at <= horizonEnd) upcoming.push({ index: i, at });
  }

  // Rain imminent: first wet-looking slot in the next 6 hours. Skipped while
  // it is already raining here — "rain coming" is a pre-rain heads-up, and
  // the end of the rain is covered by the clearing rule.
  const alreadyWet = isRainCode(weather.current.weatherCode);
  if (!alreadyWet) {
    const slot = upcoming.find(
      ({ index }) =>
        (precipitationProbability[index] ?? 0) >= RAIN_PROBABILITY_THRESHOLD ||
        (precipitation[index] ?? 0) >= RAIN_AMOUNT_THRESHOLD,
    );
    if (slot) {
      alerts.push({
        kind: "rain",
        // When the rain is expected (for the notification text) vs when the
        // notification itself should fire (the lead time before).
        rainAt: new Date(slot.at),
        startsAt: new Date(
          Math.max(slot.at - RAIN_LEAD_MS, now.getTime() + MIN_LEAD_MS),
        ),
        probability: Math.round(precipitationProbability[slot.index] ?? 0),
      });
    }
  }

  // Clearing up: raining now, skies expected to clear within the horizon.
  if (alreadyWet) {
    const slot = upcoming.find(
      ({ index }) => (weatherCode[index] ?? 99) <= CLEAR_MAX_WMO_CODE,
    );
    if (slot) {
      alerts.push({
        kind: "clearing",
        clearsAt: new Date(Math.max(slot.at, now.getTime() + MIN_LEAD_MS)),
      });
    }
  }

  return alerts;
};