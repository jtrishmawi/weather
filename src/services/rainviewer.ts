type RainViewerFrame = {
  time: number;
  path: string;
};

type RainViewerResponse = {
  radar: {
    past: RainViewerFrame[];
    nowcast: RainViewerFrame[];
  };
};

// RainViewer's satellite.infrared feed is discontinued (the API always
// returns an empty array), so only the radar past frames are used.
export const fetchRadarUrl = async (): Promise<string | null> => {
  const response = await fetch(
    "https://api.rainviewer.com/public/weather-maps.json",
  );
  if (!response.ok) return null;

  const data: RainViewerResponse = await response.json();
  const host = "https://tilecache.rainviewer.com";

  const radarFrames = data.radar?.past ?? [];
  if (radarFrames.length === 0) return null;

  // Latest past frame: {host}{path}/256/{z}/{x}/{y}/2/1_1.png
  const frame = radarFrames[radarFrames.length - 1];
  return `${host}${frame.path}/256/{z}/{x}/{y}/2/1_1.png`;
};