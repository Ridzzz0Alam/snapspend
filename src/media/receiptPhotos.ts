/**
 * The receipt photos of an expense that are on this phone. `imagePaths` is a JSON list of file
 * URIs; photos removed by retention (D74, D99) or not downloaded yet are left out.
 */
import { File } from 'expo-file-system';

export function fileExists(uri: string): boolean {
  try {
    return new File(uri).exists;
  } catch {
    return false;
  }
}

export function localPhotoUris(json: string | null): string[] {
  if (!json) return [];
  try {
    const v: unknown = JSON.parse(json);
    if (!Array.isArray(v)) return [];
    // A receipt restored from a backup on another phone has paths to photos that aren't here (D72).
    return v.filter((x): x is string => typeof x === 'string' && fileExists(x));
  } catch {
    return [];
  }
}
