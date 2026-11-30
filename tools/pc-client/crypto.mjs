/**
 * AES-256-GCM envelope encryption compatible byte-for-byte with Android CollabCrypto.kt.
 *
 * Key derivation: SHA-256("notesis-room-v1:" + roomId + ":" + passphrase) -> 32 bytes.
 * AAD: UTF-8("notesis-v1|" + roomId + "|" + senderId + "|" + seq).
 * Ciphertext: AES-256-GCM ciphertext || 16-byte authentication tag (base64).
 */
import crypto from 'node:crypto';

export function deriveRoomKey(roomId, passphrase) {
  return crypto
    .createHash('sha256')
    .update(`notesis-room-v1:${roomId}:${passphrase}`, 'utf8')
    .digest();
}

export function encryptEnvelope(roomId, senderId, seq, keyBuf, plaintextObj, ephemeral = false) {
  const iv = crypto.randomBytes(12);
  const aad = Buffer.from(`notesis-v1|${roomId}|${senderId}|${seq}`, 'utf8');
  const cipher = crypto.createCipheriv('aes-256-gcm', keyBuf, iv);
  cipher.setAAD(aad);
  const body = Buffer.from(JSON.stringify(plaintextObj), 'utf8');
  const enc = Buffer.concat([cipher.update(body), cipher.final()]);
  const tag = cipher.getAuthTag();
  return {
    v: 1,
    room: roomId,
    sender: senderId,
    seq,
    ephemeral,
    iv: iv.toString('base64'),
    ct: Buffer.concat([enc, tag]).toString('base64'),
  };
}

export function decryptEnvelope(envelope, keyBuf) {
  if (!envelope || envelope.v !== 1) throw new Error('Unsupported envelope version');
  const iv = Buffer.from(envelope.iv, 'base64');
  const combined = Buffer.from(envelope.ct, 'base64');
  if (iv.length !== 12 || combined.length < 16) throw new Error('Malformed ciphertext');
  const ciphertext = combined.subarray(0, combined.length - 16);
  const tag = combined.subarray(combined.length - 16);
  const aad = Buffer.from(`notesis-v1|${envelope.room}|${envelope.sender}|${envelope.seq}`, 'utf8');
  const decipher = crypto.createDecipheriv('aes-256-gcm', keyBuf, iv);
  decipher.setAAD(aad);
  decipher.setAuthTag(tag);
  const dec = Buffer.concat([decipher.update(ciphertext), decipher.final()]);
  return JSON.parse(dec.toString('utf8'));
}
