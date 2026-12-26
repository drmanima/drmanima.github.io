// Everything that is drawn: the crystal heart, the six beat rings around it, the worlds behind
// them and, while flying, the ship, the melody string, the crystals and the pillars.
import * as THREE from 'three';
import { EffectComposer } from 'three/examples/jsm/postprocessing/EffectComposer.js';
import { RenderPass } from 'three/examples/jsm/postprocessing/RenderPass.js';
import { UnrealBloomPass } from 'three/examples/jsm/postprocessing/UnrealBloomPass.js';
import { makeWorlds } from './worlds.js';
import { makeShip } from './ship.js';

const V3 = THREE.Vector3, lerp = THREE.MathUtils.lerp, clamp = THREE.MathUtils.clamp;
export const ease = (from, to, rate, dt) => lerp(from, to, 1 - Math.exp(-rate * dt));

const NOISE = /* glsl */`
float hash(vec3 p){ p=fract(p*.3183099+.1); p*=17.; return fract(p.x*p.y*p.z*(p.x+p.y+p.z)); }
float noise(vec3 x){ vec3 i=floor(x), f=fract(x); f=f*f*(3.-2.*f);
  return mix(mix(mix(hash(i),hash(i+vec3(1,0,0)),f.x),mix(hash(i+vec3(0,1,0)),hash(i+vec3(1,1,0)),f.x),f.y),
             mix(mix(hash(i+vec3(0,0,1)),hash(i+vec3(1,0,1)),f.x),mix(hash(i+vec3(0,1,1)),hash(i+vec3(1,1,1)),f.x),f.y),f.z); }`;

/** A heart cut like a crystal: for every direction, the distance to the surface of a heart formula. */
export function heartGeometry(detail = 3) {
  const g = new THREE.IcosahedronGeometry(1, detail), p = g.attributes.position, v = new V3();
  const f = (x, y, z) => { const a = x * x + 2.25 * z * z + y * y - 1; return a * a * a - x * x * y * y * y - 0.1125 * z * z * y * y * y; };
  for (let i = 0; i < p.count; i++) {
    v.fromBufferAttribute(p, i).normalize();
    let lo = 0.05, hi = 2;                                  // the last crossing from inside to outside
    for (let r = 2; r > 0.05; r -= 0.02) if (f(v.x * r, v.y * r, v.z * r) < 0) { lo = r; hi = r + 0.02; break; }
    for (let k = 0; k < 12; k++) { const m = (lo + hi) / 2; if (f(v.x * m, v.y * m, v.z * m) < 0) lo = m; else hi = m; }
    p.setXYZ(i, v.x * lo, v.y * lo + 0.08, v.z * lo);
  }
  const flat = g.index ? g.toNonIndexed() : g;
  flat.computeVertexNormals();
  return flat;
}

