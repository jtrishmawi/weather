import { Bell, BellOff, XIcon } from "lucide-react";
import { useEffect, useId, useRef, useState, type ReactNode } from "react";

import { Button } from "@/components/ui/button";
import { useLanguage } from "@/hooks/use-language";
import type { MessageKey } from "@/i18n";
import {
  LEAD_MINUTES,
  parseAlertSettings,
  SENSITIVITIES,
  type AlertSettings,
} from "@/lib/alert-settings";
import { announce } from "@/lib/announcer";
import {
  cancelLegacyAlerts,
  checkNotificationPermission,
  isAlertsSupported,
  requestNotificationPermission,
  syncAlertSettings,
} from "@/services/weather-alerts";

const STORAGE_KEY = "weather-alerts-settings";
const LEGACY_STORAGE_KEY = "weather-alerts-enabled";

const SENSITIVITY_LABELS: Record<AlertSettings["sensitivity"], MessageKey> = {
  any: "alerts.sensitivity.any",
  normal: "alerts.sensitivity.normal",
  heavy: "alerts.sensitivity.heavy",
};

const HOURS = Array.from({ length: 24 }, (_, hour) => hour);

const loadSettings = () => {
  try {
    return parseAlertSettings(
      localStorage.getItem(STORAGE_KEY),
      localStorage.getItem(LEGACY_STORAGE_KEY),
    );
  } catch {
    return parseAlertSettings(null);
  }
};

const CheckRow = ({
  checked,
  onChange,
  children,
}: {
  checked: boolean;
  onChange: (checked: boolean) => void;
  children: ReactNode;
}) => (
  <label className="flex min-h-9 items-center justify-between gap-3">
    <span>{children}</span>
    <input
      type="checkbox"
      className="size-5 shrink-0 accent-primary"
      checked={checked}
      onChange={(e) => onChange(e.target.checked)}
    />
  </label>
);

const Choice = <T extends string | number>({
  legend,
  options,
  value,
  label,
  onChange,
}: {
  legend: string;
  options: readonly T[];
  value: T;
  label: (option: T) => string;
  onChange: (option: T) => void;
}) => {
  const name = useId();
  return (
    <fieldset>
      <legend className="mb-1.5 font-medium">{legend}</legend>
      <div className="grid auto-cols-fr grid-flow-col gap-1 rounded-lg bg-muted p-1">
        {options.map((option) => (
          <label
            key={option}
            className="flex min-h-9 cursor-pointer items-center justify-center rounded-md px-1.5 text-center leading-tight text-muted-foreground has-checked:bg-background has-checked:font-medium has-checked:text-foreground has-checked:shadow-xs has-focus-visible:ring-[3px] has-focus-visible:ring-ring/50"
          >
            <input
              type="radio"
              className="sr-only"
              name={name}
              checked={option === value}
              onChange={() => onChange(option)}
            />
            {label(option)}
          </label>
        ))}
      </div>
    </fieldset>
  );
};

// App-only feature: the site renders nothing here.
export const AlertsSettings = () =>
  isAlertsSupported() ? <AlertsSettingsPanel /> : null;

