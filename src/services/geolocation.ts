import { Capacitor } from "@capacitor/core";
import type { GeolocationPlugin } from "@capacitor/geolocation";
import type { MessageKey } from "@/i18n";

// Untranslated messages for Error.message (logs, debugging); the UI renders
// getGeoErrorMessageKey(error) through t() instead, so the text follows the
// app language even when the error object is cached.
const GEO_ERROR_MESSAGES: Record<number, string> = {
  1: "Location permission denied",
  2: "Your position could not be determined",
  3: "Locating you took too long",
};

const GEO_ERROR_KEYS: Record<number, MessageKey> = {
  0: "geoError.unsupported",
  1: "geoError.denied",
  2: "geoError.unavailable",
  3: "geoError.timeout",
};

export const getGeoErrorMessageKey = (error: unknown): MessageKey =>
  error instanceof GeolocationError
    ? (GEO_ERROR_KEYS[error.code] ?? "geoError.unavailable")
    : "geoError.unavailable";

class GeolocationError extends Error {
  // Mirrors GeolocationPositionError.code: 1 = denied, 2 = unavailable,
  // 3 = timeout. 0 means the browser has no geolocation support at all.
  code: number;

  constructor(message: string, code: number) {
    super(message);
    this.name = "GeolocationError";
    this.code = code;
  }
}

export const isPermissionDenied = (error: unknown) =>
  error instanceof GeolocationError && error.code === 1;

// Denied permission and missing browser support cannot resolve themselves;
// retrying only re-spams the browser.
export const isPermanentGeolocationError = (error: unknown) =>
  error instanceof GeolocationError && (error.code === 0 || error.code === 1);

// Native Android path: the WebView's navigator.geolocation has no permission
// UI of its own, so the Capacitor plugin requests the runtime permission and
// reads the system location providers instead. The plugin instance is passed
// in (and dynamically imported by the caller) so the web bundle stays free
// of its ~200 kB of web-only code that would never run on the site.
const fetchGeolocationNative = async (
  native: GeolocationPlugin,
): Promise<GeolocationObject> => {
  let granted: boolean;
  try {
    const status = await native.checkPermissions();
    granted = status.location === "granted";
    if (!granted) {
      const requested = await native.requestPermissions();
      granted = requested.location === "granted";
    }
  } catch {
    // The plugin throws when the system location services are turned off.
    throw new GeolocationError("System location services are disabled", 2);
  }
  if (!granted) {
    throw new GeolocationError("Location permission denied", 1);
  }

  try {
    const position = await native.getCurrentPosition({
      // Same policy as the web path below: 15 s budget, accept a fix up to
      // 5 minutes old.
      timeout: 15000,
      maximumAge: 5 * 60 * 1000,
    });
    return {
      // Rounded to ~100 m so GPS jitter between reads doesn't produce a
      // new query key (and a full refetch) on every app load.
      latitude: Math.round(position.coords.latitude * 1000) / 1000,
      longitude: Math.round(position.coords.longitude * 1000) / 1000,
    };
  } catch {
    // The plugin exposes no error codes. Re-checking the permission tells a
    // permanent "denied" (code 1) from a retryable failed fix (code 2).
    const status = await native.checkPermissions().catch(() => null);
    throw new GeolocationError(
      "Native position request failed",
      status?.location === "granted" ? 2 : 1,
    );
  }
};

export const fetchGeolocation = async (): Promise<GeolocationObject> => {
  if (Capacitor.isNativePlatform()) {
    const { Geolocation } = await import("@capacitor/geolocation");
    return fetchGeolocationNative(Geolocation);
  }
  return new Promise((resolve, reject) => {
    if (!("geolocation" in navigator)) {
      reject(new GeolocationError("Geolocation is not supported", 0));
      return;
    }
    navigator.geolocation.getCurrentPosition(
      (position) =>
        resolve({
          // Rounded to ~100 m so GPS jitter between reads doesn't produce a
          // new query key (and a full refetch) on every app load.
          latitude: Math.round(position.coords.latitude * 1000) / 1000,
          longitude: Math.round(position.coords.longitude * 1000) / 1000,
        }),
      (err) =>
        reject(
          new GeolocationError(
            GEO_ERROR_MESSAGES[err.code] ?? err.message,
            err.code,
          ),
        ),
      { timeout: 15000, maximumAge: 5 * 60 * 1000 },
    );
  });
};
