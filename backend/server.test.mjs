import assert from 'node:assert/strict';
import { once } from 'node:events';
import { test } from 'node:test';
import { randomUUID } from 'node:crypto';
import { createDemoServer } from './server.mjs';

test('shares a committed status, deduplicates retries, and reports stale revisions', async (t) => {
  const server = createDemoServer().listen(0, '127.0.0.1');
  await once(server, 'listening');
  t.after(() => server.close());
  const base = 'http://127.0.0.1:' + server.address().port;
  const operation = {
    id: 'job-1',
    operationId: randomUUID(),
    previousStatus: 'SCHEDULED',
    status: 'COMPLETED',
    baseRevision: 0,
    updatedAt: Date.now(),
  };
  const send = (mutation) => fetch(base + '/operations', {
    method: 'POST',
    body: JSON.stringify(mutation),
  });

  const accepted = await send(operation);
  assert.equal(accepted.status, 200);
  const receipt = await accepted.json();
  assert.equal(receipt.revision, 1);
  assert.deepEqual(await (await send(operation)).json(), receipt);

  const conflict = await send({ ...operation, operationId: randomUUID() });
  assert.equal(conflict.status, 409);
  assert.deepEqual(await conflict.json(), receipt);
  assert.deepEqual(await (await fetch(base + '/interventions')).json(), [receipt]);
});

test('requires uploaded evidence before closure and accepts identical upload retries', async (t) => {
  const server = createDemoServer().listen(0, '127.0.0.1');
  await once(server, 'listening');
  t.after(() => server.close());
  const base = 'http://127.0.0.1:' + server.address().port;
  const photo = randomUUID() + '.jpg';
  const signature = randomUUID() + '.png';
  const jpg = Buffer.from('ffd8ff0001020304', 'hex');
  const png = Buffer.from('89504e470d0a1a0a01020304', 'hex');
  const upload = (id, type, body) =>
    fetch(base + '/evidence/' + id, { method: 'PUT', headers: { 'content-type': type }, body });
  const operation = {
    id: 'job-1',
    operationId: randomUUID(),
    previousStatus: 'IN_PROGRESS',
    status: 'COMPLETED',
    baseRevision: 0,
    updatedAt: Date.now(),
    checklist: [{ id: 'job-1-0', checked: true }],
    evidence: {
      beforePhotoId: photo,
      signatureId: signature,
      signer: 'Demo signer',
      signedAt: Date.now(),
      observations: 'Fixture',
    },
  };
  const send = () => fetch(base + '/operations', { method: 'POST', body: JSON.stringify(operation) });
  assert.equal((await send()).status, 422);
  assert.equal((await upload(photo, 'image/jpeg', jpg)).status, 204);
  assert.equal((await upload(photo, 'image/jpeg', jpg)).status, 204);
  assert.equal((await upload(photo, 'image/jpeg', Buffer.concat([jpg, Buffer.of(5)]))).status, 409);
  assert.equal((await upload(signature, 'image/png', png)).status, 204);
  const completed = await send();
  assert.equal(completed.status, 200);
  const receipt = await completed.json();
  assert.deepEqual(receipt.evidence, operation.evidence);
  assert.deepEqual(receipt.checklist, operation.checklist);
  assert.deepEqual(await (await send()).json(), receipt);
});

test('reassigns a scheduled intervention once and rejects the previous technician’s stale start', async (t) => {
  const server = createDemoServer().listen(0, '127.0.0.1');
  await once(server, 'listening');
  t.after(() => server.close());
  const base = 'http://127.0.0.1:' + server.address().port;
  const operation = {
    id: 'job-1', type: 'REASSIGN', operationId: randomUUID(), previousStatus: 'SCHEDULED',
    status: 'SCHEDULED', technicianId: 'tech-2', previousTechnicianId: 'tech-1',
    baseRevision: 0, updatedAt: Date.now(),
  };
  const send = (command) => fetch(base + '/operations', { method: 'POST', body: JSON.stringify(command) });
  const committed = await send(operation);
  assert.equal(committed.status, 200);
  const receipt = await committed.json();
  assert.equal(receipt.technicianId, 'tech-2');
  assert.deepEqual(await (await send(operation)).json(), receipt);

  const start = {
    id: 'job-1', type: 'START', operationId: randomUUID(), previousStatus: 'SCHEDULED',
    status: 'IN_PROGRESS', previousTechnicianId: 'tech-1', baseRevision: 0, updatedAt: Date.now(),
  };
  const stale = await send(start);
  assert.equal(stale.status, 409);
  assert.deepEqual(await stale.json(), receipt);
  assert.equal((await send({ ...start, baseRevision: 1 })).status, 409);
  assert.equal((await send({ ...start, previousTechnicianId: 'tech-2', baseRevision: 1 })).status, 200);
});

