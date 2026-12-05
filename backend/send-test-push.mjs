// Sends one urgent assignment alert to a device, for checking the notification layout.
// Usage: FIELDOPS_FIREBASE_PROJECT=<project> node backend/send-test-push.mjs <fcm-token> [job-id] [technician-id]
// The token comes from Settings > FCM test token (copied to the clipboard; debug builds also log it).
import { randomUUID } from 'node:crypto';
import { firebaseSender } from './push.mjs';

const [token, interventionId = 'job-4', technicianId = 'tech-1'] = process.argv.slice(2);
const project = process.env.FIELDOPS_FIREBASE_PROJECT;
if (!token || !project) {
  console.error('Usage: FIELDOPS_FIREBASE_PROJECT=<project> node backend/send-test-push.mjs <fcm-token> [job-id] [technician-id]');
  process.exit(64);
}
if (!/^job-([1-9]|[12][0-9]|3[0-6])$/.test(interventionId) || !/^tech-([1-9]|1[0-2])$/.test(technicianId)) {
  console.error('Use a seeded job (job-1 to job-36) and technician (tech-1 to tech-12).');
  process.exit(64);
}
const send = await firebaseSender(project);
const result = await send(token, { id: randomUUID(), kind: 'urgent', interventionId, technicianId });
console.log('FCM result: ' + result);
process.exit(result === 'sent' ? 0 : 1);
