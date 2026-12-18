import { Bell, BellOff } from "lucide-react";
import { useEffect, useRef, useState } from "react";

import { Button } from "@/components/ui/button";
import { computeWeatherAlerts } from "@/lib/alert-rules";
import { announce } from "@/lib/announcer";
import { useLanguage } from "@/hooks/use-language";
import {
  cancelWeatherAlerts,
  checkNotificationPermission,
  ensureNotificationPermission,
  isAlertsSupported,
  syncWeatherAlerts,
} from "@/services/weather-alerts";

// App-only feature (local notifications don't exist on the site): the toggle
// renders nothing on web, so the site UI is untouched.
const STORAGE_KEY = "weather-alerts-enabled";

const loadEnabled = () => {
  try {
    return localStorage.getItem(STORAGE_KEY) === "true";
  } catch {
    return false;
  }
};

type AlertsToggleProps = {
  weather: WeatherObject;
  // Name shown in the notification bodies; the label of the selected city.
  cityLabel: string;
};

export function AlertsToggle({ weather, cityLabel }: AlertsToggleProps) {
  const { t, lang } = useLanguage();
  const [enabled, setEnabled] = useState(loadEnabled);

  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_KEY, String(enabled));
    } catch {
      // Persistence is best-effort; the session still works in memory.
    }
  }, [enabled]);

  // Permission may have been revoked in system settings since last session:
  // drop the toggle back to off rather than silently scheduling nothing.
  const permissionChecked = useRef(false);
  useEffect(() => {
    if (!isAlertsSupported() || !enabled || permissionChecked.current) return;
    permissionChecked.current = true;
    void checkNotificationPermission().then((granted) => {
      if (!granted) setEnabled(false);
    });
  }, [enabled]);

  // Reschedule on every weather refetch, city switch or language change:
  // notifications carry fixed texts and times, so they are rebuilt from
  // scratch each time (old ones are cancelled inside syncWeatherAlerts).
  useEffect(() => {
    if (!isAlertsSupported() || !enabled) return;
    void syncWeatherAlerts(computeWeatherAlerts(weather), {
      lang,
      cityName: cityLabel,
    }).catch(() => {
      // Scheduling is best-effort; a failed sync must not break the app.
    });
  }, [enabled, weather, cityLabel, lang]);

  if (!isAlertsSupported()) return null;

  const handleToggle = async () => {
    if (enabled) {
      setEnabled(false);
      void cancelWeatherAlerts().catch(() => {});
      announce(t("alerts.disabled"));
      return;
    }
    // The system permission is asked for on activation only, never at launch
    // (Android 13+ requires the request to follow a user gesture anyway).
    const granted = await ensureNotificationPermission();
    if (!granted) {
      announce(t("alerts.permissionDenied"));
      return;
    }
    permissionChecked.current = true;
    setEnabled(true);
    announce(t("alerts.enabled"));
  };

  return (
    <Button
      onClick={() => void handleToggle()}
      variant="outline"
      size="icon"
      aria-pressed={enabled}
    >
      {enabled ? (
        <Bell aria-hidden="true" className="h-[1.2rem] w-[1.2rem]" />
      ) : (
        <BellOff aria-hidden="true" className="h-[1.2rem] w-[1.2rem]" />
      )}
      <span className="sr-only">
        {enabled ? t("alerts.disable") : t("alerts.enable")}
      </span>
    </Button>
  );
}