function makeHeart(shared) {
  const mat = new THREE.ShaderMaterial({
    uniforms: { ...shared, uBeat: { value: 0 }, uGlow: { value: 1 } },
    vertexShader: /* glsl */`
      varying vec3 vN, vV, vP; varying float vFacet;
      uniform float uBeat;
      void main(){ vP=position; vec4 w=modelMatrix*vec4(position*(1.+uBeat*.10),1.); vN=normalize(mat3(modelMatrix)*normal); vV=normalize(cameraPosition-w.xyz);
        vFacet=fract(sin(dot(floor(normal*37.),vec3(12.9,78.2,37.7)))*43758.5); gl_Position=projectionMatrix*viewMatrix*w; }`,
    fragmentShader: /* glsl */`
      varying vec3 vN, vV, vP; varying float vFacet;
      uniform vec3 uMain, uLight, uSecond, uFar; uniform float uTime, uBeat, uGlow;
      ${NOISE}
      vec3 studio(vec3 d){                                  // light strips that the facets reflect
        float a=smoothstep(.10,.0,abs(d.y-.55+d.x*.25)), b=smoothstep(.07,.0,abs(d.x+.62)), c=smoothstep(.05,.0,abs(d.y+.35-d.x*.4));
        return uLight*a*1.1+uMain*b*1.2+uSecond*c*.9+uFar*(.5+.5*d.y)*.6; }
      void main(){
        vec3 n=normalize(vN), v=normalize(vV); float ndv=max(dot(n,v),0.), rim=pow(1.-ndv,2.4);
        vec3 refl=studio(reflect(-v,n)), bent=refract(-v,n,.66);
        float t=uTime*.45, core=noise(vP*2.3+bent*1.1+vec3(0.,-t,t*.6)); core=smoothstep(.25,.95,core+uBeat*.35);
        float depth=smoothstep(1.15,.0,length(vP.xy-bent.xy*.35));
        vec3 c=mix(uMain*.16,uMain*.95,core)*(.35+depth*.9);
        c+=uLight*pow(core,4.)*depth*(.55+uBeat*.9);
        c+=refl*(.55+.5*vFacet)+uSecond*rim*.8+uLight*pow(rim,3.)*.6;
        c*=.55+.45*vFacet+uBeat*.35;
        gl_FragColor=vec4(c*uGlow,1.); }`,
  });
  const mesh = new THREE.Mesh(heartGeometry(), mat);
  const halo = new THREE.Mesh(new THREE.PlaneGeometry(1, 1), new THREE.ShaderMaterial({
    uniforms: { ...shared, uBeat: mat.uniforms.uBeat, uGlow: mat.uniforms.uGlow }, transparent: true, depthWrite: false, blending: THREE.AdditiveBlending,
    vertexShader: 'varying vec2 vUv; void main(){ vUv=uv*2.-1.; gl_Position=projectionMatrix*modelViewMatrix*vec4(position,1.); }',
    fragmentShader: 'varying vec2 vUv; uniform vec3 uMain; uniform float uBeat,uGlow; void main(){ float d=length(vUv); float a=pow(max(0.,1.-d),2.6)*(.34+uBeat*.42)*uGlow; gl_FragColor=vec4(uMain*a,1.); }',
  }));
  halo.scale.setScalar(6.2);
  halo.position.z = -0.6;
  const group = new THREE.Group();
  group.add(halo, mesh);
  return { group, mesh, halo, u: mat.uniforms };
}

const RINGS = 6, PADS = 16;
/** 6 x 16 arc-shaped pads in one draw call. Their state comes from a small texture. */
function makeRings(shared) {
  const box = new THREE.BoxGeometry(1, 1, 1, 10, 1, 1), geo = new THREE.InstancedBufferGeometry();
  geo.index = box.index; geo.attributes.position = box.attributes.position; geo.attributes.normal = box.attributes.normal; geo.attributes.uv = box.attributes.uv;
  const id = new Float32Array(RINGS * PADS * 2);
  for (let r = 0; r < RINGS; r++) for (let s = 0; s < PADS; s++) id.set([r, s], (r * PADS + s) * 2);
  geo.setAttribute('aId', new THREE.InstancedBufferAttribute(id, 2));
  geo.instanceCount = RINGS * PADS;
  const data = new Float32Array(RINGS * PADS * 4), tex = new THREE.DataTexture(data, PADS, RINGS, THREE.RGBAFormat, THREE.FloatType);
  const u = {
    ...shared, uState: { value: tex }, uR0: { value: Array(RINGS).fill(1) }, uR1: { value: Array(RINGS).fill(1.1) }, uThick: { value: Array(RINGS).fill(0.05) },
    uRot: { value: Array.from({ length: RINGS }, () => new THREE.Matrix4()) }, uFocus: { value: Array(RINGS).fill(0) }, uDim: { value: 1 }, uMelodic: { value: [0, 0, 0, 0, 1, 1] },
  };
  const mat = new THREE.ShaderMaterial({
    uniforms: u, transparent: true, side: THREE.DoubleSide,
    vertexShader: /* glsl */`
      attribute vec2 aId; uniform sampler2D uState; uniform float uR0[6],uR1[6],uThick[6],uFocus[6],uMelodic[6]; uniform mat4 uRot[6];
      varying vec4 vS; varying vec2 vUv; varying float vFace,vFocus,vMel,vBeat; varying vec3 vN,vV;
      void main(){ int r=int(aId.x+.5); vS=texture2D(uState,(aId.yx+.5)/vec2(16.,6.)); vUv=uv; vFace=step(.5,normal.z); vFocus=uFocus[r]; vMel=uMelodic[r];
        vBeat=1.-step(.5,mod(aId.y,4.));
        float gap=.055/ mix(uR0[r],uR1[r],.5), a=1.5707963-(aId.y+position.x*(1.-gap*2.5))*6.2831853/16.;
        float rad=mix(uR0[r],uR1[r],position.y+.5)+vS.y*.03; float z=position.z*uThick[r]+vS.y*.05;
        vec4 p=uRot[r]*vec4(cos(a)*rad,sin(a)*rad,z,1.); vec4 w=modelMatrix*p;
        vN=normalize(mat3(modelMatrix)*mat3(uRot[r])*vec3(normal.y*cos(a)+normal.x*sin(a),normal.y*sin(a)-normal.x*cos(a),normal.z)); vV=normalize(cameraPosition-w.xyz);
        gl_Position=projectionMatrix*viewMatrix*w; }`,
    fragmentShader: /* glsl */`
      uniform vec3 uMain,uLight,uSecond,uFar,uGround; uniform float uDim;
      varying vec4 vS; varying vec2 vUv; varying float vFace,vFocus,vMel,vBeat; varying vec3 vN,vV;
      void main(){ float on=vS.x, flash=vS.y, pitch=vS.z, sweep=vS.w;
        vec2 e=min(vUv,1.-vUv); float edge=1.-smoothstep(.0,.07,min(e.x*1.6,e.y));
        float ndv=abs(dot(normalize(vN),normalize(vV))), rim=pow(1.-ndv,2.);
        vec3 glass=mix(uGround*2.2+uFar*.55,uFar*1.7,vBeat*.5+vFocus*.18);
        vec3 lit=mix(uSecond,uMain,clamp(on*1.1,0.,1.));
        float fill=mix(1.,smoothstep(pitch+.03,pitch-.03,vUv.y),vMel*step(.5,vFace)*vFocus);
        float line=vMel*vFocus*step(.001,on)*(1.-smoothstep(.02,.06,abs(vUv.y-pitch)));
        vec3 c=glass+edge*mix(uSecond*.35,uMain*.6,vFocus)*(.5+.5*vFace);
        c=mix(c,lit*(.35+.75*on)*(.65+.35*vUv.y),step(.001,on)*mix(.22,.92,fill)*(.45+.55*vFace+rim*.4));
        c+=uLight*line*.9+uLight*flash*(.35+on*1.3)+uMain*sweep*.38+rim*uSecond*.22;
        gl_FragColor=vec4(c*uDim,mix(.86,1.,vFocus)*min(1.,uDim*1.5)); }`,
  });
  const mesh = new THREE.Mesh(geo, mat);
  mesh.frustumCulled = false;
  return { mesh, data, tex, u };
}

