import type { CapacitorConfig } from "@capacitor/cli";

const config: CapacitorConfig = {
  appId: "dev.keyof.weather",
  appName: "Weather",
  webDir: "dist",
  android: {
    // Matches the app's dark theme default (--background in src/index.css) so
    // the splash doesn't flash white before React mounts.
    backgroundColor: "#0b1120",
  },
};

export default config;