#!/bin/sh
# Prints the update.json to commit to main once a release is public. The apps only install a file that matches its
# checksum here, so point it at the very files that were uploaded. The Mac and Windows apps also want it signed with
# a key that stays in ~/.uphill, outside GitHub: being able to change this repository is not enough to hand out an update.
#   tools/update-json.sh key                                      makes the key, once, and prints what Installer.kt must know
#   tools/update-json.sh v1.7.0 notes.md files > update.json      files: the folder with the four of them
#   tools/update-json.sh notes v1.7.0 notes.md files > notes.txt  the notes for GitHub, signed too, for when an app can't reach the file above
set -eu
umask 077
exec node - "$@" <<'JS'
const { createHash, createPrivateKey, createPublicKey, generateKeyPairSync, sign } = require('node:crypto');
const { existsSync, mkdirSync, readFileSync, writeFileSync } = require('node:fs');
const { homedir } = require('node:os'), { dirname, join } = require('node:path');
const file = process.env.UPHILL_UPDATE_KEY || join(homedir(), '.uphill', 'updates.pem'), args = process.argv.slice(2);
const fail = why => { console.error(why); process.exit(1); };
if (args[0] === 'key') {
  if (existsSync(file)) fail('There already is a key: ' + file);
  mkdirSync(dirname(file), { recursive: true, mode: 0o700 });
  const { privateKey, publicKey } = generateKeyPairSync('ed25519');
  writeFileSync(file, privateKey.export({ type: 'pkcs8', format: 'pem' }), { mode: 0o600, flag: 'wx' });
  console.log(publicKey.export({ type: 'spki', format: 'der' }).toString('base64'));
  process.exit();
}
const forGitHub = args[0] === 'notes' && !!args.shift(), [tag, notes, folder] = args;
if (!/^v\d+(\.\d+)+$/.test(tag ?? '') || !folder) fail('Usage: tools/update-json.sh [notes] v1.7.0 notes.md folder-with-the-four-files');
if (!existsSync(file)) fail('No key to sign with: ' + file);
const text = readFileSync(notes, 'utf8').trim();
const assets = ['Uphill-Android.apk', 'Uphill-Windows.exe', 'Uphill-Mac-Apple-Silicon.dmg', 'Uphill-Mac-Intel.dmg']
  .map(name => ({ name, digest: 'sha256:' + createHash('sha256').update(readFileSync(join(folder, name))).digest('hex') }));
// The same text as Updates.signedText in the apps.
const signed = ['Uphill release', tag.slice(1), ...assets.map(a => `${a.name} ${a.digest}`).sort()].join('\n');
const signature = sign(null, Buffer.from(signed), createPrivateKey(readFileSync(file))).toString('base64');
console.log(forGitHub ? `${text}\n\n<!-- signature: ${signature} -->` : JSON.stringify({ tag_name: tag, body: text.split('\n')[0], assets, signature }, null, 2));
JS
