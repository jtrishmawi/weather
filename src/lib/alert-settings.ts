// Weather-alert preferences. The rules themselves run on the native side, in
// the background (android/…/alerts/AlertRules.kt); this file only owns what
// the user chose and how it is stored.

export const SENSITIVITIES = ["any", "normal", "heavy"] as const;
export const LEAD_MINUTES = [15, 30, 60] as const;

export type AlertSettings = {
  enabled: boolean;
  sensitivity: (typeof SENSITIVITIES)[number];
  leadMinutes: (typeof LEAD_MINUTES)[number];
  quiet: boolean;
  // Hours of the day (0-23), on the phone's clock.
  quietStart: number;
  quietEnd: number;
  rain: boolean;
  clearing: boolean;
};

export const DEFAULT_ALERT_SETTINGS: AlertSettings = {
  enabled: false,
  sensitivity: "normal",
  leadMinutes: 30,
  quiet: true,
  quietStart: 22,
  quietEnd: 7,
  rain: true,
  clearing: true,
};

const isHour = (value: unknown): value is number =>
  Number.isInteger(value) && (value as number) >= 0 && (value as number) < 24;

// `legacyEnabled` is the on/off flag of the versions that had no settings.
export const parseAlertSettings = (
  raw: string | null,
  legacyEnabled: string | null = null,
): AlertSettings => {
  const defaults = {
    ...DEFAULT_ALERT_SETTINGS,
    enabled: legacyEnabled === "true",
  };
  if (!raw) return defaults;
  try {
    const saved = JSON.parse(raw) as Partial<AlertSettings>;
    const bool = (key: "enabled" | "quiet" | "rain" | "clearing") =>
      typeof saved[key] === "boolean" ? saved[key] : defaults[key];
    return {
      enabled: bool("enabled"),
      sensitivity:
        SENSITIVITIES.find((s) => s === saved.sensitivity) ??
        defaults.sensitivity,
      leadMinutes:
        LEAD_MINUTES.find((m) => m === saved.leadMinutes) ??
        defaults.leadMinutes,
      quiet: bool("quiet"),
      quietStart: isHour(saved.quietStart)
        ? saved.quietStart
        : defaults.quietStart,
      quietEnd: isHour(saved.quietEnd) ? saved.quietEnd : defaults.quietEnd,
      rain: bool("rain"),
      clearing: bool("clearing"),
    };
  } catch {
    return defaults;
  }
};
