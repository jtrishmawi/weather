import { useLanguage } from "@/hooks/use-language";
import type { MessageKey } from "@/i18n";
import { useReducedMotion } from "@/hooks/use-reduced-motion";
import {
  useChartTimezone,
  useSharedChartRange,
} from "@/components/charts/shared-chart-range";
import Highcharts from "highcharts/esm/highstock.js";
import "highcharts/esm/modules/accessibility.js";
import { HighchartsReact } from "highcharts-react-official";
import { useCallback, useMemo, useRef, useState } from "react";

type ZoomableChartProps<T extends Record<string, number> & { time: number }> = {
  kind: "line" | "bar";
  data: T[];
  dataKey: keyof T & string;
  unitKey?: MessageKey;
  color: string;
  label: MessageKey;
};

const roundTenth = (value: number) => Math.round(value * 10) / 10;

const summarize = <T extends Record<string, number> & { time: number }>(
  data: T[],
  dataKey: keyof T & string,
) => {
  if (data.length === 0) return null;
  const now = Date.now();
  let current = data[0];
  let min = data[0][dataKey];
  let max = data[0][dataKey];
  for (const d of data) {
    if (Math.abs(d.time - now) < Math.abs(current.time - now)) current = d;
    if (d[dataKey] < min) min = d[dataKey];
    if (d[dataKey] > max) max = d[dataKey];
  }
  return { current: current[dataKey], min, max };
};

export const ZoomableChart = <
  T extends Record<string, number> & { time: number },
