/**
 * From Cloud (D114), pure part: every live expense with a receipt photo, newest first,
 * grouped by month. One tile per expense, showing its first page. A page that isn't on this phone
 * (photo retention, D74 / D99, or not downloaded yet) has no `localUri`; the screen then loads it
 * from the sync server (D93) by its key.
 */
import {
  basename,
  parseImagePathList,
  parsePhotoNames,
  photoKey,
  PHOTO_NAME_RE,
  sortPhotoNames,
} from './photoSync';

export interface GalleryRow {
  id: string;
  store: string;
  date: string;
  time: string | null;
  imagePaths: string | null;
  photos: string | null;
  /** Set when the expense is already linked to a Google Wallet payment (D78, D94). */
  walletKey: string | null;
  deletedAt: number | null;
}

export interface GalleryPage {
  name: string;
  /** Server key `<receiptId>/page-N.jpg`. */
  key: string;
  /** The file on this phone, or null when it has to be loaded from the server. */
  localUri: string | null;
}

export interface GalleryTile {
  receiptId: string;
  store: string;
  date: string;
  time: string | null;
  /** Already linked to a Google Wallet payment, so another payment can't be matched to it. */
  linked: boolean;
  pages: GalleryPage[];
}

export interface GalleryMonth {
  /** `YYYY-MM`. */
  month: string;
  tiles: GalleryTile[];
}

/** The pages of one expense: names from both columns, a local file where it exists. */
export function galleryPages(row: GalleryRow, exists: (uri: string) => boolean): GalleryPage[] {
  const local = new Map<string, string>();
  for (const uri of parseImagePathList(row.imagePaths)) {
    const name = basename(uri);
    if (PHOTO_NAME_RE.test(name) && !local.has(name) && exists(uri)) local.set(name, uri);
  }
  const names = sortPhotoNames([...parsePhotoNames(row.photos), ...local.keys()]);
  return names.map((name) => ({
    name,
    key: photoKey(row.id, name),
    localUri: local.get(name) ?? null,
  }));
}

/** Newest first (date, then time), grouped by month; expenses without photos are left out. */
export function buildGallery(
  rows: readonly GalleryRow[],
  exists: (uri: string) => boolean,
): GalleryMonth[] {
  const tiles: GalleryTile[] = [];
  for (const r of rows) {
    if (r.deletedAt != null) continue;
    const pages = galleryPages(r, exists);
    if (!pages.length) continue;
    tiles.push({
      receiptId: r.id,
      store: r.store,
      date: r.date,
      time: r.time,
      linked: r.walletKey != null,
      pages,
    });
  }
  tiles.sort(
    (a, b) =>
      b.date.localeCompare(a.date) ||
      (b.time ?? '').localeCompare(a.time ?? '') ||
      a.receiptId.localeCompare(b.receiptId),
  );
  const months: GalleryMonth[] = [];
  for (const t of tiles) {
    const month = t.date.slice(0, 7);
    const last = months[months.length - 1];
    if (last?.month === month) last.tiles.push(t);
    else months.push({ month, tiles: [t] });
  }
  return months;
}

/** "1 photo" / "12 photos". */
export function photoCountLabel(n: number): string {
  return `${n} photo${n === 1 ? '' : 's'}`;
}
