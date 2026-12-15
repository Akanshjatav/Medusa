/** The state of a list page, kept in the address so that going back returns to it. */
export type Direction = 'asc' | 'desc';

/** Anything that is not a page number means the first page, 0. */
export function toPage(value: unknown): number {
  return Math.max(0, Math.trunc(Number(value)) || 0);
}

export function toText(value: unknown): string {
  return typeof value === 'string' ? value : '';
}

export function toDirection(value: unknown): Direction | undefined {
  return value === 'asc' || value === 'desc' ? value : undefined;
}

/** Only the given column names, so the address cannot ask the backend for another sort. */
export function toSort<T extends string>(allowed: readonly T[]) {
  return (value: unknown): T | undefined => allowed.find((column) => column === value);
}

/**
 * The address parameters for a change to a list. Empty values are left out of the address, and
 * any change other than turning the page starts again on the first page.
 */
export function listParams(
  change: Record<string, string | number>,
): Record<string, string | number | null> {
  const params: Record<string, string | number | null> = { page: null };
  for (const [key, value] of Object.entries(change)) {
    params[key] = value || null;
  }
  return params;
}
