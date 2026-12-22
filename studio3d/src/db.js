// Small promise wrapper over IndexedDB: projects, imported models, motions, sounds.
const STORES = ['projects', 'models', 'motions', 'audio', 'kv'];
let dbp = null;
const open = () => (dbp ||= new Promise((res, rej) => {
  const r = indexedDB.open('rakan-studio3d', 1);
  r.onupgradeneeded = () => { for (const s of STORES) if (!r.result.objectStoreNames.contains(s)) r.result.createObjectStore(s, { keyPath: 'id' }); };
  r.onsuccess = () => res(r.result); r.onerror = () => rej(r.error);
}));
const tx = async (store, mode, fn) => {
  const d = await open();
  return new Promise((res, rej) => { const t = d.transaction(store, mode), q = fn(t.objectStore(store)); t.oncomplete = () => res(q?.result); t.onerror = t.onabort = () => rej(t.error || new Error('تعذر الحفظ: المساحة غير كافية')); });
};
export const get = (s, id) => tx(s, 'readonly', (o) => o.get(id));
export const all = (s) => tx(s, 'readonly', (o) => o.getAll());
export const put = (s, v) => tx(s, 'readwrite', (o) => o.put(v));
export const del = (s, id) => tx(s, 'readwrite', (o) => o.delete(id));
/** Lists records without their heavy `data` field. */
export async function list(s) {
  const d = await open();
  return new Promise((res, rej) => { const out = [], r = d.transaction(s).objectStore(s).openCursor(); r.onsuccess = () => { const c = r.result; if (!c) return res(out); const { data, ...m } = c.value; out.push(m); c.continue(); }; r.onerror = () => rej(r.error); });
}
export const uid = () => Date.now().toString(36) + Math.random().toString(36).slice(2, 7);
