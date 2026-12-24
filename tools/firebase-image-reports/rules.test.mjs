import fs from 'node:fs';
import { test } from 'node:test';
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { doc, setDoc, getDoc, deleteDoc, writeBatch, serverTimestamp } from 'firebase/firestore';

const a = '8e6a4900-42ab-4c93-8fed-e8b478b62ed1';
const b = 'f69ebf89-192a-4a5d-a41e-875fd7839202';
const metadata = () => ({ category: 'other', model: 'example', appVersion: '1.2.0', receivedAt: serverTimestamp() });
const anon = { firebase: { sign_in_provider: 'anonymous' } };

function submit(db, uid, id, report = metadata()) {
  const batch = writeBatch(db);
  batch.set(doc(db, 'imageReports', id), report);
  batch.set(doc(db, 'reportThrottle', uid), { lastReportId: id, receivedAt: serverTimestamp() });
  return batch.commit();
}

test('Spark rules permit only typed anonymous submissions with a paired throttle', async () => {
  const env = await initializeTestEnvironment({
    projectId: 'demo-tinymodels-reports',
    firestore: { rules: fs.readFileSync('firestore.rules', 'utf8') }
  });
  try {
    const one = env.authenticatedContext('qa-one', anon).firestore();
    const two = env.authenticatedContext('qa-two', anon).firestore();
    const signedIn = env.authenticatedContext('qa-other', { firebase: { sign_in_provider: 'password' } }).firestore();
    const unauthenticated = env.unauthenticatedContext().firestore();
    await assertFails(submit(unauthenticated, 'qa-one', a));
    await assertFails(submit(signedIn, 'qa-other', a));
    await assertFails(setDoc(doc(one, 'imageReports', a), metadata()));
    await assertFails(setDoc(doc(one, 'reportThrottle', 'qa-one'), { lastReportId: a, receivedAt: serverTimestamp() }));
    await assertFails(submit(one, 'qa-two', a));
    await assertFails(submit(one, 'qa-one', a, { ...metadata(), prompt: 'private' }));
    await assertSucceeds(submit(one, 'qa-one', a));
    await assertFails(getDoc(doc(one, 'imageReports', a)));
    await assertFails(getDoc(doc(two, 'imageReports', a)));
    await assertFails(getDoc(doc(one, 'reportThrottle', 'qa-one')));
    await assertFails(deleteDoc(doc(one, 'imageReports', a)));
    await assertFails(submit(one, 'qa-one', b));
    await assertFails(submit(two, 'qa-two', a));
    await assertSucceeds(submit(two, 'qa-two', b));
    await env.withSecurityRulesDisabled(async context => {
      const saved = await getDoc(doc(context.firestore(), 'imageReports', a));
      if (!saved.exists() || Object.keys(saved.data()).length !== 4) throw Error('Invalid saved metadata');
    });
  } finally {
    await env.cleanup();
  }
});