const AlertsSettingsPanel = () => {
  const { t, lang, locale } = useLanguage();
  const [settings, setSettings] = useState(loadSettings);
  const [open, setOpen] = useState(false);
  const [blocked, setBlocked] = useState(false);
  const triggerRef = useRef<HTMLButtonElement>(null);
  const headingRef = useRef<HTMLHeadingElement>(null);
  const headingId = useId();

  const update = (change: Partial<AlertSettings>) =>
    setSettings((s) => ({ ...s, ...change }));

  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(settings));
    } catch {
      // Persistence is best-effort; the session still works in memory.
    }
    void syncAlertSettings(settings, lang).catch(() => {
      // Best-effort: the native side keeps the last settings it received.
    });
  }, [settings, lang]);

  // Once per launch: drop what older versions had scheduled, and turn the
  // alerts off if the permission was revoked in the system settings.
  const launchChecked = useRef(false);
  useEffect(() => {
    if (launchChecked.current) return;
    launchChecked.current = true;
    void cancelLegacyAlerts().catch(() => {});
    if (!settings.enabled) return;
    void checkNotificationPermission()
      .then((granted) => {
        if (!granted) setSettings((s) => ({ ...s, enabled: false }));
      })
      .catch(() => {});
  }, [settings.enabled]);

  useEffect(() => {
    if (open) headingRef.current?.focus();
  }, [open]);

  const close = () => {
    setOpen(false);
    triggerRef.current?.focus();
  };

  const toggleEnabled = async (enabled: boolean) => {
    setBlocked(false);
    if (enabled) {
      // The system permission is asked for here only, never at launch.
      const granted = await requestNotificationPermission().catch(() => false);
      if (!granted) {
        setBlocked(true);
        announce(t("alerts.permissionDenied"));
        return;
      }
    }
    update({ enabled });
    announce(t(enabled ? "alerts.enabled" : "alerts.disabled"));
  };

  const hourFormat = new Intl.DateTimeFormat(locale, {
    hour: "2-digit",
    minute: "2-digit",
  });
  const hourSelect = (key: "quietStart" | "quietEnd", label: string) => (
    <select
      aria-label={label}
      className="h-9 rounded-md border bg-background px-2"
      value={settings[key]}
      onChange={(e) => update({ [key]: Number(e.target.value) })}
    >
      {HOURS.map((hour) => (
        <option key={hour} value={hour}>
          {hourFormat.format(new Date(2026, 0, 1, hour))}
        </option>
      ))}
    </select>
  );

  const Icon = settings.enabled ? Bell : BellOff;

  return (
    <div className="relative">
      <Button
        ref={triggerRef}
        variant="outline"
        size="icon"
        aria-expanded={open}
        aria-label={t(
          settings.enabled ? "alerts.settingsOn" : "alerts.settingsOff",
        )}
        onClick={() => (open ? close() : setOpen(true))}
      >
        <Icon aria-hidden="true" className="size-[1.2rem]" />
      </Button>
      {open && (
        <section
          aria-labelledby={headingId}
          onKeyDown={(e) => {
            if (e.key === "Escape") close();
          }}
          className="fixed inset-x-2 top-16 z-401 max-h-[min(80vh,40rem)] overflow-y-auto rounded-lg border bg-background p-4 text-sm shadow-lg sm:absolute sm:inset-x-auto sm:inset-e-0 sm:top-full sm:mt-2 sm:w-96 sm:max-w-[calc(100vw-1rem)]"
        >
          <div className="flex items-center justify-between gap-2">
            <h2
              id={headingId}
              ref={headingRef}
              tabIndex={-1}
              className="text-lg font-semibold outline-none"
            >
              {t("alerts.heading")}
            </h2>
            <Button
              variant="ghost"
              size="icon"
              aria-label={t("alerts.close")}
              onClick={close}
            >
              <XIcon aria-hidden="true" focusable="false" />
            </Button>
          </div>
          <div className="mt-2 space-y-4">
            <CheckRow
              checked={settings.enabled}
              onChange={(enabled) => void toggleEnabled(enabled)}
            >
              <span className="font-medium">{t("alerts.enable")}</span>
            </CheckRow>
            {blocked && (
              <p className="text-destructive">{t("alerts.permissionDenied")}</p>
            )}
            {settings.enabled && (
              <>
                <Choice
                  legend={t("alerts.sensitivity")}
                  options={SENSITIVITIES}
                  value={settings.sensitivity}
                  label={(option) => t(SENSITIVITY_LABELS[option])}
                  onChange={(sensitivity) => update({ sensitivity })}
                />
                <Choice
                  legend={t("alerts.lead")}
                  options={LEAD_MINUTES}
                  value={settings.leadMinutes}
                  label={(minutes) => t("alerts.leadOption", { minutes })}
                  onChange={(leadMinutes) => update({ leadMinutes })}
                />
                <div>
                  <CheckRow
                    checked={settings.rain}
                    onChange={(rain) => update({ rain })}
                  >
                    {t("alerts.typeRain")}
                  </CheckRow>
                  <CheckRow
                    checked={settings.clearing}
                    onChange={(clearing) => update({ clearing })}
                  >
                    {t("alerts.typeClearing")}
                  </CheckRow>
                  <CheckRow
                    checked={settings.quiet}
                    onChange={(quiet) => update({ quiet })}
                  >
                    {t("alerts.quiet")}
                  </CheckRow>
                  {settings.quiet && (
                    <div className="flex items-center justify-end gap-2">
                      {hourSelect("quietStart", t("alerts.quietStart"))}
                      <span aria-hidden="true">–</span>
                      {hourSelect("quietEnd", t("alerts.quietEnd"))}
                    </div>
                  )}
                </div>
                <p className="text-xs text-muted-foreground">
                  {t("alerts.hint")}
                </p>
              </>
            )}
          </div>
        </section>
      )}
    </div>
  );
};
