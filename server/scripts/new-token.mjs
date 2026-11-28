// Makes a new sync token for one phone (DECISIONS D80).
//   npm run new-token -- "S23 Ultra"
// Prints the token (paste it into the phone: Settings -> Sync) and one SQL line to run in the
// Neon SQL Editor. Only the hash goes into the database. Run it yourself; don't share the token.
import { createHash, randomBytes } from 'node:crypto';

const device = (process.argv[2] ?? '').trim();
if (!device) {
  console.error('Usage: npm run new-token -- "<phone name>"');
  process.exit(1);
}
const token = randomBytes(32).toString('base64url'); // 43 chars
const hash = createHash('sha256').update(token).digest('hex');
const name = device.replace(/'/g, "''");

console.log(`\nToken for ${device} (paste into the phone, then forget it):\n\n  ${token}\n`);
console.log('Run this in the Neon SQL Editor:\n');
console.log(`  insert into sync_tokens (token_hash, device) values ('${hash}', '${name}');\n`);
