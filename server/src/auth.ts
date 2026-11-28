/**
 * Sign-in for the sync Worker (DECISIONS D82). Independent of Cloudflare, Neon and jose so it can
 * be unit-tested (`__tests__/syncAuth.test.ts`); `index.ts` injects the real Google verifier and
 * the Neon token store.
 *
 * Flow: the phone sends a Google ID token; we check it, then issue our own random device token.
 * Only its SHA-256 hash is stored. The phone sends the device token on every later request.
 */
import { z } from 'zod';

/** Claims we rely on from a Google ID token whose signature, `aud`, `iss` and `exp` were already verified. */
export interface GoogleClaims {
  email?: unknown;
  email_verified?: unknown;
}

/** Verifies a Google ID token (signature, audience, issuer, expiry) and returns its claims, or throws. */
export type VerifyGoogleToken = (idToken: string) => Promise<GoogleClaims>;

export interface DeviceRow {
  /** Public id of a signed-in phone: the first 16 hex chars of its token hash. */
  id: string;
  device: string;
  createdAt: string;
  lastUsed: string | null;
}

export interface TokenStore {
  create(tokenHash: string, device: string): Promise<void>;
  /** Device name for an unrevoked token hash (and marks it used), or null. */
  check(tokenHash: string): Promise<string | null>;
  list(): Promise<DeviceRow[]>;
  /** Revokes the token whose hash starts with `id`. Returns whether one was revoked. */
  revoke(id: string): Promise<boolean>;
}

export const loginRequestSchema = z.object({
  idToken: z.string().min(20).max(4096),
  device: z.string().trim().min(1).max(60),
});

export const revokeRequestSchema = z.object({ id: z.string().regex(/^[0-9a-f]{16}$/) });

export const DEVICE_ID_LENGTH = 16;

export async function sha256Hex(text: string): Promise<string> {
  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(text));
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, '0')).join('');
}

/** 32 random bytes as base64url (43 chars). */
export function newDeviceToken(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(32));
  let bin = '';
  for (const b of bytes) bin += String.fromCharCode(b);
  return btoa(bin).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

/** Parses the comma-separated ALLOWED_EMAILS secret into lower-case addresses. */
export function parseAllowed(allowed: string | undefined): Set<string> {
  return new Set(
    (allowed ?? '')
      .split(',')
      .map((e) => e.trim().toLowerCase())
      .filter(Boolean),
  );
}

export type AuthOutcome<T> =
  { ok: true; value: T } | { ok: false; status: 400 | 401 | 403; error: string };

export async function handleLogin(
  body: unknown,
  deps: { verify: VerifyGoogleToken; tokens: TokenStore; allowedEmails: string | undefined },
): Promise<AuthOutcome<{ token: string; device: string }>> {
  const parsed = loginRequestSchema.safeParse(body);
  if (!parsed.success) return { ok: false, status: 400, error: 'idToken and device are required' };
  const allowed = parseAllowed(deps.allowedEmails);
  if (allowed.size === 0) return { ok: false, status: 403, error: 'sign-in is not configured' };

  let claims: GoogleClaims;
  try {
    claims = await deps.verify(parsed.data.idToken);
  } catch {
    return { ok: false, status: 401, error: 'Google sign-in could not be verified' };
  }
  const email = typeof claims.email === 'string' ? claims.email.toLowerCase() : '';
  if (claims.email_verified !== true || !email) {
    return { ok: false, status: 401, error: 'Google account email is not verified' };
  }
  if (!allowed.has(email)) {
    return { ok: false, status: 403, error: 'This Google account is not allowed to sync' };
  }

  const token = newDeviceToken();
  await deps.tokens.create(await sha256Hex(token), parsed.data.device);
  return { ok: true, value: { token, device: parsed.data.device } };
}

/** Reads `Authorization: Bearer <device token>` and returns its hash if well-formed. */
export async function bearerHash(header: string | null): Promise<string | null> {
  const match = /^Bearer\s+([A-Za-z0-9_-]{32,128})$/.exec(header ?? '');
  return match?.[1] ? sha256Hex(match[1]) : null;
}

/** In-memory `TokenStore` for tests. */
export class MemoryTokens implements TokenStore {
  rows: {
    hash: string;
    device: string;
    createdAt: string;
    lastUsed: string | null;
    revoked: boolean;
  }[] = [];

  async create(hash: string, device: string) {
    this.rows.push({
      hash,
      device,
      createdAt: new Date().toISOString(),
      lastUsed: null,
      revoked: false,
    });
  }

  async check(hash: string) {
    const row = this.rows.find((r) => r.hash === hash && !r.revoked);
    if (!row) return null;
    row.lastUsed = new Date().toISOString();
    return row.device;
  }

  async list() {
    return this.rows
      .filter((r) => !r.revoked)
      .map((r) => ({
        id: r.hash.slice(0, DEVICE_ID_LENGTH),
        device: r.device,
        createdAt: r.createdAt,
        lastUsed: r.lastUsed,
      }));
  }

  async revoke(id: string) {
    const row = this.rows.find((r) => r.hash.startsWith(id) && !r.revoked);
    if (!row) return false;
    row.revoked = true;
    return true;
  }
}
