// ui.js — DOM bindings for the studio (RTL Arabic)
import { downloadBlob } from '../core/timeline.js';

const $ = (id) => document.getElementById(id);

export function createUI(app) {
  const ui = {};

  /* =============== modes =============== */
  const modePanels = {
    library: $('insp-library'),
    lab: $('insp-lab'),
    direct: $('insp-direct'),
  };
  for (const tab of document.querySelectorAll('#mode-tabs .tab')) {
    tab.addEventListener('click', () => {
      for (const t of document.querySelectorAll('#mode-tabs .tab')) t.classList.remove('active');
      tab.classList.add('active');
      const mode = tab.dataset.mode;
      app.mode = mode;
      for (const [k, el] of Object.entries(modePanels)) el.classList.toggle('hidden', k !== mode);
      $('timeline-bar').classList.toggle('hidden', mode !== 'direct');
      if (mode === 'direct') ui.renderTimeline();
      ui.refresh();
    });
  }

  /* =============== transport =============== */
  $('btn-play').addEventListener('click', () => app.togglePlay());
  $('btn-stop').addEventListener('click', () => app.stopPlay());
  $('btn-record').addEventListener('click', () => app.toggleRecording());
  $('btn-shot-png').addEventListener('click', () => app.capturePNG());
  $('btn-save-project').addEventListener('click', () => app.saveProject());
  $('btn-load-project').addEventListener('click', () => $('file-project').click());
  $('file-project').addEventListener('change', (e) => {
    const f = e.target.files[0];
    if (f) app.loadProjectFile(f);
    e.target.value = '';
  });

  /* =============== viewport tools =============== */
  const tools = {
    'tool-translate': () => app.setTransformMode('translate'),
    'tool-rotate': () => app.setTransformMode('rotate'),
    'tool-scale': () => app.setTransformMode('scale'),
  };
  for (const [id, fn] of Object.entries(tools)) {
    $(id).addEventListener('click', () => {
      fn();
      for (const t of ['tool-translate', 'tool-rotate', 'tool-scale']) $(t).classList.remove('active');
      $(id).classList.add('active');
    });
  }
  $('tool-orbit').addEventListener('click', () => app.detachTransform());
  $('tool-frame').addEventListener('click', () => app.frameSelection());
  $('tool-skeleton').addEventListener('click', () => {
    const on = app.toggleSkeletonAll();
    $('tool-skeleton').classList.toggle('active', on);
  });
  $('tool-grid').addEventListener('click', () => {
    const on = !app.stage.grid.visible;
    app.stage.setGrid(on);
    $('tool-grid').classList.toggle('active', on);
  });

  /* =============== library =============== */
  $('btn-import-files').addEventListener('click', () => $('file-import').click());
  $('file-import').addEventListener('change', (e) => {
    app.importFiles([...e.target.files]);
    e.target.value = '';
  });
  $('btn-import-url').addEventListener('click', () => {
    const url = $('import-url').value.trim();
    if (url) app.importUrl(url);
  });

  ui.renderLibrary = () => {
    const root = $('library-list');
    root.innerHTML = '';
    let count = 0;
    for (const pack of app.manifest.packs) {
      const title = document.createElement('div');
      title.className = 'pack-title';
      title.textContent = pack.title;
      root.appendChild(title);
      for (const asset of pack.items) {
        count++;
        root.appendChild(assetCard(asset, pack));
      }
    }
    if (app.importedAssets.length) {
      const title = document.createElement('div');
      title.className = 'pack-title';
      title.textContent = '📥 المستورد في هذه الجلسة';
      root.appendChild(title);
      for (const asset of app.importedAssets) {
        count++;
        root.appendChild(assetCard(asset, { kind: asset.kind || 'character' }));
      }
    }
    $('library-count').textContent = `${count} عنصر`;
  };

  function assetCard(asset, pack) {
    const el = document.createElement('div');
    el.className = 'asset-card';
    el.dataset.assetId = asset.id;
    const clips = asset.clips?.length ? `🎞 ${asset.clips.length} حركة` : '';
    const joints = asset.joints != null ? `🦴 ${asset.joints} عظمة` : '';
    const morphs = asset.morphs?.length ? `😀 ${asset.morphs.length} تعبير` : '';
    el.innerHTML = `
      <div class="a-name">${asset.name}</div>
      <div class="a-sub">${[clips, joints, morphs].filter(Boolean).join(' · ') || (asset.kind || '')}</div>
      <div class="a-sub">${(asset.tags || []).slice(0, 3).map((t) => `<span class="tag">${t}</span>`).join('')}</div>
      <div class="a-actions">
        <button class="primary" data-act="add">➕ أضف للمشهد</button>
        <button class="ghost" data-act="info">تفاصيل</button>
      </div>`;
    el.addEventListener('click', (e) => {
      const act = e.target.dataset?.act;
      if (act === 'add') {
        app.addAssetToScene(asset);
        e.stopPropagation();
        return;
      }
      ui.showAssetDetail(asset);
      for (const c of document.querySelectorAll('.asset-card')) c.classList.remove('selected');
      el.classList.add('selected');
    });
    return el;
  }

  ui.showAssetDetail = (asset) => {
    const el = $('asset-detail');
    el.innerHTML = `
      <div class="d-title">${asset.name}</div>
      <div class="kv"><span>النوع</span><b>${asset.kind || '—'}</b></div>
      <div class="kv"><span>العظام</span><b>${asset.joints ?? '—'}</b></div>
      <div class="kv"><span>الحركات</span><b>${(asset.clips || []).join('، ') || '—'}</b></div>
      <div class="kv"><span>التعابير</span><b>${(asset.morphs || []).slice(0, 8).join('، ') || '—'}</b></div>
      <div class="kv"><span>الترخيص</span><b>${asset.license || '—'}</b></div>
      <div class="kv"><span>المصدر</span><b>${asset.credit || '—'}</b></div>
      <div class="row" style="margin-top:10px">
        <button class="primary" id="detail-add">➕ أضف للمشهد</button>
      </div>`;
    const btn = $('detail-add');
    if (btn) btn.addEventListener('click', () => app.addAssetToScene(asset));
  };

  /* =============== lab =============== */
  ui.renderActors = () => {
    const root = $('actor-list');
    root.innerHTML = '';
    if (!app.actors.length) {
      root.innerHTML = '<div class="muted small">أضف شخصية من المكتبة أولاً.</div>';
      return;
    }
    for (const actor of app.actors) {
      const chip = document.createElement('div');
      chip.className = 'chip' + (app.selected === actor ? ' active' : '');
      chip.innerHTML = `${actor.name} <span class="x" title="حذف">✕</span>`;
      chip.addEventListener('click', (e) => {
        if (e.target.classList.contains('x')) {
          app.removeActor(actor);
          return;
        }
        app.selectActor(actor);
      });
      root.appendChild(chip);
    }
  };

  ui.renderClips = () => {
    const root = $('clip-list');
    root.innerHTML = '';
    const actor = app.selected;
    if (!actor) {
      root.innerHTML = '<div class="muted small">حدّد شخصية لعرض حركاتها.</div>';
      return;
    }
    const names = actor.getClipNames();
    if (!names.length) {
      root.innerHTML = '<div class="muted small">لا توجد حركات مدمجة في هذا النموذج.</div>';
      return;
    }
    for (const name of names) {
      const b = document.createElement('button');
      b.className = 'clip-btn' + (actor.currentClip === name ? ' active' : '');
      b.textContent = name;
      b.addEventListener('click', () => {
        actor.play(name, { fade: parseFloat($('anim-fade').value) });
        ui.renderClips();
      });
      root.appendChild(b);
    }
  };

  $('anim-speed').addEventListener('input', (e) => {
    const v = parseFloat(e.target.value);
    $('anim-speed-val').textContent = v.toFixed(2) + '×';
    if (app.selected) app.selected.setTimeScale(v);
  });
  $('anim-fade').addEventListener('input', (e) => {
    $('anim-fade-val').textContent = parseFloat(e.target.value).toFixed(2) + 's';
  });
  $('btn-anim-pause').addEventListener('click', () => app.toggleAnimPause());
  $('btn-anim-reset').addEventListener('click', () => {
    const a = app.selected;
    if (a && a.currentClip) {
      const action = a.getAction(a.currentClip);
      if (action) { action.reset(); action.play(); }
    }
  });
  $('btn-pose-reset').addEventListener('click', () => app.resetPose());

  /* bones */
  $('btn-bones-show').addEventListener('click', () => {
    const a = app.selected;
    if (!a) return;
    const on = !a.skeletonHelpers.length;
    a.toggleSkeleton(on);
  });
  $('btn-bones-joints').addEventListener('click', () => {
    const a = app.selected;
    if (!a) return;
    if (a.jointMarkers) a.removeJointMarkers();
    else a.toggleJointMarkers(true, 0.012);
  });
  $('btn-bones-pick').addEventListener('click', () => {
    app.bonePicking = !app.bonePicking;
    $('btn-bones-pick').classList.toggle('primary', app.bonePicking);
    $('btn-bones-pick').classList.toggle('ghost', !app.bonePicking);
  });

  ui.renderBoneTree = () => {
    const root = $('bone-tree');
    root.innerHTML = '';
    const actor = app.selected;
    if (!actor || !actor.bones.length) {
      root.innerHTML = '<div class="muted small" style="direction:rtl">لا توجد عظام في النموذج المحدد.</div>';
      return;
    }
    // build hierarchy map
    const children = new Map();
    const roots = [];
    for (const b of actor.bones) {
      const p = b.parent && b.parent.isBone ? b.parent : null;
      if (p) {
        if (!children.has(p)) children.set(p, []);
        children.get(p).push(b);
      } else roots.push(b);
    }
    const makeNode = (bone, depth) => {
      const wrap = document.createElement('div');
      wrap.className = 'bone-node' + (app.selectedBone === bone ? ' selected' : '');
      const kids = children.get(bone) || [];
      const caret = kids.length ? '▾' : '·';
      wrap.innerHTML = `<span class="caret">${caret}</span>${bone.name}`;
      wrap.addEventListener('click', (e) => {
        e.stopPropagation();
        app.selectBone(bone);
        ui.renderBoneTree();
      });
      if (kids.length && depth < 12) {
        const kidsEl = document.createElement('div');
        kidsEl.className = 'kids';
        for (const k of kids) kidsEl.appendChild(makeNode(k, depth + 1));
        wrap.appendChild(kidsEl);
      }
      return wrap;
    };
    for (const r of roots) root.appendChild(makeNode(r, 0));
  };

  ui.showBoneDetail = (bone) => {
    const el = $('bone-detail');
    if (!bone) { el.textContent = ''; return; }
    const p = bone.position;
    el.innerHTML = `العظمة: <b>${bone.name}</b> · أبناء: ${bone.children.filter((c) => c.isBone).length} · الموضع (${p.x.toFixed(2)}, ${p.y.toFixed(2)}, ${p.z.toFixed(2)})`;
  };

  /* IK */
  ui.renderIKChains = () => {
    const sel = $('ik-chain-select');
    sel.innerHTML = '';
    const actor = app.selected;
    if (!actor) {
      sel.innerHTML = '<option>—</option>';
      return;
    }
    if (!actor.chainHints.length) {
      sel.innerHTML = '<option value="custom">سلسلة مخصصة (حدد عظاماً يدوياً)</option>';
      return;
    }
    for (const c of actor.chainHints) {
      const o = document.createElement('option');
      o.value = c.id;
      o.textContent = `${c.label} (${c.root} ← ${c.end})`;
      sel.appendChild(o);
    }
    const o = document.createElement('option');
    o.value = 'custom';
    o.textContent = 'سلسلة مخصصة (من العظمة المحددة)';
    sel.appendChild(o);
  };

  $('btn-ik-enable').addEventListener('click', () => {
    const id = $('ik-chain-select').value;
    app.enableIK(id);
  });
  $('ik-strength').addEventListener('input', (e) => {
    const v = parseFloat(e.target.value);
    $('ik-strength-val').textContent = v.toFixed(2);
    if (app.selected) for (const c of app.selected.ikChains) c.strength = v;
  });

  /* springs */
  $('btn-spring-add').addEventListener('click', () => app.addSpringFromSelection());
  $('btn-spring-clear').addEventListener('click', () => app.clearSprings());
  $('btn-ragdoll').addEventListener('click', () => {
    const on = app.toggleRagdoll();
    $('btn-ragdoll').textContent = on ? '🧍‍♂️ إيقاف Ragdoll (استعادة)' : '🧍‍♂️ تفعيل الدمى المتراخية (Ragdoll)';
    $('btn-ragdoll').classList.toggle('primary', on);
    $('btn-ragdoll').classList.toggle('danger', !on);
  });

  for (const [id, fn, labelId, fmt] of [
    ['phys-gravity', (v) => app.physics.setGravity(v), 'phys-gravity-val', (v) => v.toFixed(1)],
    ['phys-wind', (v) => app.physics.setWind(v), 'phys-wind-val', (v) => v.toFixed(1)],
    ['phys-stiff', (v) => app.physics.setStiffness(v), 'phys-stiff-val', (v) => v.toFixed(2)],
    ['phys-damp', (v) => app.physics.setDamping(v), 'phys-damp-val', (v) => v.toFixed(2)],
  ]) {
    $(id).addEventListener('input', (e) => {
      const v = parseFloat(e.target.value);
      fn(v);
      $(labelId).textContent = fmt(v);
    });
  }

  ui.renderSprings = () => {
    const root = $('spring-list');
    root.innerHTML = '';
    for (const { chain, actor } of app.physics.chains) {
      const chip = document.createElement('div');
      chip.className = 'chip active';
      chip.innerHTML = `سلسلة مرنة: ${chain.bones.length} عظام (${actor.name}) <span class="x">✕</span>`;
      chip.addEventListener('click', () => {
        app.removeSpring(chain);
        ui.renderSprings();
      });
      root.appendChild(chip);
    }
    if (!app.physics.chains.length) {
      root.innerHTML = '<div class="muted small">لا سلاسل مرنة — حدّد عظمة (مثل الذيل أو الشعر) ثم اضغط ➕.</div>';
    }
  };

  /* morphs */
  ui.renderMorphs = () => {
    const root = $('morph-list');
    root.innerHTML = '';
    const actor = app.selected;
    if (!actor || !actor.morphs.size) {
      root.innerHTML = '<div class="muted small">لا يحتوي النموذج المحدد على شكل وجه.</div>';
      return;
    }
    for (const [name] of actor.morphs) {
      const row = document.createElement('div');
      row.className = 'morph-row';
      row.innerHTML = `<label title="${name}">${name}</label><input type="range" min="0" max="1" step="0.01" value="0" />`;
      const slider = row.querySelector('input');
      slider.addEventListener('input', () => actor.setMorph(name, parseFloat(slider.value)));
      root.appendChild(row);
    }
  };

  $('root-motion').addEventListener('change', (e) => {
    if (app.selected) app.selected.rootMotion = e.target.checked;
  });

  /* =============== director =============== */
  ui.renderShots = () => {
    const root = $('shot-list');
    root.innerHTML = '';
    app.film.shots.forEach((shot, i) => {
      const el = document.createElement('div');
      el.className = 'shot-item' + (i === app.film.selectedShot ? ' active' : '');
      el.innerHTML = `<span>${i + 1}. ${shot.name}</span><span class="muted">${shot.duration.toFixed(1)}s · 🎥${shot.cameraKeys.length} · 🎭${shot.cues.length}</span>`;
      el.addEventListener('click', () => {
        app.film.selectedShot = i;
        app.film.seek(app.film.shotStart(i));
        ui.renderShots();
        ui.renderCamKeys();
        ui.renderCues();
        $('shot-caption').value = shot.caption || '';
      });
      root.appendChild(el);
    });
    const shot = app.film.currentShot();
    if (shot) $('shot-caption').value = shot.caption || '';
  };

  $('btn-shot-add').addEventListener('click', () => {
    app.film.addShot(app.stage.camera, `لقطة ${app.film.shots.length + 1}`);
    ui.renderShots();
    ui.renderTimeline();
  });
  $('btn-shot-dup').addEventListener('click', () => {
    app.film.duplicateShot();
    ui.renderShots();
    ui.renderTimeline();
  });
  $('btn-shot-del').addEventListener('click', () => {
    app.film.deleteShot();
    ui.renderShots();
    ui.renderTimeline();
  });
  $('shot-caption').addEventListener('input', (e) => {
    const shot = app.film.currentShot();
    if (shot) shot.caption = e.target.value;
  });

  ui.renderCamKeys = () => {
    const root = $('cam-keys');
    root.innerHTML = '';
    const shot = app.film.currentShot();
    if (!shot) return;
    shot.cameraKeys.forEach((k, i) => {
      const el = document.createElement('div');
      el.className = 'cam-key' + (i === app.selectedCamKey ? ' selected' : '');
      el.innerHTML = `<span>t=${k.t.toFixed(2)}s · FOV ${Math.round(k.fov)} · (${k.pos.map((v) => v.toFixed(1)).join(', ')})</span><span class="x">✕</span>`;
      el.addEventListener('click', (e) => {
        if (e.target.classList.contains('x')) {
          shot.cameraKeys.splice(i, 1);
          app.selectedCamKey = -1;
        } else {
          app.selectedCamKey = i;
          app.stage.camera.position.fromArray(k.pos);
          app.stage.camera.lookAt(...k.target);
          app.stage.camera.fov = k.fov;
          app.stage.camera.updateProjectionMatrix();
          $('cam-fov').value = k.fov;
          $('cam-ease').value = k.ease || 'smooth';
        }
        ui.renderCamKeys();
      });
      root.appendChild(el);
    });
  };

  $('btn-cam-add').addEventListener('click', () => {
    const shot = app.film.currentShot();
    if (!shot) return;
    const t = Math.max(0, app.film.time - app.film.shotStart(app.film.selectedShot));
    const key = app.film.captureCamera(shot, t, app.stage.camera, app.stage.orbit.target.clone());
    key.ease = $('cam-ease').value;
    key.fov = parseFloat($('cam-fov').value);
    ui.renderCamKeys();
  });
  $('btn-cam-del').addEventListener('click', () => {
    const shot = app.film.currentShot();
    if (shot && app.selectedCamKey >= 0) {
      shot.cameraKeys.splice(app.selectedCamKey, 1);
      app.selectedCamKey = -1;
      ui.renderCamKeys();
    }
  });
  $('cam-fov').addEventListener('input', (e) => {
    const shot = app.film.currentShot();
    const k = shot?.cameraKeys[app.selectedCamKey];
    if (k) {
      k.fov = parseFloat(e.target.value);
      ui.renderCamKeys();
    }
  });
  $('cam-ease').addEventListener('change', (e) => {
    const shot = app.film.currentShot();
    const k = shot?.cameraKeys[app.selectedCamKey];
    if (k) k.ease = e.target.value;
  });

  ui.renderCues = () => {
    const actorSel = $('cue-actor');
    const clipSel = $('cue-clip');
    actorSel.innerHTML = '';
    for (const a of app.actors) {
      const o = document.createElement('option');
      o.value = a.id;
      o.textContent = a.name;
      actorSel.appendChild(o);
    }
    const fillClips = () => {
      clipSel.innerHTML = '';
      const a = app.actors.find((x) => x.id === actorSel.value) || app.actors[0];
      if (!a) return;
      for (const c of a.getClipNames()) {
        const o = document.createElement('option');
        o.value = c;
        o.textContent = c;
        clipSel.appendChild(o);
      }
    };
    actorSel.onchange = fillClips;
    fillClips();

    const root = $('cue-list');
    root.innerHTML = '';
    const shot = app.film.currentShot();
    if (!shot) return;
    shot.cues.forEach((cue, i) => {
      const actor = app.actors.find((a) => a.id === cue.actorId);
      const el = document.createElement('div');
      el.className = 'cue-item';
      el.innerHTML = `<span>${actor?.name || '؟'} ← ${cue.clip} @ ${cue.at}s</span><span class="x">✕</span>`;
      el.addEventListener('click', (e) => {
        if (e.target.classList.contains('x')) {
          shot.cues.splice(i, 1);
          ui.renderCues();
        }
      });
      root.appendChild(el);
    });
  };

  $('btn-cue-add').addEventListener('click', () => {
    const shot = app.film.currentShot();
    if (!shot) return;
    shot.cues.push({
      id: `cue-${Math.random().toString(36).slice(2, 8)}`,
      actorId: $('cue-actor').value,
      clip: $('cue-clip').value,
      at: parseFloat($('cue-time').value) || 0,
      fade: parseFloat($('cue-fade').value) || 0.3,
      speed: 1,
      loop: true,
    });
    ui.renderCues();
    ui.renderShots();
  });

  /* lighting */
  $('light-preset').addEventListener('change', (e) => app.stage.applyPreset(e.target.value));
  $('fog-amount').addEventListener('input', (e) => {
    const v = parseFloat(e.target.value);
    $('fog-amount-val').textContent = v.toFixed(2);
    app.stage.setFogAmount(v);
  });
  $('exposure').addEventListener('input', (e) => {
    const v = parseFloat(e.target.value);
    $('exposure-val').textContent = v.toFixed(2);
    app.stage.setExposure(v);
  });

  /* film */
  $('btn-film-play').addEventListener('click', () => app.playFilm());
  $('btn-film-stop').addEventListener('click', () => app.stopPlay());
  $('film-loop').addEventListener('change', (e) => { app.film.loop = e.target.checked; });
  $('film-free-cam').addEventListener('change', (e) => { app.film.freeCam = e.target.checked; });

  /* =============== timeline bar =============== */
  ui.renderTimeline = () => {
    const ruler = $('timeline-ruler');
    const track = $('timeline-track');
    if (!ruler || !track) return;
    ruler.innerHTML = '';
    track.innerHTML = '';
    const total = Math.max(app.film.totalDuration(), 1);
    const px = track.clientWidth || 800;

    const fmt = (t) => `${Math.floor(t / 60)}:${(t % 60).toFixed(1).padStart(4, '0')}`;
    const step = total > 60 ? 10 : total > 20 ? 5 : 1;
    for (let t = 0; t <= total; t += step) {
      const tick = document.createElement('div');
      tick.className = 'tl-tick';
      tick.style.left = `${(t / total) * 100}%`;
      tick.textContent = fmt(t);
      ruler.appendChild(tick);
    }

    let acc = 0;
    app.film.shots.forEach((shot, i) => {
      const el = document.createElement('div');
      el.className = 'tl-shot' + (i === app.film.selectedShot ? ' active' : '');
      el.style.left = `${(acc / total) * 100}%`;
      el.style.width = `${(shot.duration / total) * 100}%`;
      el.textContent = `${i + 1}. ${shot.name}`;
      el.addEventListener('click', (e) => {
        e.stopPropagation();
        app.film.selectedShot = i;
        app.film.seek(acc);
        ui.renderShots();
        ui.renderCamKeys();
        ui.renderCues();
        ui.renderTimeline();
      });
      track.appendChild(el);
      acc += shot.duration;
    });

    const head = document.createElement('div');
    head.className = 'tl-playhead';
    head.id = 'tl-playhead';
    head.style.left = `${(app.film.time / total) * 100}%`;
    track.appendChild(head);

    const seek = (e) => {
      const rect = track.getBoundingClientRect();
      const f = (e.clientX - rect.left) / rect.width;
      app.film.seek(f * total);
      ui.updatePlayhead();
    };
    track.onclick = seek;
    ruler.onclick = seek;
  };

  ui.updatePlayhead = () => {
    const head = $('tl-playhead');
    if (!head) return;
    const total = Math.max(app.film.totalDuration(), 1);
    head.style.left = `${(app.film.time / total) * 100}%`;
    $('time-label').textContent = formatTime(app.film.time);
  };

  /* =============== misc =============== */
  function formatTime(t) {
    const m = Math.floor(t / 60);
    const s = t - m * 60;
    return `${String(m).padStart(2, '0')}:${s.toFixed(1).padStart(4, '0')}`;
  }
  ui.formatTime = formatTime;

  ui.setLoading = (on, text = 'جارٍ التحميل…', frac = 0) => {
    $('loading-overlay').classList.toggle('hidden', !on);
    if (on) {
      $('loading-text').textContent = text;
      $('loading-bar').style.width = `${Math.round(frac * 100)}%`;
    }
  };

  ui.setStatus = (text) => { $('status-info').textContent = text; };
  ui.setSelectedLabel = (text) => { $('hud-selected').textContent = text; };
  ui.setFps = (fps) => { $('hud-fps').textContent = `${fps} FPS`; };
  ui.setRec = (on, seconds = 0) => {
    $('hud-rec').classList.toggle('hidden', !on);
    $('btn-record').classList.toggle('on', on);
    $('hud-rec-time').textContent = formatTime(seconds);
  };
  ui.showCaption = (text) => {
    const bar = $('caption-bar');
    if (!text) { bar.classList.add('hidden'); return; }
    bar.textContent = text;
    bar.classList.remove('hidden');
  };

  ui.refresh = () => {
    ui.renderLibrary();
    ui.renderActors();
    ui.renderClips();
    ui.renderBoneTree();
    ui.renderIKChains();
    ui.renderSprings();
    ui.renderMorphs();
    ui.renderShots();
    ui.renderCamKeys();
    ui.renderCues();
    if (app.mode === 'direct') ui.renderTimeline();
  };

  return ui;
}
