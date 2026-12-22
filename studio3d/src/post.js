// Camera pipeline: HDR scene -> depth of field -> bloom -> film grade.
import * as THREE from 'three';

export const LOOKS = {
  natural: { name: 'طبيعي', con: 1.04, sat: 1.05, temp: 0, vig: 0.12, bloom: 0.06, grain: 0.015 },
  cinema: { name: 'سينمائي', con: 1.14, sat: 1.02, temp: 0.03, teal: 0.09, vig: 0.3, bloom: 0.1, grain: 0.035 },
  warm: { name: 'دافئ', con: 1.06, sat: 1.1, temp: 0.12, vig: 0.2, bloom: 0.12, grain: 0.02 },
  cold: { name: 'بارد', con: 1.1, sat: 0.85, temp: -0.12, vig: 0.28, bloom: 0.08, grain: 0.03 },
  dream: { name: 'حالم', con: 0.94, sat: 1.08, temp: 0.05, vig: 0.15, bloom: 0.34, grain: 0.01 },
  war: { name: 'وثائقي حربي', con: 1.22, sat: 0.6, temp: 0.03, vig: 0.35, bloom: 0.05, grain: 0.07 },
  noir: { name: 'أبيض وأسود', con: 1.25, sat: 0, temp: 0, vig: 0.4, bloom: 0.1, grain: 0.06 },
};

const vs = 'varying vec2 vUv; void main(){ vUv = uv; gl_Position = vec4(position.xy, 0., 1.); }';
const COC = `uniform sampler2D tDepth; uniform vec2 nf; uniform vec4 dof; // focus m, strength, max radius (uv.y), on
float viewZ(vec2 u){ float d = texture2D(tDepth,u).x; return (nf.x*nf.y)/(nf.y - d*(nf.y-nf.x)); }
float coc(vec2 u){ float z = viewZ(u); return clamp(dof.y*(1./dof.x - 1./z), -1., 1.); }`;

