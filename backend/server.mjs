import { createServer } from 'node:http';
import { existsSync, readFileSync, renameSync, writeFileSync } from 'node:fs';
import { pathToFileURL } from 'node:url';
import { createEvidenceStore, validClosure } from './evidence.mjs';

const technicianId = /^tech-[1-6]$/;
const operationTypes = new Set(['START', 'COMPLETE', 'REASSIGN']);
const statuses = new Set(['SCHEDULED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED']);

export function createDemoServer({ stateFile } = {}) {
  let data = stateFile && existsSync(stateFile)
    ? JSON.parse(readFileSync(stateFile, 'utf8'))
    : { interventions: {}, receipts: {} };

  const evidence = createEvidenceStore(stateFile && stateFile + '.evidence');

  return createServer(async (request, response) => {
    const json = (code, body) => {
      response.writeHead(code, { 'content-type': 'application/json; charset=utf-8' });
      response.end(JSON.stringify(body));
    };
    if (request.method === 'PUT' && request.url.startsWith('/evidence/')) {
      try {
        const code = await evidence.upload(request.url.slice('/evidence/'.length), request);
        if (code === 204) {
          response.writeHead(204);
          return response.end();
        }
        return json(code, { error: 'evidence_rejected' });
      } catch {
        return json(500, { error: 'evidence_storage_failure' });
      }
    }
    if (request.method === 'GET' && request.url === '/interventions') {
      return json(200, Object.values(data.interventions));
    }
    if (request.method !== 'POST' || request.url !== '/operations') {
      return json(404, { error: 'not_found' });
    }

    try {
      const chunks = [];
      let bytes = 0;
      for await (const chunk of request) {
        bytes += chunk.length;
        if (bytes > 8_192) return json(413, { error: 'payload_too_large' });
        chunks.push(chunk);
      }
      const operation = JSON.parse(Buffer.concat(chunks).toString());
      if (
        !/^job-([1-9]|1[0-9]|2[0-4])$/.test(operation.id) ||
        !/^[0-9a-f-]{36}$/.test(operation.operationId) ||
        !statuses.has(operation.status) ||
        !statuses.has(operation.previousStatus) ||
        !Number.isSafeInteger(operation.baseRevision) ||
        operation.baseRevision < 0 ||
        !Number.isSafeInteger(operation.updatedAt)
      ) {
        return json(400, { error: 'invalid_operation' });
      }
      const receipt = data.receipts[operation.operationId];
      if (receipt) return json(200, receipt);
      const initialTechnician = 'tech-' + Math.ceil(Number(operation.id.slice(4)) / 4);
      const existing = data.interventions[operation.id];
      const current = existing ?? {
        id: operation.id,
        status: operation.previousStatus,
        revision: 0,
        updatedAt: 0,
        technicianId: initialTechnician,
      };
      const currentTechnician = current.technicianId ?? initialTechnician;
      const snapshot = current.technicianId ? current : { ...current, technicianId: currentTechnician };
      if (current.revision !== operation.baseRevision) return json(409, snapshot);
      if (operation.type !== undefined && !operationTypes.has(operation.type)) {
        return json(400, { error: 'invalid_operation_type' });
      }
      if (operation.previousTechnicianId && currentTechnician !== operation.previousTechnicianId) {
        return json(409, snapshot);
      }
      const reassign = operation.type === 'REASSIGN';
      if (
        (operation.type === 'START' && (current.status !== 'SCHEDULED' || operation.status !== 'IN_PROGRESS')) ||
        (operation.type === 'COMPLETE' && (current.status !== 'IN_PROGRESS' || operation.status !== 'COMPLETED')) ||
        (reassign && (current.status !== 'SCHEDULED' || operation.status !== 'SCHEDULED'))
      ) return json(409, snapshot);
      if (reassign && (!technicianId.test(operation.technicianId) || currentTechnician === operation.technicianId)) {
        return json(400, { error: 'invalid_assignment' });
      }

      if (!validClosure(operation, evidence)) return json(422, { error: 'invalid_closure' });

      const accepted = {
        id: operation.id,
        status: operation.status,
        revision: current.revision + 1,
        updatedAt: Date.now(),
        technicianId: reassign ? operation.technicianId : currentTechnician,
        ...(operation.evidence === undefined ? {} : { evidence: operation.evidence, checklist: operation.checklist }),
      };
      const next = {
        interventions: { ...data.interventions, [operation.id]: accepted },
        receipts: { ...data.receipts, [operation.operationId]: accepted },
      };
      if (stateFile) {
        writeFileSync(stateFile + '.tmp', JSON.stringify(next));
        renameSync(stateFile + '.tmp', stateFile);
      }
      data = next;
      return json(200, accepted);
    } catch (error) {
      if (error instanceof SyntaxError) return json(400, { error: 'invalid_json' });
      return json(500, { error: 'storage_failure' });
    }
  });
}

if (import.meta.url === pathToFileURL(process.argv[1] ?? '').href) {
  const port = Number(process.env.FIELDOPS_PORT ?? 8787);
  const stateFile = process.env.FIELDOPS_STATE_FILE ?? 'backend/.fieldops-state.json';
  createDemoServer({ stateFile }).listen(port, '127.0.0.1', () => {
    console.log('FieldOps demo server is listening on port ' + port);
  });
}
