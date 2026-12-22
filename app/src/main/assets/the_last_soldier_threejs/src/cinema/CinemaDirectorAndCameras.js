/**
 * Rakan Studios — Multi-Cam, 180-Degree Axis Continuity & Offline Intent Director (Three.js Parity)
 * Systems #29, #31–#35, #60–#62, #64:
 * Resolves cinematic camera shots honoring the 180-degree rule, suggests auto-coverage shots,
 * and translates Arabic/English director intent phrases deterministically without network access.
 */

export const CAMERA_SHOTS = Object.freeze({
  MASTER_WIDE: { id: 'MASTER_WIDE', labelAr: 'لقطة عامة', fov: 46, distance: 7.4, height: 2.35, yawOffsetDeg: 18 },
  OVER_SHOULDER: { id: 'OVER_SHOULDER', labelAr: 'فوق الكتف', fov: 38, distance: 2.9, height: 1.58, yawOffsetDeg: 152 },
  CLOSE_UP: { id: 'CLOSE_UP', labelAr: 'لقطة قريبة', fov: 30, distance: 1.9, height: 1.52, yawOffsetDeg: 12 },
  TWO_SHOT: { id: 'TWO_SHOT', labelAr: 'لقطة ثنائية', fov: 42, distance: 4.5, height: 1.65, yawOffsetDeg: 0 },
  LOW_HERO: { id: 'LOW_HERO', labelAr: 'زاوية بطل منخفضة', fov: 36, distance: 3.6, height: 0.72, yawOffsetDeg: -22 },
  ORBIT_FREE: { id: 'ORBIT_FREE', labelAr: 'مدار حر', fov: 44, distance: 5.8, height: 2.1, yawOffsetDeg: 0 }
});

/**
 * Computes a camera position and look-at target while keeping the camera on the
 * chosen side of the 180-degree action axis (axisSign: +1 or -1).
 */
export function resolveCameraPose(shotId, primaryPos, secondaryPos = null, config = {}) {
  const shot = CAMERA_SHOTS[shotId] || CAMERA_SHOTS.MASTER_WIDE;
  const axisSign = config.respectAxis180 === false ? 1 : (config.axisSign ?? 1);
  const focalX = secondaryPos ? (primaryPos.x + secondaryPos.x) * 0.5 : primaryPos.x;
  const focalY = (primaryPos.y ?? 0) + 1.15;
  const focalZ = secondaryPos ? (primaryPos.z + secondaryPos.z) * 0.5 : primaryPos.z;

  const baseAngleRad = secondaryPos
    ? Math.atan2(secondaryPos.z - primaryPos.z, secondaryPos.x - primaryPos.x)
    : 0;
  const yawRad = baseAngleRad + ((shot.yawOffsetDeg * Math.PI) / 180) * axisSign;
  const dist = shot.distance * (config.distanceScale ?? 1.0);

  return {
    shotId: shot.id,
    labelAr: shot.labelAr,
    fov: shot.fov,
    position: {
      x: focalX + Math.cos(yawRad) * dist,
      y: shot.height + (config.heightOffset ?? 0),
      z: focalZ + Math.sin(yawRad) * dist
    },
    lookAt: {
      x: shotId === 'CLOSE_UP' ? primaryPos.x : focalX,
      y: shotId === 'CLOSE_UP' ? (primaryPos.y ?? 0) + 1.48 : focalY,
      z: shotId === 'CLOSE_UP' ? primaryPos.z : focalZ
    }
  };
}

export function suggestAutoCoverageShot(activeDialogueState, lineIndex = 0) {
  if (!activeDialogueState?.isSpeaking) return 'MASTER_WIDE';
  if (lineIndex % 3 === 0) return 'CLOSE_UP';
  if (lineIndex % 3 === 1) return 'OVER_SHOULDER';
  return 'TWO_SHOT';
}

/**
 * Deterministic offline Arabic/English intent parser for the Cinema Director.
 */
export function planFromIntent(rawPrompt) {
  const p = String(rawPrompt || '').toLowerCase();
  let recommendedShot = 'MASTER_WIDE';
  let recommendedDna = 'COMMANDER_STRIDE';
  let recommendedTone = 'CALM';
  const notesAr = [];

  if (/(مطر|حزن|هادئ|وداع|sad|rain|quiet)/.test(p)) {
    recommendedShot = 'CLOSE_UP';
    recommendedDna = 'CIVILIAN_CALM';
    recommendedTone = 'SAD';
    notesAr.push('تم اختيار لقطة قريبة وإيقاع هادئ لابراز المشاعر');
  } else if (/(إنقاذ|اسرع|ركض|عاجل|طوارئ|rescue|urgent|run)/.test(p)) {
    recommendedShot = 'LOW_HERO';
    recommendedDna = 'HURRIED_RESCUE';
    recommendedTone = 'URGENT';
    notesAr.push('تم رفع سرعة Motion DNA واختيار زاوية بطل منخفضة');
  } else if (/(تسلل|خفية|ظلام|ليل|stealth|sneak|night)/.test(p)) {
    recommendedShot = 'OVER_SHOULDER';
    recommendedDna = 'TACTICAL_STEALTH';
    recommendedTone = 'WHISPER';
    notesAr.push('تم تفعيل وضعية التسلل والهمس ولقطة فوق الكتف');
  } else if (/(حوار|محادثة|نقاش|dialogue|talk|conversation)/.test(p)) {
    recommendedShot = 'TWO_SHOT';
    recommendedDna = 'GUARD_WATCH';
    recommendedTone = 'CALM';
    notesAr.push('تم اختيار لقطة ثنائية تحترم محور 180 درجة');
  } else {
    notesAr.push('تم تطبيق تكوين سينمائي متوازن للقطة العامة');
  }

  return {
    recommendedShot,
    recommendedDna,
    recommendedTone,
    enableAutoCoverage: /(حوار|محادثة|مشهد|dialogue|coverage|تغطية)/.test(p),
    notesAr
  };
}
