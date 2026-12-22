// timeline.js — film director: shots, camera keyframes, actor cues, playback & WebM recording
import * as THREE from 'three';

let uid = 0;
const nid = (p) => `${p}-${Date.now().toString(36)}-${(uid++).toString(36)}`;

const easeFns = {
  smooth: (t) => t * t * (3 - 2 * t),
  linear: (t) => t,
  cut: () => 0,
};

export class Shot {
  constructor(name = 'لقطة') {
    this.id = nid('shot');
    this.name = name;
    this.duration = 5;
    this.cameraKeys = []; // {t, pos:[x,y,z], target:[x,y,z], fov, ease}
    this.cues = [];       // {id, actorId, clip, at, fade, speed, loop}
    this.caption = '';
  }
}

export class FilmTimeline {
  constructor(camera) {
    this.camera = camera;
    this.shots = [new Shot('اللقطة الأولى')];
    this.selectedShot = 0;
    this.time = 0;
    this.playing = false;
    this.loop = false;
    this.freeCam = false;
    this.onChange = () => {};
    this.onCue = () => {};
    this.recording = false;
    this.recorder = null;
    this.recordedChunks = [];
  }

  /* ---------- shots ---------- */

  totalDuration() {
    return this.shots.reduce((s, x) => s + x.duration, 0);
  }

  shotStart(index) {
    let t = 0;
    for (let i = 0; i < index; i++) t += this.shots[i].duration;
    return t;
  }

  shotAtTime(t) {
    let acc = 0;
    for (let i = 0; i < this.shots.length; i++) {
      const end = acc + this.shots[i].duration;
      if (t < end || i === this.shots.length - 1) {
        return { index: i, local: THREE.MathUtils.clamp(t - acc, 0, this.shots[i].duration), shot: this.shots[i] };
      }
      acc = end;
    }
    return { index: 0, local: 0, shot: this.shots[0] };
  }

  addShot(fromCamera = null, name = null) {
    const shot = new Shot(name || `لقطة ${this.shots.length + 1}`);
    if (fromCamera) this.captureCamera(shot, 0, fromCamera);
    this.shots.push(shot);
    this.selectedShot = this.shots.length - 1;
    this.onChange();
    return shot;
  }

  duplicateShot(index = this.selectedShot) {
    const src = this.shots[index];
    if (!src) return null;
    const copy = JSON.parse(JSON.stringify({ ...src, id: undefined }));
    const shot = new Shot(src.name + ' (نسخة)');
    shot.duration = src.duration;
    shot.cameraKeys = copy.cameraKeys;
    shot.cues = copy.cues.map((c) => ({ ...c, id: nid('cue') }));
    shot.caption = src.caption;
    this.shots.splice(index + 1, 0, shot);
    this.selectedShot = index + 1;
    this.onChange();
    return shot;
  }

  deleteShot(index = this.selectedShot) {
    if (this.shots.length <= 1) return;
    this.shots.splice(index, 1);
    this.selectedShot = Math.max(0, index - 1);
    this.onChange();
  }

  currentShot() {
    return this.shots[this.selectedShot];
  }

  /* ---------- camera keys ---------- */

  captureCamera(shot, t, camera, target = null) {
    const tgt = target || this.#orbitTarget(camera);
    const key = {
      t,
      pos: camera.position.toArray(),
      target: tgt.toArray(),
      fov: camera.fov,
      ease: 'smooth',
    };
    shot.cameraKeys.push(key);
    shot.cameraKeys.sort((a, b) => a.t - b.t);
    this.onChange();
    return key;
  }

