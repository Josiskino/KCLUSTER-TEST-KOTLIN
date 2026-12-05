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
