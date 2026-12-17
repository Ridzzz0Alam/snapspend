/** The Worker's receipt photo handler (D93). The phone side is tested in kotlin-app. */
import { beforeEach, describe, expect, it } from 'vitest';

import { handlePhoto, MemoryBucket, objectKey, photoPath } from '../src/photos';
import { looksLikeJpeg, MAX_PHOTO_BYTES, parsePhotoKey } from '../src/shared/photoSync';

const JPEG = (n: number) => new Uint8Array([0xff, 0xd8, 0xff, 0xe0, n, n, n]);

describe('photo keys and names', () => {
  it('accepts <receiptId>/page-N.jpg only', () => {
    expect(parsePhotoKey('abc-123/page-1.jpg')).toEqual({
      receiptId: 'abc-123',
      name: 'page-1.jpg',
    });
    for (const bad of [
      '../page-1.jpg',
      '../../etc/passwd',
      'a/b/page-1.jpg',
      'abc/page-1.png',
      'abc/page-.jpg',
      'abc/',
      '/page-1.jpg',
      'a b/page-1.jpg',
      'abc/page-1.jpg/x',
    ]) {
      expect(parsePhotoKey(bad)).toBeNull();
    }
  });

  it('recognises JPEG bytes', () => {
    expect(looksLikeJpeg(JPEG(1))).toBe(true);
    expect(looksLikeJpeg(new Uint8Array([0x89, 0x50, 0x4e, 0x47]))).toBe(false);
    expect(looksLikeJpeg(new Uint8Array([]))).toBe(false);
  });
});

describe('Worker photo handler', () => {
  let bucket: MemoryBucket;
  beforeEach(() => {
    bucket = new MemoryBucket();
  });

  it('stores a JPEG and serves it back', async () => {
    expect(await handlePhoto(bucket, 'PUT', 'r1/page-1.jpg', JPEG(7))).toEqual({
      status: 200,
      json: { stored: true },
    });
    expect([...bucket.objects.keys()]).toEqual([objectKey('r1/page-1.jpg')]);
    const got = await handlePhoto(bucket, 'GET', 'r1/page-1.jpg', null);
    expect(got).toEqual({ status: 200, jpeg: JPEG(7) });
  });

  it('404s a photo that was never uploaded', async () => {
    expect((await handlePhoto(bucket, 'GET', 'r1/page-1.jpg', null)).status).toBe(404);
  });

  it('refuses bad keys, non-JPEGs, empty and oversized bodies, other methods', async () => {
    expect((await handlePhoto(bucket, 'PUT', '../x/page-1.jpg', JPEG(1))).status).toBe(400);
    expect((await handlePhoto(bucket, 'GET', 'r1/secret.txt', null)).status).toBe(400);
    expect(
      (await handlePhoto(bucket, 'PUT', 'r1/page-1.jpg', new Uint8Array([1, 2, 3, 4]))).status,
    ).toBe(400);
    expect((await handlePhoto(bucket, 'PUT', 'r1/page-1.jpg', new Uint8Array(0))).status).toBe(400);
    const big = new Uint8Array(MAX_PHOTO_BYTES + 1);
    big.set([0xff, 0xd8, 0xff]);
    expect((await handlePhoto(bucket, 'PUT', 'r1/page-1.jpg', big)).status).toBe(413);
    expect((await handlePhoto(bucket, 'DELETE', 'r1/page-1.jpg', null)).status).toBe(405);
    expect(bucket.objects.size).toBe(0);
  });

  it('extracts the key from the path, and treats a malformed escape as a bad key', async () => {
    expect(photoPath('/v1/photos/r1/page-1.jpg')).toBe('r1/page-1.jpg');
    expect(photoPath('/v1/photos/r1%2F..%2Fpage-1.jpg')).toBe('r1/../page-1.jpg');
    expect(photoPath('/v1/sync')).toBeNull();
    expect(photoPath('/v1/photos/%E0%A4%A')).toBe('');
    expect((await handlePhoto(bucket, 'GET', '', null)).status).toBe(400);
  });
});
