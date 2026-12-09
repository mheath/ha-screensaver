import { describe, expect, it } from 'vitest';
import type { PendingUpdate } from '../../types';
import { rows, versionParts } from './model';

describe('rows', () => {
  it('draws up to ten and counts the rest', () => {
    expect(rows(3)).toEqual({ shown: 3, more: 0 });
    expect(rows(10)).toEqual({ shown: 10, more: 0 });
    expect(rows(13)).toEqual({ shown: 10, more: 3 });
  });
});

describe('versionParts', () => {
  const base: PendingUpdate = {
    id: 'u', name: 'U', pinned: false, installedVersion: '4.1.13', latestVersion: '4.3.6', installing: false,
  };

  it('shows installed → latest with latest bold', () => {
    expect(versionParts(base)).toEqual({ plain: '4.1.13 → ', bold: '4.3.6' });
  });

  it('shows Installing… while installing', () => {
    expect(versionParts({ ...base, installing: true })).toEqual({ plain: 'Installing…', bold: '' });
  });

  it('shows just latest when installed is unknown', () => {
    expect(versionParts({ ...base, installedVersion: null })).toEqual({ plain: '', bold: '4.3.6' });
  });

  it('shows just installed when latest is unknown', () => {
    expect(versionParts({ ...base, latestVersion: null })).toEqual({ plain: '4.1.13', bold: '' });
  });

  it('shows nothing when neither is known', () => {
    expect(versionParts({ ...base, installedVersion: null, latestVersion: null })).toEqual({ plain: '', bold: '' });
  });
});