export function createStage(canvas, songs) {
  const renderer = new THREE.WebGLRenderer({ canvas, antialias: false, powerPreference: 'high-performance', alpha: false });
  const scene = new THREE.Scene(), camera = new THREE.PerspectiveCamera(55, 1, 0.1, 420);
  const col = () => ({ value: new THREE.Color() });
  const shared = { uTime: { value: 0 }, uGround: col(), uFar: col(), uMain: col(), uLight: col(), uSecond: col() };
  const target = Object.fromEntries(['ground', 'far', 'main', 'light', 'second'].map(k => [k, new THREE.Color()]));
  const heart = makeHeart(shared), rings = makeRings(shared), worlds = makeWorlds(shared, songs), ship = makeShip(shared);
  const hub = new THREE.Group();                            // heart and rings
  hub.add(heart.group, rings.mesh);
  scene.add(hub, worlds.group, ship.group);

  const composer = new EffectComposer(renderer, new THREE.WebGLRenderTarget(4, 4, { type: THREE.HalfFloatType, samples: 0 }));
  composer.addPass(new RenderPass(scene, camera));
  const bloom = new UnrealBloomPass(new THREE.Vector2(4, 4), 0.5, 0.5, 0.7);
  composer.addPass(bloom);
  bloom.renderToScreen = true;

  const st = {
    mode: 'dark', quality: 0, build: 0, fly: 0, light: 0, hold: 0, travel: 0, spin: 0, beat: 0, snare: 0, focus: 5, width: 1, height: 1, shake: 0, warp: 0, dive: 0, yaw: 0, tilt: 0,
    open: 0, bright: 1, low: 0, frames: 0, slow: 0,
  };
  const flash = new Float32Array(RINGS * PADS), qx = new THREE.Quaternion(), e3 = new THREE.Euler(), tmp = new V3();

  function resize() {
    const w = canvas.clientWidth || innerWidth, h = canvas.clientHeight || innerHeight, dpr = Math.min(devicePixelRatio || 1, [1.75, 1.25, 0.9][st.quality]);
    st.width = w; st.height = h;
    renderer.setPixelRatio(dpr); renderer.setSize(w, h, false);
    composer.setPixelRatio(dpr); composer.setSize(w, h);
    bloom.setSize(w * dpr / 2, h * dpr / 2);
    camera.aspect = w / h;
    camera.updateProjectionMatrix();
  }
  addEventListener('resize', resize);
  resize();

  function setSong(song, instant) {
    const c = song.colors, i = song.world;
    for (const k in target) target[k].set(c[k]).convertLinearToSRGB();
    if (instant) for (const k in target) shared['u' + k[0].toUpperCase() + k.slice(1)].value.copy(target[k]);
    worlds.select(i, instant);
  }

  // The shaders work with plain screen colours, so nothing converts them on the way out
  renderer.outputColorSpace = THREE.LinearSRGBColorSpace;

  function pads(patterns, bar, tracks, playStep) {
    const d = rings.data;
    tracks.forEach((t, r) => {
      for (let s = 0; s < PADS; s++) {
        const v = patterns[t][bar * PADS + s], o = (r * PADS + s) * 4;
        d[o] = v ? (typeof v === 'object' ? 0.95 : [0, 0.5, 0.8, 1, 1, 1][v]) : 0;
        d[o + 2] = v ? (typeof v === 'object' ? clamp(t === 'bass' ? (v.n - 20) / 21 : (v.n - 60) / 23, 0.04, 1) : 0.5) : 0;
        d[o + 3] = s === playStep ? 1 : d[o + 3] * 0.8;
      }
    });
  }
  const hit = (r, s, a = 1) => { flash[r * PADS + s] = a; };

  /** Radii of all rings while building: the chosen one is wide and outside, the rest wait inside. */
  const scale = () => Math.min(1, (st.width / st.height) / 0.4621) * 1;
  function buildRadii(r) {
    if (r === st.focus) return [1.42, 2.03, 0.13];
    const place = r < st.focus ? r : r - 1, w = 0.128;
    return [0.70 + place * w, 0.70 + place * w + w - 0.022, 0.05];
  }

  const size = Array.from({ length: RINGS }, () => [1, 1.05, 0.04]);
  function layout(dt) {
    const b = st.build;
    for (let r = 0; r < RINGS; r++) {
      const goal = buildRadii(r), free = [1.12 + r * 0.155, 1.12 + r * 0.155 + 0.085, 0.045];
      for (let k = 0; k < 3; k++) size[r][k] = ease(size[r][k], lerp(free[k], goal[k], b), 14, dt);
      rings.u.uR0.value[r] = size[r][0]; rings.u.uR1.value[r] = size[r][1]; rings.u.uThick.value[r] = size[r][2];
      rings.u.uFocus.value[r] = ease(rings.u.uFocus.value[r], r === st.focus ? b : 0, 12, dt);
      const loose = 1 - b, a = r * 1.047 + st.spin * (r % 2 ? -0.5 : 0.62);
      e3.set((0.95 + 0.42 * Math.sin(a)) * loose, 0.62 * Math.cos(a * 1.0) * loose, st.spin * (0.3 + 0.07 * r) * (r % 2 ? 1 : -1) * loose);
      rings.u.uRot.value[r].makeRotationFromQuaternion(qx.setFromEuler(e3));
    }
  }

  /** Which pad is at this point of the screen? Returns {ring, step, height} or "heart" or null. */
  const ray = new THREE.Raycaster(), plane = new THREE.Plane(new V3(0, 0, 1), 0);
  function polar(x, y) {
    ray.setFromCamera(new THREE.Vector2(x / st.width * 2 - 1, 1 - y / st.height * 2), camera);
    if (!ray.ray.intersectPlane(plane, tmp)) return null;
    hub.worldToLocal(tmp);
    const r = Math.hypot(tmp.x, tmp.y), [a, b] = size[st.focus];
    return { r, height: clamp((r - a) / (b - a), 0, 1), step: Math.floor((((Math.PI / 2 - Math.atan2(tmp.y, tmp.x)) / (2 * Math.PI)) % 1 + 1) % 1 * PADS + 0.5) % PADS };
  }
  function pick(x, y) {
    const at = polar(x, y);
    if (!at || at.r > 2.35) return null;
    if (at.r < 0.66) return 'heart';
    const { r, step } = at;
    for (let k = 0; k < RINGS; k++) { const [a, b] = size[k]; if (r >= a - (k === st.focus ? 0.05 : 0.012) && r <= b + (k === st.focus ? 0.32 : 0.012)) return { ring: k, step, height: clamp((r - a) / (b - a), 0, 1) }; }
    return null;
  }

  function frame(dt, view) {
    dt = Math.min(dt, 0.1);
    shared.uTime.value += dt;
    const m = st.mode, flying = m === 'fly';
    st.build = ease(st.build, m === 'build' ? 1 : 0, 6, dt);
    st.fly = ease(st.fly, flying ? 1 : 0, flying ? 5 : 9, dt);
    st.light = ease(st.light, m === 'dark' ? 0 : 1, 1.6, dt);
    st.beat *= Math.exp(-7.5 * dt); st.snare *= Math.exp(-8 * dt); st.shake *= Math.exp(-6 * dt);
    st.warp = ease(st.warp, view?.warp ?? 0, 2.6, dt);
    st.spin += dt * (0.22 + st.beat * 1.1 + st.hold * 2.4);
    const speed = flying ? 0 : 7 + st.beat * 9;
    st.travel = flying ? view.base + view.travel : st.travel + dt * speed;
    for (const k in target) shared['u' + k[0].toUpperCase() + k.slice(1)].value.lerp(target[k], 1 - Math.exp(-5 * dt));

    for (let i = 0; i < flash.length; i++) { flash[i] *= Math.exp(-9 * dt); rings.data[i * 4 + 1] = flash[i]; }
    if (st.hold > 0 || m === 'dark') for (let i = 0; i < flash.length; i++) { const on = (i % PADS) / PADS + Math.floor(i / PADS) * 0.0 < st.hold ? 1 : 0; rings.data[i * 4] = on * 0.85; rings.data[i * 4 + 1] = Math.max(rings.data[i * 4 + 1], on * 0.12); rings.data[i * 4 + 3] = 0; }
    rings.tex.needsUpdate = true;
    layout(dt);
    rings.u.uDim.value = lerp(0.05 + st.hold * 0.95, 1, st.light) * (1 - st.fly);

    heart.u.uBeat.value = st.beat;
    heart.u.uGlow.value = lerp(0.18 + st.beat * 1.0 + st.hold * 1.3, 1, st.light) * lerp(1, 0.9, st.build);
    const s = scale(), up = lerp(0.62, 0.36, st.build);
    hub.position.set(0, up, 0);
    hub.scale.setScalar(s * (1 + st.dive * 5));
    hub.visible = st.fly < 0.97 && !(flying && st.dive > 0.98);
    heart.group.scale.setScalar(lerp(0.78, 0.45, st.build));
    heart.mesh.rotation.set(Math.sin(shared.uTime.value * 0.5) * 0.08 + st.tilt * 0.4, Math.sin(shared.uTime.value * 0.35) * 0.45 * (1 - st.build * 0.5) + st.yaw, 0);
    heart.halo.quaternion.copy(camera.quaternion);

    worlds.frame(dt, { ...st, travel: st.travel, energy: view?.energy ?? 0.4 }, camera);
    ship.frame(dt, st, view, camera);

    // Camera
    const fx = flying ? view.x * 0.66 : 0, fy = flying ? view.y * 0.6 + 1.75 : 0;
    camera.position.set(lerp(st.yaw * 0.6, fx, st.fly), lerp(0, fy, st.fly), lerp(9, 5.7, st.fly));
    if (st.shake > 0.01 && !st.calm) camera.position.add(tmp.set(Math.sin(shared.uTime.value * 71), Math.cos(shared.uTime.value * 83), 0).multiplyScalar(st.shake * 0.16));
    camera.lookAt(lerp(0, flying ? view.x * 0.8 : 0, st.fly), lerp(0, flying ? view.y * 0.62 - 0.55 : 0, st.fly), lerp(0, -10, st.fly));
    if (flying) camera.rotateZ(-view.vx * 0.012);
    const fov = lerp(55, 64 + st.warp * 22, st.fly);
    if (Math.abs(fov - camera.fov) > 0.01) { camera.fov = fov; camera.updateProjectionMatrix(); }

    if (st.quality < 2) composer.render(dt); else renderer.render(scene, camera);

    // Too slow for this phone? Then draw fewer pixels, and as the last step no glow.
    st.frames++;
    st.slow = ease(st.slow, dt, 1.5, dt);
    if (st.frames > 90 && st.slow > 1 / 34 && st.quality < 2 && !st.fixed) { st.quality++; st.frames = 0; st.slow = 0.016; resize(); }
  }

  setSong(songs[0], true);
  return { st, frame, setSong, pads, hit, pick, polar, ship, worlds, resize, renderer, camera };
}