export class Post {
  constructor(renderer) {
    this.r = renderer; this.cam = new THREE.OrthographicCamera(-1, 1, 1, -1, 0, 1); this.quad = new THREE.Mesh(new THREE.PlaneGeometry(2, 2)); this.quad.frustumCulled = false; this.scn = new THREE.Scene(); this.scn.add(this.quad);
    const M = (fs, u) => new THREE.ShaderMaterial({ vertexShader: vs, fragmentShader: fs, uniforms: u, depthTest: false, depthWrite: false });
    const t = () => ({ value: null });
    const cu = () => ({ tDepth: t(), nf: { value: new THREE.Vector2() }, dof: { value: new THREE.Vector4() } });
    this.mPre = M(`varying vec2 vUv; uniform sampler2D t; ${COC} void main(){ vec3 c = min(texture2D(t,vUv).rgb, vec3(24.)); gl_FragColor = vec4(c, coc(vUv)); }`, { t: t(), ...cu() });
    this.mBlur = M(`varying vec2 vUv; uniform sampler2D t; uniform float aspect; uniform float maxR; uniform float taps;
      void main(){ vec4 c0 = texture2D(t,vUv); vec3 sum = c0.rgb; float w = 1.; float A = 0.; float near = max(-c0.a,0.);
        for(float i=1.; i<64.; i++){ if(i>taps) break; float r = sqrt(i/taps); A += 2.39996323; vec2 o = vec2(cos(A)/aspect, sin(A))*r*maxR; vec4 s = texture2D(t, vUv+o);
          float sc = abs(s.a); float reach = s.a > c0.a ? min(sc, abs(c0.a)) : sc; // background never bleeds over a sharp subject
          float k = smoothstep(r-.12, r+.04, reach); sum += s.rgb*k; w += k; near = max(near, s.a<0. ? k*(-s.a) : 0.); }
        gl_FragColor = vec4(sum/w, near); }`, { t: t(), aspect: { value: 1 }, maxR: { value: 0.02 }, taps: { value: 40 } });
    this.mDown = M(`varying vec2 vUv; uniform sampler2D t; uniform vec2 px; uniform float first; void main(){ vec3 c = texture2D(t,vUv).rgb*4.; c += texture2D(t,vUv+px).rgb + texture2D(t,vUv-px).rgb + texture2D(t,vUv+vec2(px.x,-px.y)).rgb + texture2D(t,vUv-vec2(px.x,-px.y)).rgb; c/=8.;
      if(first>.5){ c=min(c,vec3(30.)); float l=max(c.r,max(c.g,c.b)); c*=smoothstep(.8,2.4,l); } gl_FragColor=vec4(c,1.); }`, { t: t(), px: { value: new THREE.Vector2() }, first: { value: 0 } });
    this.mUp = M(`varying vec2 vUv; uniform sampler2D t; uniform sampler2D b; uniform vec2 px; void main(){ vec3 c=vec3(0.); c+=texture2D(t,vUv+vec2(-px.x*2.,0.)).rgb+texture2D(t,vUv+vec2(px.x*2.,0.)).rgb+texture2D(t,vUv+vec2(0.,px.y*2.)).rgb+texture2D(t,vUv-vec2(0.,px.y*2.)).rgb; c+=2.*(texture2D(t,vUv+px).rgb+texture2D(t,vUv-px).rgb+texture2D(t,vUv+vec2(px.x,-px.y)).rgb+texture2D(t,vUv-vec2(px.x,-px.y)).rgb); gl_FragColor=vec4(c/12.+texture2D(b,vUv).rgb,1.); }`, { t: t(), b: t(), px: { value: new THREE.Vector2() } });
    this.mAdd = M('varying vec2 vUv; uniform sampler2D t; uniform float k; void main(){ gl_FragColor=vec4(texture2D(t,vUv).rgb*k,k); }', { t: t(), k: { value: 1 } }); Object.assign(this.mAdd, { transparent: true, blending: THREE.CustomBlending, blendSrc: THREE.OneFactor, blendDst: THREE.OneFactor });
    this.mOut = M(`varying vec2 vUv; uniform sampler2D t; uniform sampler2D tB; uniform sampler2D tG; uniform vec4 g1; uniform vec4 g2; uniform float seed; uniform float fade; uniform vec3 fadeC; ${COC}
      ${THREE.ShaderChunk.tonemapping_pars_fragment}
      float rnd(vec2 p){ vec3 q=fract(vec3(p.xyx)*.1031); q+=dot(q,q.yzx+33.33); return fract((q.x+q.y)*q.z); }
      void main(){ vec3 c = texture2D(t,vUv).rgb;
        if(dof.w>.5){ vec4 b=texture2D(tB,vUv); float k=max(smoothstep(.04,.24,abs(coc(vUv))), smoothstep(.05,.5,b.a)); c=mix(c,b.rgb,k); }
        if(g2.x>0.) c += texture2D(tG,vUv).rgb*g2.x;
        c *= vec3(1.+g1.z, 1.+g1.z*.12, 1.-g1.z);
        c = AgXToneMapping(c); // scene linear -> display linear
        c = pow(max(c,0.), vec3(1./2.2)); c = mix(c, c*c*(3.-2.*c), clamp((g1.x-.9)*1.9,0.,1.)); float l = dot(c,vec3(.2126,.7152,.0722)); c = mix(vec3(l),c,g1.y*1.1);
        c += g1.w*mix(vec3(-.35,.1,.45), vec3(.35,.08,-.4), smoothstep(.15,.75,l))*.5;
        vec2 v=(vUv-.5)*1.25; c *= 1.-g2.y*smoothstep(.15,.85,dot(v,v)*1.6);
        c += (rnd(gl_FragCoord.xy+seed*61.7)-.5)*g2.z;
        c = mix(fadeC, clamp(c,0.,1.), fade); gl_FragColor = vec4(c,1.); }`, { t: t(), tB: t(), tG: t(), g1: { value: new THREE.Vector4() }, g2: { value: new THREE.Vector4() }, seed: { value: 0 }, fade: { value: 1 }, fadeC: { value: new THREE.Color(0, 0, 0) }, toneMappingExposure: { value: 1 }, ...cu() });
    this.mOut.toneMapped = false; this.w = 0;
  }
  size(w, h, samples = 4) {
    if (this.w === w && this.h === h && this.samples === samples) return; this.free(); this.w = w; this.h = h; this.samples = samples;
    const o = { type: THREE.HalfFloatType, minFilter: THREE.LinearFilter, magFilter: THREE.LinearFilter, depthBuffer: false };
    const depthTexture = new THREE.DepthTexture(w, h, THREE.UnsignedIntType);
    this.main = new THREE.WebGLRenderTarget(w, h, { ...o, depthBuffer: true, samples, depthTexture });
    const R = (k) => new THREE.WebGLRenderTarget(Math.max(1, Math.round(w / k)), Math.max(1, Math.round(h / k)), o);
    this.a = R(2); this.b = R(2); this.down = [R(2), R(4), R(8), R(16), R(32)]; this.up = [R(2), R(4), R(8), R(16)]; this.acc = null;
  }
  free() { if (!this.w) return; for (const x of [this.main, this.a, this.b, ...this.down, ...this.up, this.acc]) x?.dispose(); this.main.depthTexture.dispose(); this.w = 0; }
  pass(mat, target) { this.quad.material = mat; this.r.setRenderTarget(target); this.r.render(this.scn, this.cam); }

