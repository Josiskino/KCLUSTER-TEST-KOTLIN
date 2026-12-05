import { createHash } from 'node:crypto';

const days = 3 * 24 * 60 * 60 * 1000;

export async function firebaseSender(projectId) {
  if (!projectId) return undefined;
  const { GoogleAuth } = await import('google-auth-library');
  const auth = new GoogleAuth({ scopes: ['https://www.googleapis.com/auth/firebase.messaging'] });
  return async (token, event) => {
    const client = await auth.getClient();
    try {
      await client.request({
        url: 'https://fcm.googleapis.com/v1/projects/' + encodeURIComponent(projectId) + '/messages:send',
        method: 'POST',
        data: {
          message: {
            token,
            data: {
              id: event.id,
              kind: event.kind,
              interventionId: event.interventionId,
              technicianId: event.technicianId,
            },
            android: { priority: 'HIGH', ttl: '86400s' },
          },
        },
      });
      return 'sent';
    } catch (error) {
      const details = error.response?.data?.error?.details;
      if (details?.some((detail) => detail.errorCode === 'UNREGISTERED')) return 'unregistered';
      return 'retry';
    }
  };
}

export function assignmentEvents(operation, previousTechnicianId, now = Date.now()) {
  return [
    { technicianId: operation.technicianId, kind: 'urgent' },
    { technicianId: previousTechnicianId, kind: 'withdrawal' },
  ].map(({ technicianId, kind }) => ({
    id: operation.operationId + '-' + kind,
    kind,
    technicianId,
    interventionId: operation.id,
    sentTo: [],
    expiresAt: now + days,
  }));
}

export function createPushDispatch(send, read, save) {
  let running = false;
  return async () => {
    if (!send || running) return;
    running = true;
    try {
      for (const event of Object.values(read().pushEvents ?? {})) {
        const intervention = read().interventions[event.interventionId];
        const assigned = intervention?.technicianId === event.technicianId;
        if (Date.now() >= event.expiresAt || assigned !== (event.kind === 'urgent')) continue;
        const devices = Object.entries(read().devices ?? {}).filter(([, device]) => device.technicianId === event.technicianId);
        for (const [installationId, device] of devices) {
          const digest = createHash('sha256').update(device.token).digest('hex');
          const saved = read().pushEvents?.[event.id];
          if (!saved || saved.sentTo.includes(digest)) continue;
          if (read().devices?.[installationId]?.token !== device.token) continue;
          let result;
          try {
            result = await send(device.token, event);
          } catch {
            continue;
          }
          const latest = read();
          if (result === 'sent') {
            save({
              ...latest,
              pushEvents: { ...latest.pushEvents, [event.id]: { ...latest.pushEvents[event.id], sentTo: [...latest.pushEvents[event.id].sentTo, digest] } },
            });
          } else if (result === 'unregistered' && latest.devices?.[installationId]?.token === device.token) {
            const devices = { ...latest.devices };
            delete devices[installationId];
            save({ ...latest, devices });
          }
        }
      }
    } finally {
      running = false;
    }
  };
}
