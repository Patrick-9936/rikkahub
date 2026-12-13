/**
 * Chart spec sent by the model through the `chart_display` tool.
 * Mirrors `ChartSpec` from ui/src/main/java/me/rerere/ui/charts/ChartSpec.kt
 *
 * Kept free of charting-library imports so the parser stays in the chat bundle and
 * recharts is only loaded when a chart actually shows up.
 */
export type ChartStyle = "line" | "bar" | "scatter";
export type ChartScaleType = "linear" | "log";

export interface ChartAxis {
  title?: string;
  data: string[];
  min?: number;
  max?: number;
  scale: ChartScaleType;
  format?: string;
}

export interface ChartPoint {
  x: number;
  y: number;
}

export interface ChartSeries {
  name?: string;
  color?: string;
  values: number[];
  points: ChartPoint[];
}

export interface ChartSpec {
  style: ChartStyle;
  title?: string;
  xAxis: ChartAxis;
  yAxis: ChartAxis;
  series: ChartSeries[];
}

const HEX_COLOR_REGEX = /^#([0-9a-f]{3}|[0-9a-f]{6})$/i;

function readString(source: Record<string, unknown>, key: string): string | undefined {
  const value = source[key];
  return typeof value === "string" ? value : undefined;
}

function readNumber(source: Record<string, unknown>, key: string): number | undefined {
  const value = source[key];
  return typeof value === "number" && Number.isFinite(value) ? value : undefined;
}

function readRecord(value: unknown): Record<string, unknown> | null {
  if (!value || typeof value !== "object" || Array.isArray(value)) return null;
  return value as Record<string, unknown>;
}

function readNumbers(value: unknown): number[] {
  if (!Array.isArray(value)) return [];
  return value.filter((item): item is number => typeof item === "number" && Number.isFinite(item));
}

function toScaleType(value: string | undefined): ChartScaleType {
  return value === "log" ? "log" : "linear";
}

function toAxis(value: unknown): ChartAxis {
  const source = readRecord(value);
  if (!source) return { data: [], scale: "linear" };

  const data = Array.isArray(source.data)
    ? source.data.map((item) => (typeof item === "string" ? item : String(item ?? "")))
    : [];

  return {
    title: readString(source, "title")?.trim() || undefined,
    data,
    min: readNumber(source, "min"),
    max: readNumber(source, "max"),
    scale: toScaleType(readString(source, "scale")),
    format: readString(source, "format")?.trim() || undefined,
  };
}

function toSeries(value: unknown): ChartSeries | null {
  const source = readRecord(value);
  if (!source) return null;

  const points: ChartPoint[] = Array.isArray(source.points)
    ? source.points.flatMap((item) => {
        const point = readRecord(item);
        if (!point) return [];
        const x = readNumber(point, "x");
        const y = readNumber(point, "y");
        return x === undefined || y === undefined ? [] : [{ x, y }];
      })
    : [];

  const rawColor = readString(source, "color");

  return {
    name: readString(source, "name")?.trim() || undefined,
    color: rawColor && HEX_COLOR_REGEX.test(rawColor) ? rawColor : undefined,
    values: readNumbers(source.values),
    points,
  };
}

/**
 * Lenient parser for the `chart_display` tool arguments, same rules as the Android client:
 * anything that cannot be turned into a usable chart returns null and the raw JSON stays visible.
 */
export function parseChartSpec(input: unknown): ChartSpec | null {
  const source = readRecord(input);
  if (!source) return null;

  const rawStyle = readString(source, "style");
  if (rawStyle !== "line" && rawStyle !== "bar" && rawStyle !== "scatter") return null;
  const style: ChartStyle = rawStyle;

  const series = (Array.isArray(source.series) ? source.series : [])
    .map(toSeries)
    .filter((item): item is ChartSeries => item !== null)
    .filter((item) => (style === "scatter" ? item.points.length > 0 : item.values.length > 0));

  if (series.length === 0) return null;

  return {
    style,
    title: readString(source, "title")?.trim() || undefined,
    xAxis: toAxis(source.x_axis),
    yAxis: toAxis(source.y_axis),
    series,
  };
}
