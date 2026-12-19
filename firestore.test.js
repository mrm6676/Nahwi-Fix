import { describe, it, before, after, beforeEach } from 'node:test';
import fs from 'node:fs';
import {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} from '@firebase/rules-unit-testing';
import {
  doc,
  getDoc,
  getDocs,
  setDoc,
  updateDoc,
  deleteDoc,
  collection,
  serverTimestamp,
} from 'firebase/firestore';

const PROJECT_ID = 'glowing-reserve-440208-j0';
const DATABASE_ID = 'ai-studio-android-nahwifix-1806bbc9-18df-491b-920d-dad0ec75c7d0';

let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      database: DATABASE_ID,
      rules: fs.readFileSync('firestore.rules', 'utf8'),
      host: '127.0.0.1',
      port: 8085,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

function validHistory(userId, overrides = {}) {
  return {
    userId,
    originalText: 'ذهب محمد الى المدرسة',
    correctedText: 'ذهب محمد إلى المدرسة',
    issueCount: 1,
    strictnessMode: 'CONSERVATIVE',
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
    ...overrides,
  };
}

describe('NahwiFix Firestore security rules', () => {
  it('denies unauthenticated access to users and history', async () => {
    const db = testEnv.unauthenticatedContext().firestore();
    await assertFails(getDoc(doc(db, 'users', 'alice')));
    await assertFails(setDoc(doc(db, 'users', 'alice', 'history', 'h1'), validHistory('alice')));
    await assertFails(getDocs(collection(db, 'users', 'alice', 'history')));
  });

  it('allows owner to create, read, update, and delete own history', async () => {
    const aliceDb = testEnv.authenticatedContext('alice').firestore();
    const ref = doc(aliceDb, 'users', 'alice', 'history', 'h1');
    await assertSucceeds(setDoc(ref, validHistory('alice')));
    await assertSucceeds(getDoc(ref));
    await assertSucceeds(getDocs(collection(aliceDb, 'users', 'alice', 'history')));
    await assertSucceeds(updateDoc(ref, {
      correctedText: 'ذهب محمّد إلى المدرسة.',
      issueCount: 2,
      updatedAt: serverTimestamp(),
    }));
    await assertSucceeds(deleteDoc(ref));
  });

  it('prevents cross-user read and write on history', async () => {
    const aliceDb = testEnv.authenticatedContext('alice').firestore();
    const bobDb = testEnv.authenticatedContext('bob').firestore();
    await assertSucceeds(setDoc(doc(aliceDb, 'users', 'alice', 'history', 'h1'), validHistory('alice')));
    await assertFails(getDoc(doc(bobDb, 'users', 'alice', 'history', 'h1')));
    await assertFails(setDoc(doc(bobDb, 'users', 'alice', 'history', 'h2'), validHistory('alice')));
    await assertFails(deleteDoc(doc(bobDb, 'users', 'alice', 'history', 'h1')));
  });

  it('rejects invalid fields, extra fields, and userId spoofing', async () => {
    const aliceDb = testEnv.authenticatedContext('alice').firestore();
    await assertFails(setDoc(doc(aliceDb, 'users', 'alice', 'history', 'bad1'), validHistory('bob')));
    await assertFails(setDoc(doc(aliceDb, 'users', 'alice', 'history', 'bad2'), validHistory('alice', { extra: true })));
    await assertFails(setDoc(doc(aliceDb, 'users', 'alice', 'history', 'bad3'), validHistory('alice', { strictnessMode: 'INVALID' })));
    await assertFails(setDoc(doc(aliceDb, 'users', 'alice', 'history', 'bad4'), validHistory('alice', { issueCount: -1 })));
  });

  it('denies access to unknown top-level collections', async () => {
    const aliceDb = testEnv.authenticatedContext('alice').firestore();
    await assertFails(getDoc(doc(aliceDb, 'admin', 'config')));
    await assertFails(setDoc(doc(aliceDb, 'public', 'post1'), { text: 'hi' }));
  });
});
