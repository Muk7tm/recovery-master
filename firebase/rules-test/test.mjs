import { initializeTestEnvironment, assertSucceeds, assertFails } from '@firebase/rules-unit-testing';
import { readFileSync } from 'node:fs';
import { doc, setDoc, getDoc, getDocs, collection, collectionGroup, deleteDoc } from 'firebase/firestore';
import { ref, uploadString, getBytes, listAll } from 'firebase/storage';

const env = await initializeTestEnvironment({
  projectId: 'demo-recovery',
  firestore: { rules: readFileSync('../firestore.rules', 'utf8'), host: '127.0.0.1', port: 8080 },
  storage: { rules: readFileSync('../storage.rules', 'utf8'), host: '127.0.0.1', port: 9199 },
});
const K = 'ABCDEFGHJKMNPQRSTVWXYZ0123456789';
const ctx = env.unauthenticatedContext(); // the app uses no accounts
const db = ctx.firestore(), st = ctx.storage();
let n = 0; const t = async (name, p) => { await p; n++; console.log('PASS', name); };

await t('create backup root', assertSucceeds(setDoc(doc(db, `backups/${K}`), { a: 1 })));
await t('get backup root', assertSucceeds(getDoc(doc(db, `backups/${K}`))));
await t('get unknown key (exists check)', assertSucceeds(getDoc(doc(db, `backups/ZZZZZZZZZZZZZZZZZZZZZZZZZZZZZZZZ`))));
await t('write device', assertSucceeds(setDoc(doc(db, `backups/${K}/devices/d1`), { model: 'x' })));
await t('write sms', assertSucceeds(setDoc(doc(db, `backups/${K}/devices/d1/sms/m1`), { body: 'hi' })));
await t('list own devices', assertSucceeds(getDocs(collection(db, `backups/${K}/devices`))));
await t('list own sms', assertSucceeds(getDocs(collection(db, `backups/${K}/devices/d1/sms`))));
await t('delete own sms', assertSucceeds(deleteDoc(doc(db, `backups/${K}/devices/d1/sms/m1`))));
await t('cannot list all backups (find keys)', assertFails(getDocs(collection(db, 'backups'))));
await t('cannot collection-group sms', assertFails(getDocs(collectionGroup(db, 'sms'))));
await t('cannot collection-group devices', assertFails(getDocs(collectionGroup(db, 'devices'))));
await t('cannot use short/invalid key', assertFails(setDoc(doc(db, 'backups/abc/devices/d1'), { a: 1 })));
await t('cannot write outside backups', assertFails(setDoc(doc(db, 'other/x'), { a: 1 })));
await t('cannot delete backup root', assertFails(deleteDoc(doc(db, `backups/${K}`))));

await t('upload file', assertSucceeds(uploadString(ref(st, `backups/${K}/devices/d1/image/1_a.jpg`), 'data')));
await t('download file', assertSucceeds(getBytes(ref(st, `backups/${K}/devices/d1/image/1_a.jpg`))));
await t('list own files', assertSucceeds(listAll(ref(st, `backups/${K}/devices/d1/image`))));
await t('cannot list all backups in storage', assertFails(listAll(ref(st, 'backups'))));
await t('cannot list storage root', assertFails(listAll(ref(st, ''))));
await t('cannot upload with invalid key', assertFails(uploadString(ref(st, 'backups/abc/x.txt'), 'd')));
await t('cannot upload outside backups', assertFails(uploadString(ref(st, 'x.txt'), 'd')));

console.log(`${n} rules checks passed`);
await env.cleanup();