test('publishes committed revisions and targets both assignment notifications', async (t) => {
  const delivered = [];
  const server = createDemoServer({
    sendPush: async (token, event) => {
      delivered.push([token, event.kind]);
      return 'sent';
    },
  }).listen(0, '127.0.0.1');
  await once(server, 'listening');
  t.after(() => server.close());
  const base = 'http://127.0.0.1:' + server.address().port;

  const register = (technicianId, token) => fetch(base + '/devices', {
    method: 'POST',
    body: JSON.stringify({ id: randomUUID(), technicianId, token }),
  });
  assert.equal((await register('tech-1', 'demo-old-token-123')).status, 204);
  assert.equal((await register('tech-2', 'demo-new-token-123')).status, 204);
  const stream = await fetch(base + '/events');
  const reader = stream.body.getReader();
  try {
    const decoder = new TextDecoder();
    assert.match(decoder.decode((await reader.read()).value), /data: ready/);
    const mutation = {
      id: 'job-1', type: 'REASSIGN', operationId: randomUUID(), previousStatus: 'SCHEDULED',
      status: 'SCHEDULED', technicianId: 'tech-2', previousTechnicianId: 'tech-1',
      baseRevision: 0, updatedAt: Date.now(),
    };
    const send = () => fetch(base + '/operations', { method: 'POST', body: JSON.stringify(mutation) });
    assert.equal((await send()).status, 200);
    assert.match(decoder.decode((await reader.read()).value), /data: changed/);
    assert.deepEqual(delivered, [['demo-new-token-123', 'urgent'], ['demo-old-token-123', 'withdrawal']]);
    assert.equal((await send()).status, 200);
    assert.equal(delivered.length, 2);
  } finally {
    await reader.cancel();
  }
});

test('checks the technician on acceptance and preserves its independent timestamp', async (t) => {
  const server = createDemoServer().listen(0, '127.0.0.1');
  await once(server, 'listening');
  t.after(() => server.close());
  const base = 'http://127.0.0.1:' + server.address().port;
  const send = (command) => fetch(base + '/operations', { method: 'POST', body: JSON.stringify(command) });
  const accept = {
    id: 'job-1', type: 'ACCEPT', operationId: randomUUID(), previousStatus: 'SCHEDULED',
    status: 'SCHEDULED', baseRevision: 0, updatedAt: Date.now(),
  };
  assert.equal((await send(accept)).status, 400);
  assert.equal((await send({ ...accept, previousTechnicianId: 'tech-2' })).status, 409);
  const accepted = await send({ ...accept, previousTechnicianId: 'tech-1' });
  assert.equal(accepted.status, 200);
  const receipt = await accepted.json();
  assert.equal(receipt.status, 'SCHEDULED');
  assert.ok(receipt.acceptedAt);
  const started = await send({
    ...accept, previousTechnicianId: 'tech-1', type: 'START', status: 'IN_PROGRESS',
    operationId: randomUUID(), baseRevision: receipt.revision,
  });
  assert.equal(started.status, 200);
  assert.equal((await started.json()).acceptedAt, receipt.acceptedAt);
});

test('assigns second-crew jobs to their technicians', async (t) => {
  const server = createDemoServer().listen(0, '127.0.0.1');
  await once(server, 'listening');
  t.after(() => server.close());
  const base = 'http://127.0.0.1:' + server.address().port;
  const start = (id, previousTechnicianId) => fetch(base + '/operations', {
    method: 'POST',
    body: JSON.stringify({
      id,
      type: 'START',
      operationId: randomUUID(),
      previousStatus: 'SCHEDULED',
      status: 'IN_PROGRESS',
      baseRevision: 0,
      updatedAt: Date.now(),
      previousTechnicianId,
    }),
  });

  const accepted = await start('job-36', 'tech-12');
  assert.equal(accepted.status, 200);
  assert.equal((await accepted.json()).technicianId, 'tech-12');
  assert.equal((await start('job-25', 'tech-8')).status, 409);
  assert.equal((await start('job-37', 'tech-12')).status, 400);
});
