import { createContext, useContext } from "react";

export type ChartRange = {
  /** Index of the selected rangeSelector button, null when zoomed/draged. */
  buttonIndex: number | null;
  min: number;
  max: number;
};

/**
 * Mutable ref shared by every chart of the overview: when one unmounts (tab
 * switch), it writes its current range here and the next chart reads it on
 * mount so the filter survives switching between charts.
 */
export type SharedChartRange = { current: ChartRange | null };

export const SharedChartRangeContext = createContext<SharedChartRange | null>(
  null,
);

export const useSharedChartRange = () => useContext(SharedChartRangeContext);

// IANA zone of the displayed city, for the time axis of every chart.
export const ChartTimezoneContext = createContext<string | undefined>(
  undefined,
);

export const useChartTimezone = () => useContext(ChartTimezoneContext);
