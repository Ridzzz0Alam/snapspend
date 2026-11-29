import { describeNativeError } from '@/lib/nativeError';

describe('describeNativeError', () => {
  it('returns null for no error', () => {
    expect(describeNativeError(undefined)).toBeNull();
    expect(describeNativeError(null)).toBeNull();
  });

  it('uses the message when there is no native cause', () => {
    expect(describeNativeError(new Error('boom'))).toBe('boom');
    expect(describeNativeError('plain')).toBe('plain');
  });

  it('adds the top Java frames from error.cause', () => {
    const e = new Error('Exception in HostFunction: java.lang.NullPointerException');
    (e as Error & { cause: unknown }).cause = {
      name: 'java.lang.NullPointerException',
      message: 'java.lang.NullPointerException',
      stackElements: [
        {
          className: 'com.documentscanner.DocumentScannerModule',
          methodName: 'scanDocument',
          lineNumber: 79,
        },
        { className: 'a.b', methodName: 'c', lineNumber: 1 },
        { className: 'd.e', methodName: 'f', lineNumber: 2 },
        { className: 'g.h', methodName: 'i', lineNumber: 3 },
      ],
    };
    expect(describeNativeError(e)).toBe(
      'Exception in HostFunction: java.lang.NullPointerException\n' +
        'at com.documentscanner.DocumentScannerModule.scanDocument:79\n' +
        'at a.b.c:1\n' +
        'at d.e.f:2',
    );
  });
});
