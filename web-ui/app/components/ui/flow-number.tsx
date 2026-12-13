import NumberFlow, { type Format } from "@number-flow/react"

export interface FlowNumberProps {
  value: number
  /** Intl.NumberFormat options, e.g. `{ minimumFractionDigits: 1 }`. */
  format?: Format
  /** Locale used for grouping and decimal separators. */
  locales?: string
  className?: string
}

/**
 * Animated number (MIT, `@number-flow/react`). Follows the app locale for grouping and
 * decimal separators, and respects `prefers-reduced-motion`.
 */
export function FlowNumber({ value, format, locales, className }: FlowNumberProps) {
  return (
    <NumberFlow
      className={className}
      format={format}
      locales={locales}
      respectMotionPreference
      value={value}
    />
  )
}
