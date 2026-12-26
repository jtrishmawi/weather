// Bridge to the native weather alerts. The app only shares the settings; the
// Android side (WeatherWorker, about every 15 minutes, app open or not) reads
// them, checks the forecast and posts the notifications itself.
//
// Plugins are dynamically imported so the web bundle never ships them, and
// every call is a no-op off the native platforms.
import { Capacitor } from "@capacitor/core";
import type { AlertSettings } from "@/lib/alert-settings";

// Read by WeatherAlerts.kt: keep both sides in step.
const ALERTS_KEY = "weather-alerts";

// Notifications that older versions scheduled ahead of time from the app.
const LEGACY_NOTIFICATION_IDS = [7100, 7101];

export const isAlertsSupported = () => Capacitor.isNativePlatform();

export const requestNotificationPermission = async (): Promise<boolean> => {
  if (!isAlertsSupported()) return false;
  const { LocalNotifications } = await import("@capacitor/local-notifications");
  const { display } = await LocalNotifications.requestPermissions();
  return display === "granted";
};

export const checkNotificationPermission = async (): Promise<boolean> => {
  if (!isAlertsSupported()) return false;
  const { LocalNotifications } = await import("@capacitor/local-notifications");
  const { display } = await LocalNotifications.checkPermissions();
  return display === "granted";
};

export const cancelLegacyAlerts = async (): Promise<void> => {
  if (!isAlertsSupported()) return;
  const { LocalNotifications } = await import("@capacitor/local-notifications");
  await LocalNotifications.cancel({
    notifications: LEGACY_NOTIFICATION_IDS.map((id) => ({ id })),
  });
};

// The language goes along because the notification texts are native.
export const syncAlertSettings = async (
  settings: AlertSettings,
  lang: Lang,
): Promise<void> => {
  if (!isAlertsSupported()) return;
  const { Preferences } = await import("@capacitor/preferences");
  await Preferences.set({
    key: ALERTS_KEY,
    value: JSON.stringify({ ...settings, lang }),
  });
};
