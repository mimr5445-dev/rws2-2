// A finished short film the user can take apart: every shot, walk and line is editable.
import { newProject, newScene } from './film.js';
import { newActor } from './actor.js';
import { CHARACTERS } from './catalog.js';
import { newShot } from './shots.js';
import { fakeVis } from './speech.js';
import { uid } from './db.js';

const who = (id, x, z, yaw) => ({ ...newActor(uid(), id, CHARACTERS.find((c) => c.id === id), [x, z, yaw]), seed: 3.7 });
const say = (t0, dur, text) => ({ id: uid(), t0, dur, text, vis: fakeVis(text, dur) });
const cl = (clip, t0, dur, o) => ({ id: uid(), clip, t0, dur, fade: 0.4, ...o });
const at = (t0, dur, o) => ({ id: uid(), t0, dur, ...o });

export function demoProject() {
  const p = newProject('لقاء في المدينة'), a = newScene('اللقاء', 'city'), b = newScene('المطاردة', 'village'); p.scenes = [a, b];
  a.dur = 21; const s = who('Male_Adult_19', -12.2, 0.8, 3.6), m = who('Female_Adult_06', -18.2, 12.2, 2.5); a.actors = [s, m]; const S = 'a:' + s.id, M = 'a:' + m.id;
  s.moves = [{ id: uid(), t0: 0, t1: 9.2, gait: 'auto', pts: [[-15.6, 5.2], [-17.4, 10.6]], endYaw: Math.atan2(-0.8, 1.6) }]; m.idle = 'idle_waiting';
  s.blocks = [cl('wave', 5, 2.3, { upper: true }), cl('talk', 9.8, 3.4), cl('listen', 13.2, 3), cl('talk_calm', 16.2, 3.8)]; m.blocks = [cl('listen', 8, 5.2), cl('talk_excited', 13.2, 3), cl('listen', 16.2, 4.8)];
  s.looks = [at(3.5, 17, { target: M })]; m.looks = [at(5.2, 15.8, { target: S })]; m.faces = [at(6, 14.5, { expr: 'happy', w: 0.7, fade: 0.8 })]; s.faces = [at(9, 11.5, { expr: 'happy', w: 0.35, fade: 0.8 })];
  s.speech = [say(10, 3, 'السلام عليكم، تأخرت عليك؟'), say(16.4, 3.2, 'إذن هيا بنا، الفيلم على وشك أن يبدأ.')]; m.speech = [say(13.4, 2.6, 'وعليكم السلام، وصلت للتو.')];
  const sh = (t0, dur, o, k) => ({ ...newShot(t0, dur, { p: [0, 0, 0], tg: [0, 0, 1], lens: 35 }), ...o, ...(k ? { keys: k } : {}) });
  a.shots = [
    sh(0, 3.6, { inn: 'fade' }, [{ t: 0, p: [-19.3, 5.2, 12.6], tg: [-12.2, 1.9, 1.5], lens: 24 }, { t: 3.6, p: [-18.6, 3.2, 11.4], tg: [-13.2, 1.5, 2.5], lens: 24 }]),
    sh(3.6, 3.4, { mode: 'follow', target: S, off: [-0.7, 1.55, 2.7], aim: 1.42, lens: 40, ahead: 0, shake: 0.6, dof: { on: true, f: 2, target: S } }), sh(7, 3, { mode: 'follow', target: S, off: [0.7, 1.75, -2.3], aim: 1.45, lens: 32, shake: 0.5 }),
    sh(10, 3.2, { shake: 0.35, dof: { on: true, f: 2, target: S } }, [{ t: 0, p: [-18.27, 1.85, 13.3], tg: [-17.55, 1.7, 10.6], lens: 50 }]), sh(13.2, 3, { shake: 0.35, dof: { on: true, f: 2, target: M } }, [{ t: 0, p: [-16.45, 1.95, 9.7], tg: [-18.0, 1.6, 12.2], lens: 50 }]),
    sh(16.2, 4.8, { mode: 'orbit', target: S + ':chest', r: 3.0, h: 0.35, from: 98, sweep: -24, lens: 26, out: 'fade', dof: { on: true, f: 4, target: S } }),
  ];
  a.titles = [{ id: uid(), kind: 'title', text: 'لقاء في المدينة', t0: 0.5, dur: 2.8, y: 0.45 }]; a.sounds = [{ id: uid(), src: 'b:crowd', name: 'همهمة ناس', t0: 0, dur: 21, vol: 0.25, loop: true, fin: 1, fout: 1.5 }, { id: uid(), src: 'b:score', name: 'موسيقى درامية', t0: 0, dur: 21, vol: 0.45, loop: true, fin: 1, fout: 2 }];

  b.dur = 10; const t = who('Male_Adult_02', -2, -12, 0.2), c = who('Police_Male_02', -3.5, -16, 0.2); b.actors = [t, c]; const T = 'a:' + t.id, C = 'a:' + c.id;
  t.moves = [{ id: uid(), t0: 0, t1: 4.2, gait: 'run', pts: [[-3.4, -4], [-0.5, 2.2]] }]; t.blocks = [{ id: uid(), clip: '@phys', t0: 4.2, dur: 5.8, fade: 0, push: [0.3, 1.1, 1.4], part: 'chest', tone: 0.25, hold: true }]; t.faces = [at(0, 5, { expr: 'afraid' })];
  c.moves = [{ id: uid(), t0: 0, t1: 5.6, gait: 'run', pts: [[-3.8, -6], [-1.6, 0.6]] }]; c.blocks = [cl('talk_angry', 6, 4)]; c.looks = [at(4.8, 5.2, { target: T + ':chest' })]; c.speech = [say(6.4, 1.6, 'قف مكانك!')]; c.faces = [at(5.6, 4.4, { expr: 'angry' })];
  b.shots = [sh(0, 2.6, { shake: 1.2, dof: { on: true, f: 3.5, target: T } , mode: 'follow', target: T, off: [0.9, 1.3, 3.4], aim: 1.2, lens: 35, ahead: 0 }), sh(2.6, 3.6, { track: T + ':chest', shake: 0.7 }, [{ t: 0, p: [3.6, 0.7, 3.6], tg: [-2, 1, -2], lens: 28 }, { t: 3.6, p: [3.1, 0.6, 5], tg: [-2, 1, -2], lens: 28 }]), sh(6.2, 3.8, { mode: 'orbit', target: C + ':chest', r: 2.6, h: -0.5, from: 20, sweep: 35, lens: 32, out: 'fade', dof: { on: true, f: 2.8, target: C } })];
  b.sounds = [{ id: uid(), src: 'b:drums', name: 'طبول', t0: 0, dur: 10, vol: 0.7, loop: true, fin: 0.2, fout: 1.5 }]; b.light.look = 'war'; return p;
}
