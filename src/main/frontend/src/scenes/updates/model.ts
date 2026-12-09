import type { PendingUpdate } from '../../types';

/** Most updates drawn on screen; any beyond this are counted as "and N more". */
export const MAX_ROWS = 10;

/** How many updates to draw and how many are left out. */
export function rows(count: number): { shown: number; more: number } {
  const shown = Math.min(count, MAX_ROWS);
  return { shown, more: count - shown };
}

/** The version column: `plain` text followed by `bold` text (the version to install). */
export function versionParts(update: PendingUpdate): { plain: string; bold: string } {
  if (update.installing) {
    return { plain: 'Installing…', bold: '' };
  }
  const { installedVersion: installed, latestVersion: latest } = update;
  if (installed !== null && latest !== null) {
    return { plain: `${installed} → `, bold: latest };
  }
  return { plain: installed ?? '', bold: latest ?? '' };
}
