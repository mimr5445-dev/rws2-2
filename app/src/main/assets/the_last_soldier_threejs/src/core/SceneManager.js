import * as THREE from 'three';
import { SceneGraph } from '../engine/SceneGraph.js';
import { TimelineController } from './TimelineController.js';
import { FrameRenderer } from './FrameRenderer.js';
import { BedroomBuilder } from '../environment/BedroomBuilder.js';
import { LightingDirector } from '../lighting/LightingDirector.js';
import { CameraDirector } from '../cinematography/CameraDirector.js';
import { CharacterFactory } from '../characters/CharacterFactory.js';

export class SceneManager {
  constructor(container) {
    this.scene = new THREE.Scene();
    this.scene.background = new THREE.Color(0x0c0f14);
    this.graph = new SceneGraph(this.scene);
    this.timeline = new TimelineController();
    this.lighting = new LightingDirector(this.scene);
    this.cameraDirector = new CameraDirector();
    this.renderer = new FrameRenderer(container);
    BedroomBuilder.build(this.scene);
    this.red = CharacterFactory.createSoldier({ color: 0x7a2a2d, injured: false });
    this.blue = CharacterFactory.createSoldier({ color: 0x263e59, injured: true });
    this.scene.add(this.red, this.blue);
    this.frame = 0;
  }
  renderFrame(f) {
    const state = this.timeline.evaluate(f);
    this.lighting.apply(state.warmth);
    this.cameraDirector.apply(state, this.renderer.camera);
    this.red.position.set(state.timeSec >= 70.6 ? 128 : -2.5, state.timeSec >= 70.6 ? 8.2 : 0.7, state.timeSec >= 70.6 ? 129 : 16.5);
    this.blue.position.set(state.timeSec >= 70.6 ? 136 : 6.2, state.timeSec >= 70.6 ? 8.2 : 0.7, state.timeSec >= 70.6 ? 127 : 16.2);
    this.renderer.render(this.scene, this.cameraDirector.camera);
    const shotEl = document.getElementById('shot');
    const frameEl = document.getElementById('frame');
    if (shotEl) shotEl.textContent = state.shot.code;
    if (frameEl) frameEl.textContent = String(state.frameIndex);
  }
  startPreview() {
    const tick = () => {
      this.renderFrame(this.frame);
      this.frame = (this.frame + 1) % 2160;
      setTimeout(() => requestAnimationFrame(tick), 1000 / 24);
    };
    tick();
  }
}
