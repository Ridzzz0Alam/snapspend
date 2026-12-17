import { describe, expect, it } from 'vitest';

import {
  bearerHash,
  handleLogin,
  MemoryTokens,
  newDeviceToken,
  parseAllowed,
  sha256Hex,
  type GoogleClaims,
} from '../src/auth';

const OWNER = 'owner@example.com';

function deps(claims: GoogleClaims | Error, allowed: string | undefined = OWNER) {
  const tokens = new MemoryTokens();
  const verify = async () => {
    if (claims instanceof Error) throw claims;
    return claims;
  };
  return { tokens, d: { verify, tokens, allowedEmails: allowed } };
}

const body = { idToken: 'x'.repeat(40), device: 'S23 Ultra' };

describe('handleLogin', () => {
  it('issues a device token for the allowed, verified email and stores only its hash', async () => {
    const { tokens, d } = deps({ email: 'Owner@Example.com', email_verified: true });
    const out = await handleLogin(body, d);
    expect(out.ok).toBe(true);
    if (!out.ok) return;
    expect(out.value.device).toBe('S23 Ultra');
    expect(out.value.token).toMatch(/^[A-Za-z0-9_-]{43}$/);
    expect(tokens.rows).toHaveLength(1);
    expect(tokens.rows[0]!.hash).toBe(await sha256Hex(out.value.token));
    expect(JSON.stringify(tokens.rows)).not.toContain(out.value.token);
    // The token now authenticates.
    const hash = await bearerHash(`Bearer ${out.value.token}`);
    expect(await tokens.check(hash!)).toBe('S23 Ultra');
  });

  it('rejects other Google accounts', async () => {
    const { tokens, d } = deps({ email: 'someone@example.com', email_verified: true });
    expect(await handleLogin(body, d)).toMatchObject({ ok: false, status: 403 });
    expect(tokens.rows).toHaveLength(0);
  });

  it('rejects unverified emails and missing emails', async () => {
    for (const claims of [
      { email: OWNER, email_verified: false },
      { email: OWNER },
      { email_verified: true },
    ]) {
      const { d } = deps(claims);
      expect(await handleLogin(body, d)).toMatchObject({ ok: false, status: 401 });
    }
  });

  it('rejects tokens Google verification refuses', async () => {
    const { d } = deps(new Error('bad signature'));
    expect(await handleLogin(body, d)).toMatchObject({ ok: false, status: 401 });
  });

  it('refuses everyone when ALLOWED_EMAILS is empty', async () => {
    const { d } = deps({ email: OWNER, email_verified: true }, '');
    expect(await handleLogin(body, d)).toMatchObject({ ok: false, status: 403 });
  });

  it('validates the request body', async () => {
    const { d } = deps({ email: OWNER, email_verified: true });
    for (const bad of [
      null,
      {},
      { idToken: 'short', device: 'x' },
      { idToken: 'x'.repeat(40), device: '  ' },
    ]) {
      expect(await handleLogin(bad, d)).toMatchObject({ ok: false, status: 400 });
    }
  });
});

describe('device tokens', () => {
  it('lists and revokes signed-in phones', async () => {
    const tokens = new MemoryTokens();
    const a = newDeviceToken();
    const b = newDeviceToken();
    expect(a).not.toBe(b);
    await tokens.create(await sha256Hex(a), 'OnePlus 7');
    await tokens.create(await sha256Hex(b), 'S23 Ultra');
    const list = await tokens.list();
    expect(list.map((r) => r.device)).toEqual(['OnePlus 7', 'S23 Ultra']);
    expect(list[0]!.id).toMatch(/^[0-9a-f]{16}$/);
    expect(await tokens.revoke(list[0]!.id)).toBe(true);
    expect(await tokens.check(await sha256Hex(a))).toBeNull();
    expect(await tokens.check(await sha256Hex(b))).toBe('S23 Ultra');
    expect(await tokens.revoke(list[0]!.id)).toBe(false);
  });

  it('parses the bearer header strictly', async () => {
    expect(await bearerHash(null)).toBeNull();
    expect(await bearerHash('Bearer short')).toBeNull();
    expect(await bearerHash('Basic ' + 'a'.repeat(43))).toBeNull();
    expect(await bearerHash('Bearer ' + 'a'.repeat(43))).toMatch(/^[0-9a-f]{64}$/);
  });

  it('parses ALLOWED_EMAILS', () => {
    expect([...parseAllowed(' A@x.com, b@y.com ,,')]).toEqual(['a@x.com', 'b@y.com']);
    expect(parseAllowed(undefined).size).toBe(0);
  });
});
