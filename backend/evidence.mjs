import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync, renameSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';

const fileId = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}\.(jpg|png)$/;
const maxBytes = 8 * 1024 * 1024;

export function createEvidenceStore(directory) {
  const memory = new Map();
  const read = (id) => {
    if (!directory) return memory.get(id);
    const file = join(directory, id);
    return existsSync(file) ? readFileSync(file) : undefined;
  };

  return {
    has(id, extension) {
      return typeof id === 'string' && fileId.test(id) && id.endsWith('.' + extension) && !!read(id);
    },
    async upload(id, request) {
      if (!fileId.test(id)) return 400;
      const mimeType = id.endsWith('.jpg') ? 'image/jpeg' : 'image/png';
      if (request.headers['content-type'] !== mimeType) return 415;
      let length = 0;
      const chunks = [];
      for await (const chunk of request) {
        length += chunk.length;
        if (length > maxBytes) return 413;
        chunks.push(chunk);
      }
      if (length < 8) return 400;
      const body = Buffer.concat(chunks);
      const magic = mimeType === 'image/jpeg' ? 'ffd8ff' : '89504e470d0a1a0a';
      if (!body.toString('hex', 0, magic.length / 2).startsWith(magic)) return 400;

      const existing = read(id);
      if (existing) return digest(existing) === digest(body) ? 204 : 409;
      if (directory) {
        mkdirSync(directory, { recursive: true, mode: 0o700 });
        const file = join(directory, id);
        writeFileSync(file + '.tmp', body, { mode: 0o600 });
        renameSync(file + '.tmp', file);
      } else {
        memory.set(id, body);
      }
      return 204;
    },
  };
}

function digest(body) {
  return createHash('sha256').update(body).digest('hex');
}

export function validClosure(operation, evidence) {
  if (operation.evidence === undefined) return true;
  const proof = operation.evidence;
  return (
    operation.status === 'COMPLETED' &&
    typeof proof === 'object' && proof !== null &&
    (proof.beforePhotoId !== undefined || proof.afterPhotoId !== undefined) &&
    (proof.beforePhotoId === undefined || evidence.has(proof.beforePhotoId, 'jpg')) &&
    (proof.afterPhotoId === undefined || evidence.has(proof.afterPhotoId, 'jpg')) &&
    evidence.has(proof.signatureId, 'png') &&
    typeof proof.signer === 'string' && proof.signer.trim().length > 0 && proof.signer.length <= 120 &&
    typeof proof.observations === 'string' && proof.observations.length <= 1_000 &&
    Number.isSafeInteger(proof.signedAt) &&
    Array.isArray(operation.checklist) && operation.checklist.length > 0 &&
    operation.checklist.every((item) => item?.checked === true &&
      typeof item.id === 'string' && item.id.startsWith(operation.id + '-'))
  );
}
