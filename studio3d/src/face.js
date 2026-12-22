// Facial shapes. Names are the ARKit ones without prefix; files may call them
// AK_44_MouthSmileLeft (Rocketbox), mouthSmileLeft / mouthSmile_L (ARKit), or VRM presets.
const LR = (n, w) => ({ [n + 'Left']: w, [n + 'Right']: w });
export const EXPR = {
  neutral: {},
  happy: { ...LR('MouthSmile', 1), ...LR('MouthDimple', 0.6), ...LR('MouthUpperUp', 0.3), ...LR('MouthLowerDown', 0.25), JawOpen: 0.08, ...LR('EyeSquint', 1), ...LR('CheekSquint', 1), BrowInnerUp: 0.15, ...LR('BrowOuterUp', 0.35) },
  sad: { BrowInnerUp: 1, ...LR('BrowDown', 0.3), ...LR('MouthFrown', 0.9), MouthShrugLower: 0.5, ...LR('EyeSquint', 0.5) },
  angry: { ...LR('BrowDown', 1), ...LR('EyeWide', 0.3), ...LR('NoseSneer', 0.6), ...LR('MouthPress', 1), ...LR('MouthFrown', 1), MouthShrugLower: 0.5 },
  surprised: { BrowInnerUp: 1, ...LR('BrowOuterUp', 1), ...LR('EyeWide', 1), JawOpen: 0.5, MouthFunnel: 0.2 },
  afraid: { BrowInnerUp: 1, ...LR('BrowDown', 0.25), ...LR('BrowOuterUp', 0.5), ...LR('EyeWide', 1), ...LR('MouthStretch', 1), ...LR('MouthLowerDown', 0.4), JawOpen: 0.15 },
  disgusted: { NoseSneerLeft: 1, NoseSneerRight: 0.6, MouthUpperUpLeft: 0.9, MouthUpperUpRight: 0.4, MouthShrugUpper: 0.3, ...LR('MouthFrown', 0.5), ...LR('BrowDown', 0.4), ...LR('EyeSquint', 0.6) },
};
export const VISEMES = ['V_Sil', 'V_PP', 'V_FF', 'V_TH', 'V_DD', 'V_KK', 'V_CH', 'V_SS', 'V_nn', 'V_RR', 'V_aa', 'V_E', 'V_I', 'V_O', 'V_U'];
export const FACE_SLIDERS = [['BrowInnerUp', 'رفع الحاجبين'], ['BrowDown*', 'عقد الحاجبين'], ['EyeBlink*', 'إغلاق العينين'], ['EyeWide*', 'توسيع العينين'], ['EyeSquint*', 'تضييق العينين'], ['JawOpen', 'فتح الفم'], ['MouthSmile*', 'ابتسامة'], ['MouthFrown*', 'عبوس'], ['MouthPucker', 'ضم الشفتين'], ['CheekPuff', 'نفخ الخدين'], ['NoseSneer*', 'تجعيد الأنف'], ['MouthFunnel', 'تدوير الفم']];
export const expandShape = (n, w) => (n.endsWith('*') ? { [n.slice(0, -1) + 'Left']: w, [n.slice(0, -1) + 'Right']: w } : { [n]: w });

const VRM = { a: 'V_aa', aa: 'V_aa', i: 'V_I', ih: 'V_I', u: 'V_U', ou: 'V_U', e: 'V_E', ee: 'V_E', o: 'V_O', oh: 'V_O', blinkl: 'EyeBlinkLeft', blinkr: 'EyeBlinkRight' };
export function canonMorph(name) {
  let n = name.replace(/^.*\./, ''); let m = /^AA_VI_\d+_(\w+)$/.exec(n); if (m) return 'V_' + m[1];
  m = /^AK_\d+_(\w+)$/.exec(n); if (m) return m[1];
  m = /^viseme_(\w+)$/i.exec(n); if (m) return 'V_' + ({ sil: 'Sil', PP: 'PP', FF: 'FF', TH: 'TH', DD: 'DD', kk: 'KK', CH: 'CH', SS: 'SS', nn: 'nn', RR: 'RR', aa: 'aa', E: 'E', I: 'I', O: 'O', U: 'U' }[m[1]] || m[1]);
  n = n.replace(/_L$/, 'Left').replace(/_R$/, 'Right'); const k = n.toLowerCase().replace(/^fcl_(mth|eye|all|brw)_/, ''); if (VRM[k]) return VRM[k];
  return n.charAt(0).toUpperCase() + n.slice(1);
}
export function morphTable(root) {
  const T = new Map();
  root.traverse((o) => { if (!o.morphTargetDictionary) return; for (const n in o.morphTargetDictionary) { const c = canonMorph(n); if (!T.has(c)) T.set(c, []); T.get(c).push([o, o.morphTargetDictionary[n]]); } });
  if (!T.has('V_aa') && T.has('JawOpen')) for (const v of ['V_aa', 'V_E', 'V_O']) T.set(v, T.get('JawOpen'));
  return T;
}
