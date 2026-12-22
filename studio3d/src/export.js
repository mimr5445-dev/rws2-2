// Writes the film to an MP4 frame by frame, so quality never depends on phone speed.
import { Output, Mp4OutputFormat, WebMOutputFormat, BufferTarget, StreamTarget, CanvasSource, AudioBufferSource, getFirstEncodableVideoCodec, getFirstEncodableAudioCodec, QUALITY_HIGH } from 'mediabunny';
import { ASPECTS } from './film.js';

export function frameSize(aspect, short) { const a = ASPECTS[aspect] || 16 / 9; const e = (v) => Math.round(v / 2) * 2; return a >= 1 ? (a > 2 ? [e(short * 16 / 9), e((short * 16) / 9 / a)] : [e(short * a), e(short)]) : [e(short), e(short / a)]; }

/** @param sink null = return a Blob; otherwise { write(pos, Uint8Array), close() } */
export async function exportFilm(film, project, scenes, { short = 1080, fps = 30, blur = 0, quality = 'film', sink = null, onProgress, signal } = {}) {
  const [W, H] = frameSize(project.aspect, short); const total = scenes.reduce((s, x) => s + x.dur, 0), st = film.stage; const cv = document.createElement('canvas'); cv.width = W; cv.height = H; const g = cv.getContext('2d', { alpha: false });
  const bitrate = Math.round(W * H * fps * 0.13); const vc = await getFirstEncodableVideoCodec(['avc', 'hevc', 'vp9', 'av1', 'vp8'], { width: W, height: H, bitrate }); if (!vc) throw new Error('هذا الجهاز لا يدعم ترميز الفيديو بهذه الدقة. جرّب دقة أقل.');
  const mp4 = vc !== 'vp8', fmt = mp4 ? new Mp4OutputFormat({ fastStart: sink ? false : 'in-memory' }) : new WebMOutputFormat(); const ac = await getFirstEncodableAudioCodec(mp4 ? ['aac', 'opus', 'mp3'] : ['opus'], { numberOfChannels: 2, sampleRate: 48000 });
  const target = sink ? new StreamTarget(new WritableStream({ write: (c) => sink.write(c.position, c.data) }), { chunked: true, chunkSize: 1 << 20 }) : new BufferTarget(); const out = new Output({ format: fmt, target }); const v = new CanvasSource(cv, { codec: vc, bitrate, keyFrameInterval: 2, latencyMode: 'quality' }); out.addVideoTrack(v, { frameRate: fps }); let a = null; if (ac) { a = new AudioBufferSource({ codec: ac, bitrate: QUALITY_HIGH }); out.addAudioTrack(a); }
  const old = { q: st.quality, W: st.W, H: st.H }; let frame = 0; const frames = Math.max(1, scenes.reduce((s, x) => s + Math.round(x.dur * fps), 0));
  try {
    await out.start(); if (a) { const oc = new OfflineAudioContext(2, Math.ceil(total * 48000), 48000), m = oc.createDynamicsCompressor(); m.threshold.value = -8; m.ratio.value = 6; m.connect(oc.destination); let at = 0; for (const s of scenes) { await film.schedule(s, oc, m, at); at += s.dur; } await a.add(await oc.startRendering()); }
    for (const s of scenes) {
      await film.sync(s); if (film.lastError) throw new Error(film.lastError); st.setQuality(quality); st.resize(W, H, 1); const n = Math.round(s.dur * fps);
      for (let i = 0; i < n; i++) { if (signal?.aborted) throw new DOMException('stopped', 'AbortError'); const t = i / fps; film.renderFilm(t, { quality, blur, fps }); g.drawImage(st.renderer.domElement, 0, 0, W, H); film.drawTitles(g, W, H, t); await v.add(frame / fps, 1 / fps); frame++; onProgress?.(frame / frames, cv, frame); if (frame % 2 === 0) await new Promise((r) => setTimeout(r)); }
    }
    await out.finalize(); if (sink) { await sink.close(); return { ext: mp4 ? 'mp4' : 'webm' }; } return { blob: new Blob([target.buffer], { type: mp4 ? 'video/mp4' : 'video/webm' }), ext: mp4 ? 'mp4' : 'webm', codec: vc, audio: ac };
  } catch (e) { try { await out.cancel(); } catch { /* not started */ } throw e; } finally { st.setQuality(old.q); st.resize(old.W, old.H, 1); }
}
