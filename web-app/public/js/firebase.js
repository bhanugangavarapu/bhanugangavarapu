import { initializeApp } from 'https://www.gstatic.com/firebasejs/11.1.0/firebase-app.js';
import {
  getAuth,
  GoogleAuthProvider,
  onAuthStateChanged,
  signInWithPopup,
  signOut,
} from 'https://www.gstatic.com/firebasejs/11.1.0/firebase-auth.js';
import {
  collection,
  deleteDoc,
  doc,
  enableIndexedDbPersistence,
  getFirestore,
  onSnapshot,
  query,
  setDoc,
  where,
} from 'https://www.gstatic.com/firebasejs/11.1.0/firebase-firestore.js';

const firebaseConfig = {
  apiKey: 'AIzaSyD-tUg3FpKz2uoj0so4nCZ2ifXtjr3H3Ng',
  appId: '1:70982642868:web:2087093ba66c8509287be1',
  authDomain: 'horizontal-quill-1w1rw.firebaseapp.com',
  messagingSenderId: '70982642868',
  projectId: 'horizontal-quill-1w1rw',
  projectNumber: '70982642868',
  storageBucket: 'horizontal-quill-1w1rw.firebasestorage.app',
  firestoreDatabaseId: 'hourflow-db',
};

const app = initializeApp(firebaseConfig);
export const auth = getAuth(app);
export const db = getFirestore(app, firebaseConfig.firestoreDatabaseId);

try {
  enableIndexedDbPersistence(db).catch(() => {});
} catch (_) {}

export {
  collection,
  deleteDoc,
  doc,
  onAuthStateChanged,
  onSnapshot,
  query,
  setDoc,
  where,
};

export const OperationType = {
  CREATE: 'create',
  UPDATE: 'update',
  DELETE: 'delete',
  LIST: 'list',
  GET: 'get',
  WRITE: 'write',
};

export function handleFirestoreError(error, operationType, path) {
  const u = auth.currentUser;
  const errInfo = {
    error: error instanceof Error ? error.message : String(error),
    operationType,
    path,
    authInfo: {
      userId: u?.uid || null,
      email: u?.email || null,
      emailVerified: u?.emailVerified ?? null,
    },
  };
  console.error('Firestore Error:', JSON.stringify(errInfo));
}

export function getStandaloneUrl() {
  const u = new URL(window.location.href);
  if (u.hostname === '127.0.0.1') u.hostname = 'localhost';
  return u.toString();
}

export function normalizeLocalhostForAuth() {
  try {
    const u = new URL(window.location.href);
    if (u.hostname === '127.0.0.1') {
      u.hostname = 'localhost';
      window.location.replace(u.toString());
      return true;
    }
  } catch (_) {}
  return false;
}

export function isEmbeddedPreview() {
  try { return window.self !== window.top; } catch (_) { return true; }
}

export async function signInWithGoogle() {
  if (normalizeLocalhostForAuth()) return null;
  const provider = new GoogleAuthProvider();
  provider.setCustomParameters({ prompt: 'select_account' });
  const cred = await signInWithPopup(auth, provider);
  return cred.user;
}

export async function signOutUser() {
  await signOut(auth);
}
