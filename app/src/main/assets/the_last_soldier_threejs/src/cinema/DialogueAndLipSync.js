/**
 * Rakan Studios — Dialogue, AR/EN Lip Sync & Live Listener Interaction (Three.js Parity)
 * Systems #23–#27:
 * Deterministic Arabic/English grapheme-to-viseme mapper, timeline packing,
 * facial mouth open/width evaluation, and attentive listener nodding/gaze offsets.
 */

export const VISEMES = Object.freeze({
  REST: { id: 'REST', open: 0.0, width: 0.0 },
  AA: { id: 'AA', open: 0.92, width: 0.25 },
  EE: { id: 'EE', open: 0.42, width: 0.88 },
  OO: { id: 'OO', open: 0.72, width: -0.62 },
  MM: { id: 'MM', open: 0.04, width: -0.18 },
  FF: { id: 'FF', open: 0.26, width: 0.45 },
  SS: { id: 'SS', open: 0.20, width: 0.62 },
  TT: { id: 'TT', open: 0.36, width: 0.28 }
});

const TONE_EXPRESSIONS = Object.freeze({
  CALM: { eyebrowLift: 0.05, headTilt: 0.03, jawBoost: 0.92 },
  URGENT: { eyebrowLift: 0.28, headTilt: -0.05, jawBoost: 1.18 },
  SAD: { eyebrowLift: -0.22, headTilt: 0.14, jawBoost: 0.78 },
  PROUD: { eyebrowLift: 0.14, headTilt: -0.08, jawBoost: 1.05 },
  WHISPER: { eyebrowLift: 0.08, headTilt: 0.06, jawBoost: 0.56 }
});

export function mapCharToViseme(ch) {
  const c = ch.toLowerCase();
  if ('اأإآىa'.includes(c)) return VISEMES.AA;
  if ('يئeiy'.includes(c)) return VISEMES.EE;
  if ('وؤou'.includes(c)) return VISEMES.OO;
  if ('مبپbmp'.includes(c)) return VISEMES.MM;
  if ('فfv'.includes(c)) return VISEMES.FF;
  if ('سشصزثذszc'.includes(c)) return VISEMES.SS;
  if ('تدطظلرندجحخقكtdlrn'.includes(c)) return VISEMES.TT;
  return VISEMES.REST;
}

export function generateVisemes(text, durationSec = 2.0) {
  const cleaned = String(text || '').trim();
  if (!cleaned) {
    return [{ timeSec: 0, viseme: VISEMES.REST.id, open: 0, width: 0 }];
  }
  const chars = Array.from(cleaned).filter((ch) => ch !== '\n' && ch !== '\r');
  const step = Math.max(0.04, durationSec / Math.max(1, chars.length));
  const keys = [];
  for (let i = 0; i < chars.length; i += 1) {
    const v = mapCharToViseme(chars[i]);
    keys.push({
      timeSec: Number((i * step).toFixed(4)),
      viseme: v.id,
      open: v.open,
      width: v.width
    });
  }
  keys.push({ timeSec: Number(durationSec.toFixed(4)), viseme: 'REST', open: 0, width: 0 });
  return keys;
}

export function packTimeline(lines) {
  let cursor = 0.0;
  return (lines || []).map((line) => {
    const startOffsetSec = cursor;
    const durationSec = Math.max(0.4, Number(line.durationSec) || estimateDuration(line.text));
    const visemes = Array.isArray(line.visemes) && line.visemes.length
      ? line.visemes
      : generateVisemes(line.text, durationSec);
    cursor += durationSec + Math.max(0.0, Number(line.pauseAfterSec) || 0.25);
    return {
      ...line,
      startOffsetSec,
      durationSec,
      visemes
    };
  });
}

export function evaluateDialogueAt(packedLines, timeSec) {
  for (const line of packedLines || []) {
    const local = timeSec - line.startOffsetSec;
    if (local >= 0 && local <= line.durationSec) {
      const visemes = line.visemes || [];
      let prev = visemes[0] || { timeSec: 0, viseme: 'REST', open: 0, width: 0 };
      let next = prev;
      for (let i = 0; i < visemes.length; i += 1) {
        if (visemes[i].timeSec <= local) {
          prev = visemes[i];
          next = visemes[Math.min(i + 1, visemes.length - 1)];
        }
      }
      const span = Math.max(1e-4, next.timeSec - prev.timeSec);
      const t = prev === next ? 0 : Math.min(1, Math.max(0, (local - prev.timeSec) / span));
      const tone = TONE_EXPRESSIONS[line.tone] || TONE_EXPRESSIONS.CALM;
      return {
        isSpeaking: true,
        activeSpeakerId: line.speakerId,
        activeListenerId: line.listenerId || null,
        lineId: line.id,
        text: line.text,
        viseme: prev.viseme,
        mouthOpen: (prev.open + (next.open - prev.open) * t) * tone.jawBoost,
        mouthWidth: prev.width + (next.width - prev.width) * t,
        eyebrowLift: tone.eyebrowLift,
        speakerHeadTilt: tone.headTilt,
        listenerNod: Math.sin(local * 5.2) * 0.08
      };
    }
  }
  return {
    isSpeaking: false,
    activeSpeakerId: null,
    activeListenerId: null,
    lineId: null,
    text: '',
    viseme: 'REST',
    mouthOpen: 0,
    mouthWidth: 0,
    eyebrowLift: 0,
    speakerHeadTilt: 0,
    listenerNod: 0
  };
}

function estimateDuration(text) {
  const words = String(text || '').trim().split(/\s+/).filter(Boolean).length;
  return Math.max(1.2, words * 0.42);
}
