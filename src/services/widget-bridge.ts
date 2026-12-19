// Shares the active city with the native home-screen widget (phase 3). The
// widget (Kotlin, separate process) reads this key from the Capacitor
// Preferences storage and fetches its own weather from Open-Meteo.
//
// The plugin is dynamically imported so the web bundle never ships it, and
// every call is a no-op off the native platforms.
import { Capacitor } from "@capacitor/core";

export type WidgetCity = {
  name: string;
  latitude: number;
  longitude: number;
};

const WIDGET_CITY_KEY = "widget-city";

export const syncWidgetCity = async (
  city: WidgetCity | null,
): Promise<void> => {
  if (!Capacitor.isNativePlatform()) return;
  const { Preferences } = await import("@capacitor/preferences");
  if (city === null) {
    await Preferences.remove({ key: WIDGET_CITY_KEY });
    return;
  }
  await Preferences.set({
    key: WIDGET_CITY_KEY,
    value: JSON.stringify(city),
  });
};