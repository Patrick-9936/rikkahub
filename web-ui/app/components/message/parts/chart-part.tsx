import * as React from "react";
import { useTranslation } from "react-i18next";
import { ChartColumn, ChartLine, ChartScatter, Table } from "lucide-react";
import {
  Bar,
  BarChart,
  CartesianGrid,
  Line,
  LineChart,
  ResponsiveContainer,
  Scatter,
  ScatterChart,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";

import { cn } from "~/lib/utils";

import type { ChartSeries, ChartSpec, ChartStyle } from "./chart-spec";

/** Chart rendering lives here; the spec itself is parsed in ./chart-spec. */
export type ChartDisplayMode = "chart" | "table";
type ChartDomain = [number | "auto", number | "auto"];

// --chart-1..5 come from the theme; the rest falls back to the Android palette so
// wide charts still get distinct colors.
const CHART_TOKENS = ["1", "2", "3", "4", "5"].map((index) => `var(--chart-${index})`);
const EXTENDED_PALETTE = [
  "#4A7FD6",
  "#E2774A",
  "#4FAE7B",
  "#9B6FD1",
  "#D9A93A",
  "#D65C8A",
  "#3FA7B5",
  "#B0694E",
  "#7D9A3E",
  "#5F7896",
  "#E0605F",
  "#8C8C8C",
];

const CATEGORY_KEY = "label";
const AXIS_TICK_STYLE = { fontSize: 11, fill: "var(--muted-foreground)" };

function seriesColor(series: ChartSeries, index: number): string {
  if (series.color) return series.color;
  const token = CHART_TOKENS[index];
  if (token) return token;
  return EXTENDED_PALETTE[index % EXTENDED_PALETTE.length];
}

// Supports the f-style formats the tool documents: ".1f", ",.0f", ".0%", ",d".
// Everything else (e.g. strftime) falls back to a magnitude-aware default.
const NUMBER_FORMAT_REGEX = /^(,)?(?:\.(\d+))?([fd%])$/;

function formatChartNumber(
  value: number,
  format?: string,
  decimals?: number,
  locale?: string,
): string {
  if (!Number.isFinite(value)) return "-";

  const match = format ? NUMBER_FORMAT_REGEX.exec(format.trim()) : null;
  if (match) {
    const grouping = Boolean(match[1]);
    const digits = match[3] === "d" ? 0 : Number.parseInt(match[2] ?? "0", 10);
    const formatted = new Intl.NumberFormat(locale, {
      useGrouping: grouping,
      minimumFractionDigits: digits,
      maximumFractionDigits: digits,
    }).format(match[3] === "%" ? value * 100 : value);
    return match[3] === "%" ? `${formatted}%` : formatted;
  }

  const magnitude = Math.abs(value);
  const fractionDigits = decimals ?? (magnitude >= 100 ? 2 : magnitude >= 1 ? 4 : 6);

  return new Intl.NumberFormat(locale, {
    useGrouping: magnitude >= 10_000,
    minimumFractionDigits: decimals ?? 0,
    maximumFractionDigits: fractionDigits,
  }).format(value);
}

interface ChartCategoryRow {
  label: string;
  [seriesKey: string]: string | number;
}

function buildCategoryRows(spec: ChartSpec, seriesKeys: string[]): ChartCategoryRow[] {
  const count = Math.max(
    spec.xAxis.data.length,
    ...spec.series.map((series) => series.values.length),
  );
  if (count <= 0 || !Number.isFinite(count)) return [];

  return Array.from({ length: count }, (_, index) => {
    const row: ChartCategoryRow = {
      label: spec.xAxis.data[index] ?? String(index + 1),
    };
    spec.series.forEach((series, seriesIndex) => {
      const value = series.values[index];
      if (typeof value === "number" && Number.isFinite(value)) {
        row[seriesKeys[seriesIndex]] = value;
      }
    });
    return row;
  });
}

function toNumeric(value: unknown): number | null {
  if (typeof value === "number" && Number.isFinite(value)) return value;
  if (typeof value === "string" && value.trim() !== "") {
    const parsed = Number(value);
    return Number.isFinite(parsed) ? parsed : null;
  }
  return null;
}

const TOOLTIP_CONTENT_STYLE: React.CSSProperties = {
  borderRadius: "0.5rem",
  border: "1px solid var(--border)",
  background: "var(--popover)",
  color: "var(--popover-foreground)",
  fontSize: 12,
  padding: "6px 10px",
  boxShadow: "0 4px 12px rgb(0 0 0 / 0.08)",
};

function buildTooltipFormatter(format?: string, locale?: string) {
  return (value: unknown, name: unknown): [string, string] => [
    formatChartNumber(toNumeric(value) ?? Number.NaN, format, undefined, locale),
    typeof name === "string" ? name : "",
  ];
}

function ChartPlot({
  spec,
  colors,
  names,
}: {
  spec: ChartSpec;
  colors: string[];
  names: string[];
}) {
  const { i18n } = useTranslation();
  const locale = i18n.resolvedLanguage;
  const seriesKeys = React.useMemo(() => spec.series.map((_, index) => `s${index}`), [spec.series]);
  const rows = React.useMemo(
    () => (spec.style === "scatter" ? [] : buildCategoryRows(spec, seriesKeys)),
    [spec.style, seriesKeys, spec],
  );

  const xDomain: ChartDomain | undefined =
    spec.xAxis.min !== undefined || spec.xAxis.max !== undefined
      ? [spec.xAxis.min ?? "auto", spec.xAxis.max ?? "auto"]
      : undefined;
  const yDomain: ChartDomain | undefined =
    spec.yAxis.min !== undefined || spec.yAxis.max !== undefined
      ? [spec.yAxis.min ?? "auto", spec.yAxis.max ?? "auto"]
      : undefined;
  const xTickFormatter = (value: unknown) => {
    const numeric = toNumeric(value);
    return numeric === null
      ? String(value ?? "")
      : formatChartNumber(numeric, spec.xAxis.format, undefined, locale);
  };
  const yTickFormatter = (value: unknown) => {
    const numeric = toNumeric(value);
    return numeric === null
      ? String(value ?? "")
      : formatChartNumber(numeric, spec.yAxis.format, undefined, locale);
  };
  const tooltip = (format?: string) => (
    <Tooltip
      contentStyle={TOOLTIP_CONTENT_STYLE}
      cursor={{ fill: "var(--muted)", fillOpacity: 0.4, stroke: "var(--border)" }}
      formatter={buildTooltipFormatter(format, locale)}
      isAnimationActive={false}
    />
  );

  if (spec.style === "scatter") {
    return (
      <ScatterChart margin={{ top: 4, right: 8, bottom: 0, left: 0 }}>
        <CartesianGrid stroke="var(--border)" strokeDasharray="3 3" />
        <XAxis
          dataKey="x"
          domain={xDomain}
          name={spec.xAxis.title}
          scale={spec.xAxis.scale}
          tick={AXIS_TICK_STYLE}
          tickFormatter={xTickFormatter}
          tickLine={false}
          type="number"
        />
        <YAxis
          dataKey="y"
          domain={yDomain}
          name={spec.yAxis.title}
          scale={spec.yAxis.scale}
          tick={AXIS_TICK_STYLE}
          tickFormatter={yTickFormatter}
          tickLine={false}
          type="number"
          width={48}
        />
        {tooltip(spec.yAxis.format)}
        {spec.series.map((series, index) => (
          <Scatter
            data={series.points}
            fill={colors[index]}
            fillOpacity={0.85}
            key={`series-${index}`}
            name={names[index]}
          />
        ))}
      </ScatterChart>
    );
  }

  const sharedAxes = (
    <>
      <CartesianGrid stroke="var(--border)" strokeDasharray="3 3" vertical={false} />
      <XAxis
        dataKey={CATEGORY_KEY}
        interval="preserveStartEnd"
        minTickGap={8}
        tick={AXIS_TICK_STYLE}
        tickLine={false}
      />
      <YAxis
        domain={spec.style === "bar" ? undefined : yDomain}
        scale={spec.yAxis.scale}
        tick={AXIS_TICK_STYLE}
        tickFormatter={yTickFormatter}
        tickLine={false}
        type="number"
        width={48}
      />
      {tooltip(spec.yAxis.format)}
    </>
  );

  if (spec.style === "bar") {
    return (
      <BarChart data={rows} margin={{ top: 4, right: 8, bottom: 0, left: 0 }}>
        {sharedAxes}
        {spec.series.map((series, index) => (
          <Bar
            dataKey={seriesKeys[index]}
            fill={colors[index]}
            key={`series-${index}`}
            maxBarSize={40}
            name={names[index]}
            radius={[4, 4, 0, 0]}
          />
        ))}
      </BarChart>
    );
  }

  return (
    <LineChart data={rows} margin={{ top: 4, right: 8, bottom: 0, left: 0 }}>
      {sharedAxes}
      {spec.series.map((series, index) => (
        <Line
          connectNulls={false}
          dataKey={seriesKeys[index]}
          dot={rows.length <= 40 ? { r: 2.5, strokeWidth: 0 } : false}
          key={`series-${index}`}
          name={names[index]}
          stroke={colors[index]}
          strokeWidth={2}
          type="monotone"
        />
      ))}
    </LineChart>
  );
}

function ChartTable({
  spec,
  colors,
  names,
  locale,
  seriesHeader,
  className,
}: {
  spec: ChartSpec;
  colors: string[];
  names: string[];
  locale?: string;
  seriesHeader: string;
  className?: string;
}) {
  const headers =
    spec.style === "scatter"
      ? [seriesHeader, spec.xAxis.title ?? "x", spec.yAxis.title ?? "y"]
      : [spec.xAxis.title ?? "", ...names];

  const rows: React.ReactNode[][] =
    spec.style === "scatter"
      ? spec.series.flatMap((series, index) =>
          series.points.map((point, pointIndex) => [
            <span className="inline-flex items-center gap-1.5" key={`name-${index}-${pointIndex}`}>
              <span
                className="size-2 shrink-0 rounded-[2px]"
                style={{ backgroundColor: colors[index] }}
              />
              {names[index]}
            </span>,
            formatChartNumber(point.x, spec.xAxis.format, undefined, locale),
            formatChartNumber(point.y, spec.yAxis.format, undefined, locale),
          ]),
        )
      : buildCategoryRows(
          spec,
          spec.series.map((_, index) => `s${index}`),
        ).map((row) => [
          row.label,
          ...spec.series.map((_, index) =>
            typeof row[`s${index}`] === "number"
              ? formatChartNumber(row[`s${index}`] as number, spec.yAxis.format, undefined, locale)
              : "-",
          ),
        ]);

  return (
    <div className={cn("max-h-[320px] overflow-auto rounded-lg border", className)}>
      <table className="w-full border-collapse text-xs">
        <thead className="sticky top-0 bg-muted/70 backdrop-blur">
          <tr>
            {headers.map((header, index) => (
              <th
                className={cn(
                  "px-2.5 py-1.5 font-medium text-muted-foreground",
                  index === 0 ? "text-left" : "text-right",
                )}
                key={`header-${index}`}
              >
                {index > 0 && spec.style !== "scatter" ? (
                  <span className="inline-flex items-center gap-1.5">
                    <span
                      className="size-2 shrink-0 rounded-[2px]"
                      style={{ backgroundColor: colors[index - 1] }}
                    />
                    {header}
                  </span>
                ) : (
                  header
                )}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {rows.map((row, rowIndex) => (
            <tr className="border-t" key={`row-${rowIndex}`}>
              {row.map((cell, cellIndex) => (
                <td
                  className={cn(
                    "px-2.5 py-1.5",
                    cellIndex === 0 ? "text-left text-foreground" : "text-right tabular-nums",
                  )}
                  key={`cell-${rowIndex}-${cellIndex}`}
                >
                  {cell}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

function ChartModeToggle({
  style,
  mode,
  onModeChange,
}: {
  style: ChartStyle;
  mode: ChartDisplayMode;
  onModeChange: (mode: ChartDisplayMode) => void;
}) {
  const { t } = useTranslation("message");
  const StyleIcon = style === "bar" ? ChartColumn : style === "scatter" ? ChartScatter : ChartLine;
  const options: Array<{
    value: ChartDisplayMode;
    icon: React.ComponentType<{ className?: string }>;
    label: string;
  }> = [
    { value: "chart", icon: StyleIcon, label: t("chart_part.mode_chart") },
    { value: "table", icon: Table, label: t("chart_part.mode_table") },
  ];

  return (
    <div className="flex shrink-0 items-center gap-0.5 rounded-lg bg-muted p-0.5">
      {options.map((option) => {
        const Icon = option.icon;
        const selected = mode === option.value;
        return (
          <button
            aria-label={option.label}
            aria-pressed={selected}
            className={cn(
              "flex size-6 items-center justify-center rounded-md transition-colors",
              selected
                ? "bg-card text-foreground shadow-sm"
                : "text-muted-foreground hover:text-foreground",
            )}
            key={option.value}
            onClick={() => onModeChange(option.value)}
            title={option.label}
            type="button"
          >
            <Icon className="size-3.5" />
          </button>
        );
      })}
    </div>
  );
}

export interface ChartCardProps {
  spec: ChartSpec;
  className?: string;
  initialMode?: ChartDisplayMode;
}

/**
 * Chart card: title, chart/table switch, plot area and legend.
 * Same behavior as `ChartCard` on Android.
 */
export function ChartCard({ spec, className, initialMode = "chart" }: ChartCardProps) {
  const { t, i18n } = useTranslation("message");
  const [mode, setMode] = React.useState<ChartDisplayMode>(initialMode);

  const colors = React.useMemo(
    () => spec.series.map((series, index) => seriesColor(series, index)),
    [spec.series],
  );
  const names = React.useMemo(
    () =>
      spec.series.map(
        (series, index) => series.name ?? t("chart_part.series_name", { index: index + 1 }),
      ),
    [spec.series, t],
  );
  const showLegend = spec.series.length > 1 || spec.series.some((series) => series.name);

  return (
    <div className={cn("w-full rounded-2xl border bg-card p-4 text-card-foreground", className)}>
      <div className="flex items-start gap-2">
        <div className="min-w-0 flex-1">
          {spec.title ? (
            <div className="truncate text-sm font-semibold" title={spec.title}>
              {spec.title}
            </div>
          ) : null}
          {mode === "chart" && spec.yAxis.title ? (
            <div className="text-muted-foreground text-xs">{spec.yAxis.title}</div>
          ) : null}
        </div>
        <ChartModeToggle mode={mode} onModeChange={setMode} style={spec.style} />
      </div>

      {mode === "chart" ? (
        <div className="mt-3 space-y-2">
          <div className="h-[220px] w-full">
            <ResponsiveContainer height="100%" width="100%">
              <ChartPlot colors={colors} names={names} spec={spec} />
            </ResponsiveContainer>
          </div>

          {spec.xAxis.title ? (
            <div className="text-muted-foreground text-center text-xs">{spec.xAxis.title}</div>
          ) : null}

          {showLegend ? (
            <div className="flex flex-wrap gap-x-4 gap-y-1">
              {spec.series.map((_, index) => (
                <span className="inline-flex items-center gap-1.5 text-xs" key={`legend-${index}`}>
                  <span
                    className="size-2.5 shrink-0 rounded-[2px]"
                    style={{ backgroundColor: colors[index] }}
                  />
                  {names[index]}
                </span>
              ))}
            </div>
          ) : null}
        </div>
      ) : (
        <ChartTable
          className="mt-3"
          colors={colors}
          locale={i18n.resolvedLanguage}
          names={names}
          seriesHeader={t("chart_part.series")}
          spec={spec}
        />
      )}
    </div>
  );
}

export default ChartCard;
