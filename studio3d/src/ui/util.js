import icons from './icons.gen.js';
export const ic = (n) => { const s = document.createElement('span'); s.className = 'ic'; s.innerHTML = `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${icons[n] || ''}</svg>`; return s; };
export function h(tag, p, ...kids) {
  const [t, ...cls] = tag.split('.'), e = document.createElement(t || 'div'); if (cls.length) e.className = cls.join(' ');
  if (p && (p.nodeType || typeof p !== 'object' || Array.isArray(p))) { kids.unshift(p); p = null; }
  for (const k in p || {}) { const v = p[k]; if (v == null || v === false) continue; if (k.startsWith('on')) e.addEventListener(k.slice(2), v); else if (k === 'class') e.className += ' ' + v; else if (k === 'style') Object.assign(e.style, v); else if (k in e && k !== 'list') e[k] = v; else e.setAttribute(k, v === true ? '' : v); }
  const add = (c) => { if (c == null || c === false) return; if (Array.isArray(c)) c.forEach(add); else e.append(c.nodeType ? c : String(c)); }; kids.forEach(add); return e;
}
export const put = (e, ...kids) => { e.replaceChildren(...kids.flat(9).filter((c) => c != null && c !== false)); return e; };
export const btn = (label, icon, on, cls = '') => h('button', { type: 'button', class: 'btn ' + cls, onclick: on }, icon && ic(icon), label && h('span', label));
export const ibtn = (label, icon, on, cls = '') => h('button', { type: 'button', class: 'ibtn ' + cls, onclick: on, title: label, 'aria-label': label }, ic(icon));
export const chips = (list, cur, on, cls = '') => h('div.chips', { class: cls }, list.map(([v, l]) => h('button.chip', { type: 'button', class: v === cur ? 'on' : '', 'aria-pressed': String(v === cur), onclick: () => on(v) }, l)));
/** slider: live(value) while dragging, done() once released */
export function slider(label, v, min, max, step, live, done, fmt = (x) => +(+x).toFixed(2)) {
  const out = h('output', String(fmt(v))); const i = h('input', { type: 'range', min, max, step, 'aria-label': label }); i.value = v;
  i.addEventListener('input', () => { out.textContent = fmt(+i.value); live(+i.value); }); i.addEventListener('change', () => done?.(+i.value)); return h('label.sl', h('span', label), i, out);
}
export const toggle = (label, v, on) => h('label.tg', h('span', label), h('input', { type: 'checkbox', checked: !!v, onchange: (e) => on(e.target.checked) }));
export const sec = (title, ...k) => h('section.sec', title && h('h3', title), ...k);
export const select = (label, list, cur, on) => h('label.fld', h('span', label), h('select', { onchange: (e) => on(e.target.value) }, list.map(([v, l]) => h('option', { value: v, selected: v === cur }, l))));
export const field = (label, v, on, o = {}) => h('label.fld', h('span', label), h(o.area ? 'textarea' : 'input', { value: v ?? '', rows: 2, dir: 'auto', placeholder: o.ph || '', onchange: (e) => on(e.target.value) }));
let tt; export function toast(m, bad) { let t = document.querySelector('.toast'); if (!t) document.body.append((t = h('div.toast', { role: 'status' }))); t.textContent = m; t.className = 'toast show' + (bad ? ' bad' : ''); clearTimeout(tt); tt = setTimeout(() => (t.className = 'toast'), bad ? 5200 : 2600); }
export function dialog(title, body, actions = []) { const d = h('dialog', h('h2', title), h('div.dbody', body), h('div.dact', actions.map(([l, f, c]) => h('button.btn', { type: 'button', class: c || '', onclick: async () => { if ((await f?.()) !== false) d.close(); } }, l)))); d.addEventListener('close', () => d.remove()); d.addEventListener('click', (e) => { if (e.target === d && !d.dataset.lock) d.close(); }); d.addEventListener('cancel', (e) => { if (d.dataset.lock) e.preventDefault(); }); document.body.append(d); d.showModal(); return d; }
export const ask = (title, v = '', ok = 'حفظ') => new Promise((r) => { const i = h('input.big', { value: v, dir: 'auto' }); const d = dialog(title, i, [['إلغاء', () => r(null)], [ok, () => r(i.value.trim() || v), 'main']]); d.addEventListener('close', () => r(null)); i.select(); });
export const confirmBox = (t, body, ok) => new Promise((r) => { const d = dialog(t, body, [['إلغاء', () => r(false)], [ok, () => r(true), 'danger']]); d.addEventListener('close', () => r(false)); });
export const pickFile = (accept, multiple) => new Promise((r) => { const i = h('input', { type: 'file', accept, multiple }); i.onchange = () => r([...i.files]); i.addEventListener('cancel', () => r([])); i.click(); });
export const fmtT = (t) => `${Math.floor(t / 60)}:${(t % 60).toFixed(1).padStart(4, '0')}`;
export const native = () => window.RakanNative || null;
let cbs = new Map(), cn = 0; window.__native = (id, ok, data) => { const c = cbs.get(id); cbs.delete(id); c?.(ok, data); };
export const callNative = (fn) => new Promise((res, rej) => { const id = 'c' + ++cn; cbs.set(id, (ok, d) => (ok ? res(d) : rej(new Error(d)))); fn(id); });
export const b64 = (u8) => { let s = ''; for (let i = 0; i < u8.length; i += 0x8000) s += String.fromCharCode.apply(null, u8.subarray(i, i + 0x8000)); return btoa(s); };
export const unb64 = (s) => Uint8Array.from(atob(s), (c) => c.charCodeAt(0));
export const plural = (n, one, two, few, many) => (n === 1 ? one : n === 2 ? two : n >= 3 && n <= 10 ? `${n} ${few}` : `${n} ${many}`);