  #orbitTarget(camera) {
    // derive a look-at point 6m ahead of the camera
    const dir = new THREE.Vector3();
    camera.getWorldDirection(dir);
    return camera.position.clone().addScaledVector(dir, 6);
  }

  cameraStateAt(shot, localTime) {
    const keys = shot.cameraKeys;
    if (!keys.length) return null;
    if (keys.length === 1 || localTime <= keys[0].t) {
      return this.#keyState(keys[0]);
    }
    for (let i = 0; i < keys.length - 1; i++) {
      const a = keys[i];
      const b = keys[i + 1];
      if (localTime >= a.t && localTime <= b.t) {
        const span = Math.max(b.t - a.t, 1e-5);
        const raw = (localTime - a.t) / span;
        const f = (easeFns[b.ease] || easeFns.smooth)(raw);
        const sa = this.#keyState(a);
        const sb = this.#keyState(b);
        return {
          pos: sa.pos.lerp(sb.pos, f),
          target: sa.target.lerp(sb.target, f),
          fov: THREE.MathUtils.lerp(sa.fov, sb.fov, f),
        };
      }
    }
    return this.#keyState(keys[keys.length - 1]);
  }

  #keyState(k) {
    return {
      pos: new THREE.Vector3().fromArray(k.pos),
      target: new THREE.Vector3().fromArray(k.target),
      fov: k.fov ?? 45,
    };
  }

  /* ---------- playback ---------- */

  play() {
    this.playing = true;
    this._lastShotIdx = -1;
  }

  pause() {
    this.playing = false;
  }

  stop() {
    this.playing = false;
    this.time = 0;
    this._lastShotIdx = -1;
  }

  seek(t) {
    this.time = THREE.MathUtils.clamp(t, 0, Math.max(this.totalDuration() - 1e-3, 0));
    this._lastShotIdx = -1;
  }

  update(dt) {
    if (!this.playing) return;
    this.time += dt;
    const total = this.totalDuration();
    if (this.time >= total) {
      if (this.loop) {
        this.time = 0;
        this._lastShotIdx = -1;
        this._firedCues = new Set();
      } else {
        this.time = total - 1e-3;
        this.playing = false;
      }
    }

    const { index, local, shot } = this.shotAtTime(this.time);

    // fire cues when entering a shot / crossing cue times
    if (this._lastShotIdx !== index) {
      this._lastShotIdx = index;
      this._firedCues = this._firedCues || new Set();
      for (const cue of shot.cues) {
        const key = `${shot.id}:${cue.id}`;
        if (local >= cue.at && !this._firedCues.has(key)) {
          this._firedCues.add(key);
          this.#fire(cue);
        }
      }
    } else {
      for (const cue of shot.cues) {
        const key = `${shot.id}:${cue.id}`;
        if (!this._firedCues.has(key) && local >= cue.at) {
          this._firedCues.add(key);
          this.#fire(cue);
        }
      }
    }

    // camera
    if (!this.freeCam) {
      const st = this.cameraStateAt(shot, local);
      if (st) {
        this.camera.position.copy(st.pos);
        this.camera.lookAt(st.target);
        if (Math.abs(this.camera.fov - st.fov) > 0.01) {
          this.camera.fov = st.fov;
          this.camera.updateProjectionMatrix();
        }
      }
    }
    return { index, local, shot };
  }

  #fire(cue) {
    this.onCue(cue);
  }

  /* ---------- recording ---------- */

  async startRecording(canvas, fps = 30) {
    const stream = canvas.captureStream(fps);
    const mime = MediaRecorder.isTypeSupported('video/webm;codecs=vp9')
      ? 'video/webm;codecs=vp9'
      : 'video/webm;codecs=vp8';
    this.recordedChunks = [];
    this.recorder = new MediaRecorder(stream, { mimeType: mime, videoBitsPerSecond: 8_000_000 });
    this.recorder.ondataavailable = (e) => {
      if (e.data && e.data.size) this.recordedChunks.push(e.data);
    };
    this.recorder.start(250);
    this.recording = true;
    return true;
  }

  stopRecording() {
    return new Promise((resolve) => {
      if (!this.recorder) return resolve(null);
      this.recorder.onstop = () => {
        const blob = new Blob(this.recordedChunks, { type: 'video/webm' });
        this.recording = false;
        this.recorder = null;
        resolve(blob);
      };
      this.recorder.stop();
    });
  }

  /* ---------- project save / load ---------- */

  serializeProject(actorInfo) {
    return {
      format: 'rakan.scene',
      version: 1,
      savedAt: new Date().toISOString(),
      shots: this.shots,
      actors: actorInfo,
    };
  }

  loadProject(data) {
    if (data.format !== 'rakan.scene' || !Array.isArray(data.shots)) {
      throw new Error('ملف مشروع غير صالح');
    }
    this.shots = data.shots.map((s) => {
      const shot = new Shot(s.name);
      shot.id = s.id || shot.id;
      shot.duration = s.duration ?? 5;
      shot.cameraKeys = Array.isArray(s.cameraKeys) ? s.cameraKeys : [];
      shot.cues = Array.isArray(s.cues) ? s.cues : [];
      shot.caption = s.caption || '';
      return shot;
    });
    if (!this.shots.length) this.shots = [new Shot()];
    this.selectedShot = 0;
    this.time = 0;
    this.onChange();
    return data.actors || [];
  }
}

export function downloadBlob(blob, filename) {
  // Android WebView bridge first, then plain browser download
  if (window.RakanBridge && window.RakanBridge.saveBase64) {
    const reader = new FileReader();
    reader.onloadend = () => {
      const dataUrl = String(reader.result || '');
      const base64 = dataUrl.substring(dataUrl.indexOf(',') + 1);
      window.RakanBridge.saveBase64(filename, base64);
    };
    reader.readAsDataURL(blob);
    return;
  }
  const a = document.createElement('a');
  a.href = URL.createObjectURL(blob);
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  setTimeout(() => {
    URL.revokeObjectURL(a.href);
    a.remove();
  }, 4000);
}
