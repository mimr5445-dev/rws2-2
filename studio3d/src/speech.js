// Lip sync from the recorded sound itself: spectral shape -> mouth shapes.
import { VISEMES } from './face.js';
const I = (n) => VISEMES.indexOf('V_' + n);

function fft(re, im) { // in place, power of two
  const n = re.length; for (let i = 1, j = 0; i < n; i++) { let b = n >> 1; for (; j & b; b >>= 1) j ^= b; j ^= b; if (i < j) { [re[i], re[j]] = [re[j], re[i]]; [im[i], im[j]] = [im[j], im[i]]; } }
  for (let L = 2; L <= n; L <<= 1) { const a = (-2 * Math.PI) / L, wr = Math.cos(a), wi = Math.sin(a); for (let i = 0; i < n; i += L) { let cr = 1, ci = 0; for (let k = 0; k < L / 2; k++) { const p = i + k, q = p + L / 2, xr = re[q] * cr - im[q] * ci, xi = re[q] * ci + im[q] * cr; re[q] = re[p] - xr; im[q] = im[p] - xi; re[p] += xr; im[p] += xi; const t = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = t; } } }
}

/** mono samples -> [[time, viseme index, weight], …] */
export function visemesOf(x, sr) {
  const N = 1024, hop = Math.round(sr * 0.04), out = [], fr = []; const win = Float32Array.from({ length: N }, (_, i) => 0.5 - 0.5 * Math.cos((2 * Math.PI * i) / N)); let peak = 1e-5;
  for (let s = 0; s < x.length; s += hop) {
    const re = new Float32Array(N), im = new Float32Array(N); let e = 0; for (let i = 0; i < N; i++) { const v = x[s + i - N / 2] || 0; e += v * v; re[i] = (v - 0.95 * (x[s + i - N / 2 - 1] || 0)) * win[i]; } e = Math.sqrt(e / N); peak = Math.max(peak, e); fft(re, im);
    const band = (a, b) => { let t = 0; for (let k = Math.max(1, Math.round((a * N) / sr)); k <= Math.min(N / 2 - 1, Math.round((b * N) / sr)); k++) t += Math.hypot(re[k], im[k]); return t; };
    fr.push({ e, b: [band(150, 450), band(450, 800), band(800, 1300), band(1300, 1900), band(1900, 2900), band(2900, 4200), band(4200, 7800)] });
  }
  let last = -1; fr.forEach((f, i) => {
    const t = (i * hop) / sr, l = Math.min(1, Math.pow(f.e / (peak * 0.6), 0.6)), B = f.b, S = B.reduce((a, b) => a + b, 1e-6), r = B.map((v) => v / S); let v, w = 0.35 + l * 0.6; const dip = f.e < 0.3 * Math.min(fr[i - 1]?.e ?? 0, fr[i + 1]?.e ?? 0);
    if (l < 0.12) { v = I('Sil'); w = 0; } else if (dip) { v = I('PP'); w = 0.9; } else if (r[6] + r[5] * 0.5 > 0.5) { v = I('SS'); w = 0.7; } else if (r[5] + r[6] > 0.42) { v = I('CH'); w = 0.7; }
    else { const back = r[0] * 1.1 + r[1] * 0.4, open = r[1] + r[2], front = r[3] * 0.5 + r[4] * 1.25; if (open > back * 0.95 && open > front) v = I('aa'); else if (front > back * 0.7) v = r[0] > r[1] * 1.25 ? I('I') : I('E'); else v = r[1] > r[0] * 0.55 ? I('O') : I('U'); if (v === I('aa')) w = 0.3 + l * 0.7; }
    if (v === last && Math.abs(out[out.length - 1][2] - w) < 0.12) return; out.push([+t.toFixed(3), v, +w.toFixed(2)]); last = v;
  });
  return out;
}
export function mono(buf) { const a = buf.getChannelData(0); if (buf.numberOfChannels < 2) return a; const b = buf.getChannelData(1), o = new Float32Array(a.length); for (let i = 0; i < o.length; i++) o[i] = (a[i] + b[i]) / 2; return o; }

/** Encodes 16-bit WAV so recordings and generated voices are kept in one plain format. */
export function wav(x, sr) { const b = new ArrayBuffer(44 + x.length * 2), v = new DataView(b), s = (o, t) => [...t].forEach((c, i) => v.setUint8(o + i, c.charCodeAt(0))); s(0, 'RIFF'); v.setUint32(4, 36 + x.length * 2, true); s(8, 'WAVEfmt '); v.setUint32(16, 16, true); v.setUint16(20, 1, true); v.setUint16(22, 1, true); v.setUint32(24, sr, true); v.setUint32(28, sr * 2, true); v.setUint16(32, 2, true); v.setUint16(34, 16, true); s(36, 'data'); v.setUint32(40, x.length * 2, true); for (let i = 0; i < x.length; i++) v.setInt16(44 + i * 2, Math.max(-1, Math.min(1, x[i])) * 32767, true); return b; }

/** Mouth shapes from the written words, for lines without a voice */
export function fakeVis(text, dur) { const M = { ا: 10, أ: 10, آ: 10, إ: 12, ع: 10, ح: 10, ه: 10, ى: 10, ة: 10, ي: 12, و: 14, ؤ: 14, ب: 1, م: 1, ف: 2, ث: 3, ذ: 3, ظ: 3, ت: 4, د: 4, ط: 4, ض: 4, ك: 5, ق: 5, خ: 5, غ: 5, ج: 6, ش: 6, س: 7, ص: 7, ز: 7, ن: 8, ل: 8, ر: 9 }; const L = [...text].filter((c) => M[c] != null || c === ' '); const k = dur / (L.length + 1); return [[0, 0, 0], ...L.map((c, i) => [+((i + 0.5) * k).toFixed(3), M[c] ?? 0, c === ' ' ? 0 : M[c] === 10 ? 0.75 : 0.6]), [dur, 0, 0]]; }
