export const FPS = 24;
export const DURATION_SEC = 90;
export const TOTAL_FRAMES = FPS * DURATION_SEC; // 2,160 exact frames

export const SHOTS = [
  { code: 'SH01', titleEn: 'THE WORLD', titleAr: 'العالم', startFrame: 0, endFrame: 167, focalMm: 28 },
  { code: 'SH02', titleEn: 'THE SOLDIER', titleAr: 'الجندي', startFrame: 168, endFrame: 359, focalMm: 35 },
  { code: 'SH03', titleEn: 'THE CLASH', titleAr: 'الصدام', startFrame: 360, endFrame: 599, focalMm: 42 },
  { code: 'SH04', titleEn: 'SILENCE', titleAr: 'الصمت', startFrame: 600, endFrame: 791, focalMm: 75 },
  { code: 'SH05', titleEn: 'THE ENEMY', titleAr: 'العدو', startFrame: 792, endFrame: 1007, focalMm: 85 },
  { code: 'SH06', titleEn: 'THE HAND', titleAr: 'اليد', startFrame: 1008, endFrame: 1199, focalMm: 90 },
  { code: 'SH07', titleEn: 'THE APPROACH', titleAr: 'الاقتراب', startFrame: 1200, endFrame: 1415, focalMm: 32 },
  { code: 'SH08', titleEn: 'THE GIANT', titleAr: 'العملاق', startFrame: 1416, endFrame: 1583, focalMm: 40 },
  { code: 'SH09', titleEn: 'THE REVELATION', titleAr: 'الكشف', startFrame: 1584, endFrame: 1775, focalMm: 38 },
  { code: 'SH10', titleEn: 'THE LAST FRAME', titleAr: 'الإطار الأخير', startFrame: 1776, endFrame: 2159, focalMm: 60 },
];

export function shotForFrame(frame) {
  const f = Math.max(0, Math.min(TOTAL_FRAMES - 1, frame));
  return SHOTS.find(s => f >= s.startFrame && f <= s.endFrame) || SHOTS[SHOTS.length - 1];
}