  /** Averages several moments of time into one frame: real motion blur. */
  accumulate(i, n) {
    if (!this.acc) this.acc = new THREE.WebGLRenderTarget(this.w, this.h, { type: THREE.HalfFloatType, depthBuffer: false });
    if (!i) { this.r.setRenderTarget(this.acc); this.r.setClearColor(0, 0); this.r.clear(); }
    this.mAdd.uniforms.t.value = this.main.texture; this.mAdd.uniforms.k.value = 1 / n; const a = this.r.autoClear; this.r.autoClear = false; this.pass(this.mAdd, this.acc); this.r.autoClear = a;
  }

  finish(camera, o, target = null) {
    const src = o.blurred ? this.acc : this.main; const L = o.grade; const D = o.dof && o.dof.on ? o.dof : null; const r = this.r;
    const dofV = (m) => { m.uniforms.tDepth.value = this.main.depthTexture; m.uniforms.nf.value.set(camera.near, camera.far); if (D) { const f = o.lens / 1000, A = f / D.f; m.uniforms.dof.value.set(Math.max(0.2, D.dist), (A * f) / 0.024 / 0.022, 0.022, 1); } else m.uniforms.dof.value.set(1, 0, 0, 0); };
    if (D) { dofV(this.mPre); this.mPre.uniforms.t.value = src.texture; this.pass(this.mPre, this.a); const b = this.mBlur.uniforms; b.t.value = this.a.texture; b.aspect.value = this.w / this.h; b.maxR.value = 0.022; b.taps.value = o.taps || 40; this.pass(this.mBlur, this.b); }
    const bl = o.bloom === false ? 0 : L.bloom || 0;
    if (bl > 0) {
      let s = src.texture, w = this.w, h = this.h;
      this.down.forEach((d, i) => { const u = this.mDown.uniforms; u.t.value = s; u.px.value.set(1 / w, 1 / h); u.first.value = i ? 0 : 1; this.pass(this.mDown, d); s = d.texture; w = d.width; h = d.height; });
      for (let i = 3; i >= 0; i--) { const u = this.mUp.uniforms, p = i === 3 ? this.down[4] : this.up[i + 1]; u.t.value = p.texture; u.b.value = this.down[i].texture; u.px.value.set(0.5 / p.width, 0.5 / p.height); this.pass(this.mUp, this.up[i]); }
    }
    const u = this.mOut.uniforms; dofV(this.mOut); u.t.value = src.texture; u.tB.value = D ? this.b.texture : null; u.tG.value = bl > 0 ? this.up[0].texture : null;
    u.g1.value.set(L.con, L.sat, L.temp || 0, L.teal || 0); u.g2.value.set(bl, L.vig || 0, o.grain === false ? 0 : L.grain || 0, 0); u.seed.value = o.seed || 0; u.fade.value = o.fade ?? 1; u.fadeC.value.setRGB(...(o.fadeWhite ? [1, 1, 1] : [0, 0, 0])); r.toneMappingExposure = o.exposure || 1; u.toneMappingExposure.value = o.exposure || 1;
    this.pass(this.mOut, target); r.setRenderTarget(null);
  }
}