>({
  kind,
  data,
  dataKey,
  unitKey,
  color,
  label: labelKey,
}: ZoomableChartProps<T>) => {
  const prefersReducedMotion = useReducedMotion();
  const { t, locale } = useLanguage();
  const label = t(labelKey);
  const unit = unitKey ? t(unitKey) : "";
  const summary = summarize(data, dataKey);
  // "Now" is frozen at mount so re-renders don't shift the zoom window or the
  // plot line (render purity).
  const [mountedAt] = useState(() => Date.now());
  const sharedRangeRef = useSharedChartRange();
  const timezone = useChartTimezone();
  const defaultMin = mountedAt - 2 * 60 * 60 * 1000;
  const defaultMax = mountedAt + 22 * 60 * 60 * 1000;
  // Latest rangeSelector button index: written by the buttons' click events,
  // cleared whenever the extremes change from another source (zoom, pan,
  // navigator drag). Latest window: written on every extremes change. Both
  // are mirrored into the shared range so the next chart can restore the
  // filter.
  const buttonIndexRef = useRef<number | null>(null);
  const extremesRef = useRef({ min: defaultMin, max: defaultMax });
  // Set once the chart is created and any shared range has been restored;
  // extremes events fired before that (initial build) must not publish.
  const readyRef = useRef(false);

  // Keep the shared range up to date in real time (not on unmount): React
  // renders the next chart before the outgoing chart's cleanup runs, so a
  // write at unmount would arrive too late and the next chart would read a
  // stale value.
  const publish = useCallback(() => {
    if (sharedRangeRef && readyRef.current) {
      sharedRangeRef.current = {
        buttonIndex: buttonIndexRef.current,
        ...extremesRef.current,
      };
    }
  }, [sharedRangeRef]);

  const options = useMemo<Highcharts.Options>(() => {
    // Highcharts formats dates/numbers with the Intl APIs behind lang.locale
    // (a global, so set before the chart is built). Charts stay LTR in the
    // Arabic UI — time axes conventionally read left-to-right — but their
    // labels and dates are localized.
    Highcharts.setOptions({
      lang: { locale, rangeSelectorZoom: t("chart.zoom") },
    });

    const seriesData: [number, number][] = data.map((d) => [
      d.time,
      d[dataKey],
    ]);
    const chartType = kind === "bar" ? "column" : "line";

    return {
      chart: {
        type: chartType,
        backgroundColor: "transparent",
        animation: !prefersReducedMotion,
        style: { fontFamily: "var(--font-sans)" },
        zooming: { type: "x" },
      },
      // Highcharts defaults to UTC; undefined means the device's zone.
      time: { timezone },
      title: { text: "" },
      credits: { enabled: false },
      accessibility: {
        enabled: true,
        description: unit
          ? t("chart.description", { label, unit })
          : t("chart.descriptionNoUnit", { label }),
        point: { valueSuffix: unit },
      },
      rangeSelector: {
        enabled: true,
        inputEnabled: false,
        dropdown: "never",
        // title doubles as the buttons' accessible description; without it
        // Highcharts falls back to English defaults ("View all").
        buttons: [
          {
            type: "hour",
            count: 24,
            text: t("chart.range1d"),
            title: t("chart.range1dTitle"),
            events: {
              click: () => {
                buttonIndexRef.current = 0;
                publish();
              },
            },
          },
          {
            type: "day",
            count: 3,
            text: t("chart.range3d"),
            title: t("chart.range3dTitle"),
            events: {
              click: () => {
                buttonIndexRef.current = 1;
                publish();
              },
            },
          },
          {
            type: "day",
            count: 7,
            text: t("chart.range7d"),
            title: t("chart.range7dTitle"),
            events: {
              click: () => {
                buttonIndexRef.current = 2;
                publish();
              },
            },
          },
          {
            type: "all",
            text: t("chart.rangeAll"),
            title: t("chart.rangeAllTitle"),
            events: {
              click: () => {
                buttonIndexRef.current = 3;
                publish();
              },
            },
          },
        ],
        buttonTheme: {
          fill: "var(--card)",
          stroke: "var(--border)",
          style: { color: "var(--card-foreground)" },
          states: {
            hover: { fill: "var(--muted)" },
            select: {
              fill: "var(--primary)",
              style: { color: "var(--primary-foreground)" },
            },
          },
        },
        labelStyle: { color: "var(--muted-foreground)" },
      },
      navigator: {
        enabled: true,
        series: { color, lineWidth: 1 },
        xAxis: {
          labels: { style: { color: "var(--muted-foreground)" } },
        },
      },
      scrollbar: { enabled: false },
      xAxis: {
        type: "datetime",
        lineColor: "var(--border)",
        tickColor: "var(--border)",
        labels: { style: { color: "var(--muted-foreground)" } },
        // Track the live window and whether the rangeSelector button still
        // matches it, for restoring the filter when switching charts.
        events: {
          afterSetExtremes: (e) => {
            extremesRef.current = {
              min: e.min as number,
              max: e.max as number,
            };
            // Highcharts deselects the button on any non-button extremes
            // change, so mirror that here.
            if (e.trigger !== "rangeSelectorButton") {
              buttonIndexRef.current = null;
            }
            publish();
          },
        },
        // Default to a ~1-day window centered on "now" rather than the
        // rangeSelector's own "1d" button, which anchors to the END of the
        // dataset (the last forecast day), not today. A filter shared with a
        // previously viewed chart is re-applied after creation, in the
        // HighchartsReact callback (refs can't be read during render).
        min: defaultMin,
        max: defaultMax,
        plotLines: [
          {
            value: mountedAt,
            color: "var(--accent)",
            width: 2,
            zIndex: 5,
            label: {
              text: t("chart.now"),
              style: { color: "var(--accent)" },
            },
          },
        ],
      },
      yAxis: {
        title: { text: "" },
        gridLineColor: "var(--border)",
        labels: {
          style: { color: "var(--muted-foreground)" },
          format: `{value}${unit}`,
        },
      },
      tooltip: {
        backgroundColor: "var(--card)",
        borderColor: "var(--border)",
        style: { color: "var(--card-foreground)" },
        valueSuffix: unit,
      },
      legend: { enabled: false },
      plotOptions: {
        series: {
          animation: !prefersReducedMotion,
          color,
          marker: { enabled: chartType === "line", radius: 2 },
        },
        column: { borderRadius: 2 },
      },
      series: [
        {
          type: chartType,
          name: label,
          data: seriesData,
          color,
        },
      ],
    };
  }, [
    data,
    dataKey,
    kind,
    color,
    label,
    unit,
    locale,
    t,
    timezone,
    prefersReducedMotion,
    defaultMin,
    defaultMax,
    mountedAt,
    publish,
  ]);

  return (
    <div className="flex flex-col relative h-full">
      {summary && (
        <p className="sr-only">
          {t("chart.summary", {
            label,
            current: roundTenth(summary.current),
            min: roundTenth(summary.min),
            max: roundTenth(summary.max),
            unit,
          })}
        </p>
      )}
      <div className="flex-1 min-h-64">
        <HighchartsReact
          // Remount on language change so the chart is rebuilt with the new
          // global lang.locale (chart.update doesn't re-read it).
          key={locale}
          callback={(chart: Highcharts.Chart) => {
            // Re-apply the filter shared with the previously viewed chart.
            // Runs right after chart creation, outside of render.
            readyRef.current = true;
            const saved = sharedRangeRef?.current;
            if (!saved) return;
            buttonIndexRef.current = saved.buttonIndex;
            extremesRef.current = { min: saved.min, max: saved.max };
            if (saved.buttonIndex !== null) {
              // Re-click the button: applies its range and highlights it.
              // `rangeSelector` is a stable Highstock property, absent from
              // the public typings.
              const rangeSelector = (
                chart as unknown as {
                  rangeSelector?: { clickButton?: (i: number) => void };
                }
              ).rangeSelector;
              rangeSelector?.clickButton?.(saved.buttonIndex);
            } else {
              chart.xAxis[0].setExtremes(saved.min, saved.max, true, false);
            }
          }}
          highcharts={Highcharts}
          constructorType="stockChart"
          options={options}
          containerProps={{ style: { height: "100%", width: "100%" } }}
        />
      </div>
    </div>
  );
};
