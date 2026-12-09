/** From Cloud (D114): pages, order, month groups and Wallet links. */
import { buildGallery, galleryPages, photoCountLabel, type GalleryRow } from '@/lib/photoGallery';

const row = (over: Partial<GalleryRow>): GalleryRow => ({
  id: 'r1',
  store: 'Tesco',
  date: '2026-12-08',
  time: null,
  imagePaths: null,
  photos: null,
  walletKey: null,
  deletedAt: null,
  ...over,
});

const all = () => true;
const none = () => false;

describe('galleryPages', () => {
  it('joins synced names and local files in page order', () => {
    const pages = galleryPages(
      row({
        imagePaths: JSON.stringify(['file:///doc/receipts/r1/page-2.jpg']),
        photos: JSON.stringify(['page-1.jpg', 'page-2.jpg']),
      }),
      all,
    );
    expect(pages).toEqual([
      { name: 'page-1.jpg', key: 'r1/page-1.jpg', localUri: null },
      { name: 'page-2.jpg', key: 'r1/page-2.jpg', localUri: 'file:///doc/receipts/r1/page-2.jpg' },
    ]);
  });

  it('treats a missing local file as one to load from the server', () => {
    const pages = galleryPages(
      row({
        imagePaths: JSON.stringify(['file:///doc/receipts/r1/page-1.jpg']),
        photos: JSON.stringify(['page-1.jpg']),
      }),
      none,
    );
    expect(pages).toEqual([{ name: 'page-1.jpg', key: 'r1/page-1.jpg', localUri: null }]);
  });

  it('ignores files that are not receipt pages and broken JSON', () => {
    expect(galleryPages(row({ imagePaths: '["file:///x/other.png"]' }), all)).toEqual([]);
    expect(galleryPages(row({ imagePaths: 'not json', photos: '{' }), all)).toEqual([]);
  });
});

describe('buildGallery', () => {
  const p = JSON.stringify(['page-1.jpg']);

  it('lists expenses with photos, newest first, grouped by month', () => {
    const months = buildGallery(
      [
        row({ id: 'a', date: '2026-11-30', photos: p }),
        row({ id: 'b', date: '2026-12-08', time: '09:00', photos: p }),
        row({ id: 'c', date: '2026-12-08', time: '17:44', photos: p }),
        row({ id: 'd', date: '2026-12-09' }), // no photo
        row({ id: 'e', date: '2026-12-09', photos: p, deletedAt: 1 }), // deleted
      ],
      all,
    );
    expect(months.map((m) => [m.month, m.tiles.map((t) => t.receiptId)])).toEqual([
      ['2026-12', ['c', 'b']],
      ['2026-11', ['a']],
    ]);
  });

  it('marks expenses already linked to a Google Wallet payment', () => {
    const [month] = buildGallery(
      [
        row({ id: 'a', photos: p, walletKey: 'wallet-1' }),
        row({ id: 'b', date: '2026-12-07', photos: p }),
      ],
      all,
    );
    expect(month!.tiles.map((t) => [t.receiptId, t.linked])).toEqual([
      ['a', true],
      ['b', false],
    ]);
  });

  it('is empty when nothing has a photo', () => {
    expect(buildGallery([row({})], all)).toEqual([]);
  });
});

it('photoCountLabel', () => {
  expect(photoCountLabel(1)).toBe('1 photo');
  expect(photoCountLabel(0)).toBe('0 photos');
  expect(photoCountLabel(12)).toBe('12 photos');
});
