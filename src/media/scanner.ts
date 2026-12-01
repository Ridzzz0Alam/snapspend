/**
 * Starting a scan (SPEC §2.2): the ML Kit document scanner or a gallery import, straight into the
 * scan queue. Shared by Home (Scan receipt, From gallery, D104) and "Attach receipt" on a Google
 * Wallet expense (D94).
 */
import * as ImagePicker from 'expo-image-picker';

import { enqueueReceipts } from '@/hooks/useScanQueue';
import { describeNativeError } from '@/lib/nativeError';

import { toFileUri } from './receiptImages';

const MAX_PAGES = 10;
const MAX_GALLERY = 20;

/** Opens the scanner; true if a receipt was queued. Throws a readable message if it can't start. */
export async function scanReceipt(attachTo?: string): Promise<boolean> {
  try {
    // Loaded on use: the plugin looks up its native module when imported, which breaks the route
    // manifest step of the release bundle (it evaluates screens without native modules).
    const {
      default: DocumentScanner,
      ResponseType,
      ScanDocumentResponseStatus,
      // eslint-disable-next-line @typescript-eslint/no-require-imports
    } = require('react-native-document-scanner-plugin') as typeof import('react-native-document-scanner-plugin');
    const res = await DocumentScanner.scanDocument({
      maxNumDocuments: MAX_PAGES,
      croppedImageQuality: 100,
      responseType: ResponseType.ImageFilePath,
    });
    if (res.status !== ScanDocumentResponseStatus.Success || !res.scannedImages?.length) {
      return false;
    }
    enqueueReceipts([res.scannedImages.map(toFileUri)], 'scanner', attachTo);
    return true;
  } catch (e) {
    // e.g. Google Play services missing or outdated (D12).
    const detail = describeNativeError(e);
    throw new Error(
      `The document scanner couldn't start. Use "Import from gallery" instead.${
        detail ? `\n(${detail})` : ''
      }`,
    );
  }
}

/**
 * Gallery import. Batch mode (each photo its own receipt) unless attaching to one Wallet expense,
 * where the selected photos are the pages of that one receipt.
 */
export async function importReceiptsFromGallery(attachTo?: string): Promise<boolean> {
  const res = await ImagePicker.launchImageLibraryAsync({
    mediaTypes: ['images'],
    allowsMultipleSelection: true,
    selectionLimit: attachTo ? MAX_PAGES : MAX_GALLERY,
    quality: 1,
    exif: false,
  });
  if (res.canceled || !res.assets.length) return false;
  const uris = res.assets.map((a) => a.uri);
  enqueueReceipts(attachTo ? [uris] : uris.map((u) => [u]), 'gallery', attachTo);
  return true;
}
