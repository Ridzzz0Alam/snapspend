/**
 * Readable text for errors thrown by native modules. React Native puts the Java exception on
 * `error.cause` ({ name, message, stackElements }); in release builds the message is often just
 * the class name, so the top stack frames are what actually tells us where it failed.
 */

interface StackElement {
  className?: unknown;
  methodName?: unknown;
  lineNumber?: unknown;
}

/** Message plus up to `maxFrames` Java frames (`Class.method:line`), or null when there's no error. */
export function describeNativeError(e: unknown, maxFrames = 3): string | null {
  if (e == null) return null;
  const message = e instanceof Error ? e.message : String(e);
  const cause = e instanceof Error ? (e as Error & { cause?: unknown }).cause : undefined;
  const elements =
    cause &&
    typeof cause === 'object' &&
    Array.isArray((cause as { stackElements?: unknown }).stackElements)
      ? (cause as { stackElements: StackElement[] }).stackElements
      : [];
  const frames = elements
    .slice(0, maxFrames)
    .map((f) => `${String(f.className)}.${String(f.methodName)}:${String(f.lineNumber)}`);
  return frames.length ? `${message}\nat ${frames.join('\nat ')}` : message;
}
