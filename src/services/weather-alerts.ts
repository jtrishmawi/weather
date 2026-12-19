// Native bridge for the local weather alerts. The plugin is dynamically
// imported so the web bundle never ships it (like @capacitor/geolocation),
// and every call is a no-op off the native platforms.
//
// Notifications are scheduled with fixed ids and fully rescheduled from
// scratch on every weather refetch: cancel our two ids, then schedule what
// the rules engine currently computes. Anything the app scheduled outside
// this module is never touched.
import { Capacitor } from "@capacitor/core";
import type { LocalNotificationsPlugin } from "@capacitor/local-notifications";
import { LOCALES, translate, type MessageKey } from "@/i18n";
import type { WeatherAlert } from "@/lib/alert-rules";

const RAIN_NOTIFICATION_ID = 7100;
const CLEARING_NOTIFICATION_ID = 7101;
const ALERT_IDS = [RAIN_NOTIFICATION_ID, CLEARING_NOTIFICATION_ID];

// Local notifications only exist in the packaged app; the site keeps its
// current behaviour with no alerts UI.
export const isAlertsSupported = () => Capacitor.isNativePlatform();

const formatClock = (lang: Lang, date: Date) =>
  new Intl.DateTimeFormat(LOCALES[lang], {
    hour: "2-digit",
    minute: "2-digit",
  }).format(date);

export const ensureNotificationPermission = async (): Promise<boolean> => {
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

const cancelAlerts = async (native: LocalNotificationsPlugin) => {
  await native.cancel({
    notifications: ALERT_IDS.map((id) => ({ id })),
  });
};

export const cancelWeatherAlerts = async (): Promise<void> => {
  if (!isAlertsSupported()) return;
  const { LocalNotifications } = await import("@capacitor/local-notifications");
  await cancelAlerts(LocalNotifications);
};

// Recomputes nothing itself: the caller passes the alerts the rules engine
// produced for the currently selected city, already localized here with the
// app language at schedule time.
export const syncWeatherAlerts = async (
  alerts: WeatherAlert[],
  { lang, cityName }: { lang: Lang; cityName: string },
): Promise<void> => {
  if (!isAlertsSupported()) return;
  const { LocalNotifications } = await import("@capacitor/local-notifications");

  const { display } = await LocalNotifications.checkPermissions();
  // Permission revoked in system settings since the last sync: drop whatever
  // is pending instead of scheduling more of it.
  if (display !== "granted") {
    await cancelAlerts(LocalNotifications);
    return;
  }

  await cancelAlerts(LocalNotifications);
  if (alerts.length === 0) return;

  const t = (key: MessageKey, params?: Record<string, string | number>) =>
    translate(lang, key, params);
  // The plugin rejects past dates; keep a one-minute floor for alerts whose
  // moment passes between computing and scheduling.
  const soonest = Date.now() + 60 * 1000;

  const notifications = alerts.flatMap((alert) => {
    if (alert.kind === "rain") {
      return [
        {
          id: RAIN_NOTIFICATION_ID,
          title: t("alerts.rain.title"),
          body: t("alerts.rain.body", {
            city: cityName,
            time: formatClock(lang, alert.rainAt),
            probability: alert.probability,
          }),
          schedule: { at: new Date(Math.max(alert.startsAt.getTime(), soonest)) },
        },
      ];
    }
    return [
      {
        id: CLEARING_NOTIFICATION_ID,
        title: t("alerts.clearing.title"),
        body: t("alerts.clearing.body", {
          city: cityName,
          time: formatClock(lang, alert.clearsAt),
        }),
        schedule: { at: new Date(Math.max(alert.clearsAt.getTime(), soonest)) },
      },
    ];
  });

  await LocalNotifications.schedule({ notifications });
};