// The flight: an eagle with two heads whose feathers open when the drop comes, the string it follows
// (the melody), the crystals on it (the notes) and the pillars beside it.
import * as THREE from 'three';
import { ConvexGeometry } from 'three/examples/jsm/geometries/ConvexGeometry.js';

const V3 = THREE.Vector3, ease = (a, b, r, dt) => a + (b - a) * (1 - Math.exp(-r * dt));
const convex = pts => new ConvexGeometry(pts.map(p => new V3(...p)));
const mirror = pts => pts.map(([x, y, z]) => [-x, y, z]);

export function makeShip(shared) {
  const group = new THREE.Group(), uOpen = { value: 0 }, uBeat = { value: 0 }, uHurt = { value: 0 }, uFade = { value: 0 };
  const metal = (tone, glow = 0) => new THREE.ShaderMaterial({
    uniforms: { ...shared, uBeat, uHurt, uTone: { value: tone }, uGlow: { value: glow } },
    vertexShader: 'varying vec3 vN,vV,vP; void main(){ vP=position; vec4 w=modelMatrix*vec4(position,1.); vN=normalize(mat3(modelMatrix)*normal); vV=normalize(cameraPosition-w.xyz); gl_Position=projectionMatrix*viewMatrix*w; }',
    fragmentShader: /* glsl */`varying vec3 vN,vV,vP; uniform vec3 uMain,uLight,uSecond,uFar,uGround; uniform float uTone,uGlow,uBeat,uHurt,uTime;
      void main(){ vec3 n=normalize(vN), v=normalize(vV), r=reflect(-v,n); float rim=pow(1.-max(dot(n,v),0.),2.2);
        float key=max(dot(n,normalize(vec3(-.35,.8,.45))),0.), strip=smoothstep(.16,.0,abs(r.y-.45)), low=smoothstep(.25,.0,abs(r.y+.25));
        vec3 base=mix(vec3(.055,.06,.075),uMain*.55,uTone); vec3 c=base*(.35+key*1.15)+mix(vec3(.55),uLight,.55)*strip*(.22+.16*uTone)+uMain*low*.10+uMain*rim*mix(.42,.22,uTone);
        c+=uMain*uGlow*(1.+uBeat); c=mix(c,vec3(1.,.12,.08),uHurt*.7); gl_FragColor=vec4(c,1.); }`,
  });
  const dark = metal(0), gold = metal(1), ship = new THREE.Group(), add = (geo, m, to = ship) => { const o = new THREE.Mesh(geo, m); to.add(o); return o; };

  // Body, seen mostly from behind and above; the nose points to -z
  add(convex([[0, 0.05, -1.05], [0.17, 0, -0.35], [-0.17, 0, -0.35], [0.2, 0.02, 0.45], [-0.2, 0.02, 0.45], [0, 0.23, -0.1], [0, 0.2, 0.5], [0, -0.14, -0.1], [0.1, -0.1, 0.55], [-0.1, -0.1, 0.55]]), dark);
  add(convex([[0, 0.17, -0.52], [0.07, 0.19, -0.18], [-0.07, 0.19, -0.18], [0, 0.29, -0.14], [0, 0.25, 0.26], [0.05, 0.2, 0.2], [-0.05, 0.2, 0.2]]), gold);
  for (const side of [1, -1]) {
    const s = pts => convex(side === 1 ? pts : mirror(pts));
    // Neck and head with beak, turned outwards
    add(s([[0.05, 0.09, -0.62], [0.12, -0.02, -0.5], [0.02, -0.02, -0.72], [0.23, 0.10, -1.22], [0.31, 0.06, -1.14], [0.24, 0, -1.2], [0.28, 0.12, -1.05]]), dark);
    add(s([[0.21, 0.12, -1.2], [0.21, 0, -1.2], [0.33, 0.13, -1.16], [0.31, 0, -1.14], [0.27, 0.15, -1.36], [0.31, 0.03, -1.4], [0.5, 0.03, -1.5]]), gold);
    // Engines
    const pipe = new THREE.CylinderGeometry(0.075, 0.1, 0.52, 7).rotateX(Math.PI / 2);
    const e = add(pipe, dark); e.position.set(side * 0.24, 0.02, 0.34);
    const lip = add(new THREE.TorusGeometry(0.098, 0.018, 5, 14), gold); lip.position.set(side * 0.24, 0.02, 0.6);
    // Tail feathers
    for (const k of [0.4, 1.2]) { const t = add(convex([[0, 0, 0], [0.045, 0.008, 0.14], [-0.045, 0.008, 0.14], [0, -0.012, 0.2], [0.012, 0, 0.5 - k * 0.09]]), k < 1 ? gold : dark); t.position.set(side * 0.05, 0.05, 0.4); t.rotation.set(-0.12, side * k * 0.42, 0); }
  }

  // Wings: two rows of feathers on each side
  const feathers = [];
  const blade = l => convex([[0, 0, -0.07], [0, 0.028, 0.03], [0, 0, 0.13], [0, -0.02, 0.03], [l * 0.72, 0.012, -0.05], [l * 0.7, -0.01, 0.10], [l, 0, 0.12], [l * 0.92, 0.008, -0.01]]);
  const blades = [0.92, 1.02, 0.98, 0.86, 0.68].map(blade);
  for (const side of [1, -1]) for (const row of [1, -1]) blades.forEach((g, i) => {
    const f = new THREE.Group();
    f.add(new THREE.Mesh(g, i % 2 === (row > 0 ? 0 : 1) ? dark : gold));
    const tip = new THREE.Mesh(new THREE.SphereGeometry(0.022, 6, 5), metal(1, 0.7));
    tip.position.set([0.92, 1.02, 0.98, 0.86, 0.68][i], 0, 0.11);
    f.add(tip);
    f.position.set(side * 0.15, row * 0.03, -0.24 + i * 0.13);
    f.scale.x = side;
    ship.add(f);
    feathers.push({ f, i, side, row });
  });

  // Flames
  const flame = new THREE.ShaderMaterial({
    uniforms: { ...shared, uOpen, uBeat }, transparent: true, depthWrite: false, blending: THREE.AdditiveBlending, side: THREE.DoubleSide,
    vertexShader: 'varying vec2 vUv; void main(){ vUv=uv; gl_Position=projectionMatrix*modelViewMatrix*vec4(position,1.); }',
    fragmentShader: 'varying vec2 vUv; uniform vec3 uMain,uLight; uniform float uOpen,uBeat,uTime; void main(){ float d=length(vUv*2.-1.); float a=pow(max(0.,1.-d),1.8); vec3 c=mix(uMain,uLight,pow(a,2.)); gl_FragColor=vec4(c*a*(.55+uOpen*.35+uBeat*.3)*(.9+.1*sin(uTime*90.)),1.); }',
  });
  const jets = [1, -1].map(side => { const m = add(new THREE.PlaneGeometry(0.42, 0.42), flame); m.position.set(side * 0.24, 0.02, 0.66); return m; });
  ship.scale.setScalar(1.28);
  group.add(ship);

  // The string, and the two trails behind the engines
  const S = 150, ribbon = (n, frag) => {
    const g = new THREE.BufferGeometry(), idx = [];
    g.setAttribute('position', new THREE.BufferAttribute(new Float32Array(n * 6), 3).setUsage(THREE.DynamicDrawUsage));
    g.setAttribute('aT', new THREE.BufferAttribute(Float32Array.from({ length: n * 4 }, (_, i) => (i % 2 ? (Math.floor(i / 2) % 2) * 2 - 1 : Math.floor(i / 4) / (n - 1))), 2));
    for (let i = 0; i < n - 1; i++) { const a = i * 2; idx.push(a, a + 1, a + 2, a + 1, a + 3, a + 2); }
    g.setIndex(idx);
    const m = new THREE.Mesh(g, new THREE.ShaderMaterial({
      uniforms: { ...shared, uBeat, uOpen, uFade }, transparent: true, depthWrite: false, blending: THREE.AdditiveBlending, side: THREE.DoubleSide,
      vertexShader: 'attribute vec2 aT; varying vec2 vT; void main(){ vT=aT; gl_Position=projectionMatrix*viewMatrix*vec4(position,1.); }',
      fragmentShader: `varying vec2 vT; uniform vec3 uMain,uLight,uSecond; uniform float uBeat,uOpen,uFade; void main(){ ${frag} }`,
    }));
    m.frustumCulled = false;
    group.add(m);
    return { m, p: g.attributes.position };
  };
  const string = ribbon(S, 'float e=1.-abs(vT.y); vec3 c=mix(uMain,uLight,pow(e,3.)); gl_FragColor=vec4(c*pow(e,1.4)*(1.-vT.x)*(1.1+uBeat*.6)*smoothstep(.0,.05,vT.x)*uFade,1.);');

  // Crystals
  const gem = new THREE.CylinderGeometry(0.16, 0.16, 0.42, 6, 1).toNonIndexed(), pos = [], q = gem.attributes.position;
  for (let i = 0; i < q.count; i += 3) pos.push([0, 1, 2].map(k => new V3().fromBufferAttribute(q, i + k)));
  const tri = [];
  for (const t of pos) if (Math.abs(t[0].y + t[1].y + t[2].y) < 0.6) tri.push(...t); else tri.push(...t.map(v => (Math.hypot(v.x, v.z) < 0.01 ? new V3(0, Math.sign(v.y) * 0.46, 0) : v)));
  const crystal = new THREE.BufferGeometry().setFromPoints(tri);
  crystal.computeVertexNormals();
  const G = 64, gems = new THREE.InstancedMesh(crystal, new THREE.ShaderMaterial({
    uniforms: { ...shared, uBeat, uFade }, transparent: true,
    vertexShader: 'attribute vec2 aG; varying vec2 vG; varying vec3 vN,vV; varying float vD; void main(){ vG=aG; vec4 w=instanceMatrix*vec4(position,1.); vN=normalize(mat3(instanceMatrix)*normal); vV=normalize(cameraPosition-w.xyz); vD=-w.z; gl_Position=projectionMatrix*viewMatrix*w; }',
    fragmentShader: `varying vec2 vG; varying vec3 vN,vV; varying float vD; uniform vec3 uMain,uLight,uSecond,uFar; uniform float uBeat,uFade;
      void main(){ vec3 n=normalize(vN),v=normalize(vV),r=reflect(-v,n); float f=pow(1.-max(dot(n,v),0.),1.6); vec3 k=mix(uMain,uSecond,vG.y);
        vec3 c=k*.55+uLight*smoothstep(.25,.0,abs(r.y-.35))*.75+k*f*1.0+uLight*max(0.,dot(n,normalize(vec3(-.3,.7,.5))))*.28; c*=.85+uBeat*.35; c=mix(uFar*.8,c,vG.x);
        gl_FragColor=vec4(c,uFade*smoothstep(82.,60.,vD)*mix(.35,1.,vG.x)); }`,
  }), G);
  const gInfo = new THREE.InstancedBufferAttribute(new Float32Array(G * 2), 2);
  crystal.setAttribute('aG', gInfo);
  gems.frustumCulled = false;
  group.add(gems);

  // Pillars to fly around
  const W = 24, posts = new THREE.InstancedMesh(new THREE.BoxGeometry(0.42, 12, 0.42), new THREE.ShaderMaterial({
    uniforms: { ...shared, uBeat, uFade }, transparent: true,
    vertexShader: 'varying vec3 vL,vN; varying float vD; void main(){ vL=position; vN=normal; vec4 w=instanceMatrix*vec4(position,1.); vD=-w.z; gl_Position=projectionMatrix*viewMatrix*w; }',
    fragmentShader: 'varying vec3 vL,vN; varying float vD; uniform vec3 uGround,uFar; uniform float uTime,uBeat,uFade; void main(){ float s=abs(vN.x)>.5?vL.z:vL.x; float e=smoothstep(.15,.21,abs(s)), b=step(.5,fract(vL.y*.8+uTime*.6+s*1.4)); vec3 red=vec3(1.,.13,.10); vec3 c=uGround+uFar*.4+red*(e*1.15+b*.30*(.8+uBeat)); gl_FragColor=vec4(c,uFade*smoothstep(82.,60.,vD)); }',
  }), W);
  posts.frustumCulled = false;
  group.add(posts);

  // What a hit crystal leaves behind: a ring and splinters
  const B = 160, bits = new THREE.InstancedMesh(new THREE.TetrahedronGeometry(0.055), new THREE.ShaderMaterial({
    uniforms: { ...shared }, transparent: true, blending: THREE.AdditiveBlending, depthWrite: false,
    vertexShader: 'varying float vA; attribute float aA; void main(){ vA=aA; gl_Position=projectionMatrix*viewMatrix*instanceMatrix*vec4(position,1.); }',
    fragmentShader: 'varying float vA; uniform vec3 uMain,uLight; void main(){ gl_FragColor=vec4(mix(uMain,uLight,vA)*vA*1.6,1.); }',
  }), B);
  const bA = new THREE.InstancedBufferAttribute(new Float32Array(B), 1), bit = Array.from({ length: B }, () => ({ life: 0, p: new V3(), v: new V3(), r: 0 }));
  bits.geometry.setAttribute('aA', bA);
  bits.frustumCulled = false;
  group.add(bits);
  const rings = Array.from({ length: 5 }, () => {
    const m = new THREE.Mesh(new THREE.RingGeometry(0.965, 1, 48), new THREE.ShaderMaterial({
      uniforms: { ...shared, uA: { value: 0 } }, transparent: true, blending: THREE.AdditiveBlending, depthWrite: false, side: THREE.DoubleSide,
      vertexShader: 'void main(){ gl_Position=projectionMatrix*modelViewMatrix*vec4(position,1.); }', fragmentShader: 'uniform vec3 uLight,uMain; uniform float uA; void main(){ gl_FragColor=vec4(mix(uMain,uLight,uA)*uA,1.); }',
    }));
    m.visible = false; m.life = 0; group.add(m);
    return m;
  });
  let nextBit = 0, nextRing = 0;
  function burst(x, y, z, strong) {
    for (let i = 0; i < (strong ? 16 : 9); i++) {
      const b = bit[nextBit = (nextBit + 1) % B], a = Math.random() * 6.283, s = 2 + Math.random() * 4;
      b.life = 1; b.p.set(x, y, z); b.v.set(Math.cos(a) * s, Math.sin(a) * s, 3 + Math.random() * 7); b.r = Math.random() * 6;
    }
    const r = rings[nextRing = (nextRing + 1) % rings.length];
    r.life = 1; r.visible = true; r.position.set(x, y, z); r.big = strong ? 2.6 : 1.5;
  }

  const m4 = new THREE.Matrix4(), quat = new THREE.Quaternion(), eul = new THREE.Euler(), one = new V3(), at = new V3(), hidden = new THREE.Matrix4().makeScale(0, 0, 0);
  let pluck = 0, hurt = 0;
  function frame(dt, st, view, camera) {
    group.visible = st.fly > 0.02 && !!view?.path;
    if (!group.visible) return;
    const t = shared.uTime.value;
    uBeat.value = st.beat; uFade.value = st.fly;
    st.open = ease(st.open, view.open, view.open > st.open ? 7 : 3, dt);
    uOpen.value = st.open;
    hurt = Math.max(0, hurt - dt * 2.2); uHurt.value = hurt * (0.5 + 0.5 * Math.sin(t * 45));
    pluck *= Math.exp(-5 * dt);

    ship.position.set(view.x, view.y + Math.sin(t * 2.1) * 0.03, 0.4 - st.warp * 0.5 + (1 - st.fly) * 5);
    ship.rotation.set(view.vy * 0.05 - 0.20, -view.vx * 0.05, -view.vx * 0.13);
    const o = st.open;
    for (const { f, i, side, row } of feathers) {
      const sweep = (0.86 + i * 0.13) * (1 - o) + (-0.16 + i * 0.155) * o, lift = row * (0.05 + 0.30 * o) + 0.05 + Math.sin(t * 5 - i * 0.5) * 0.02 * (1 + o) + st.beat * 0.05 * row * o;
      f.rotation.set(0.10 + 0.22 * o, -side * sweep, side * lift, 'YZX');
      f.scale.set(side * (0.62 + 0.42 * o), 1, 1);
    }
    jets.forEach(j => { j.scale.setScalar(0.85 + o * 0.55 + st.beat * 0.25); });

    // String
    const at2 = z => view.path((view.travel - z) / view.speed);
    for (let i = 0; i < S; i++) {
      const k = i / (S - 1), z = 1 - 78 * k * k - 6 * k, p = at2(z), w = 0.05 + 0.05 * k, wob = pluck * Math.sin(i * 0.9 + t * 60) * 0.10 * Math.sin(Math.min(1, k * 4) * Math.PI);
      string.p.setXYZ(i * 2, p.x - w, p.y + wob, z); string.p.setXYZ(i * 2 + 1, p.x + w, p.y + wob, z);
    }
    string.p.needsUpdate = true;

    // Notes and pillars
    let g = 0;
    for (let i = view.first; i < view.notes.length && g < G; i++) {
      const n = view.notes[i], z = view.travel - n.t * view.speed;
      if (z < -84) break;
      if (n.state === 1 || z > 7) continue;
      const s = (n.long ? 1.35 : 1.1) * (n.state === 2 ? 0.7 : 1);
      quat.setFromEuler(eul.set(0.25, t * 1.6 + i, 0.25));
      m4.compose(at.set(n.x, n.y, z), quat, one.set(s, s, s));
      gems.setMatrixAt(g, m4); gInfo.setXY(g, n.state === 2 ? 0 : 1, n.long ? 1 : 0); g++;
    }
    for (let i = g; i < G; i++) gems.setMatrixAt(i, hidden);
    gems.instanceMatrix.needsUpdate = true; gInfo.needsUpdate = true;
    let w = 0;
    for (const p of view.pillars) {
      const z = view.travel - p.t * view.speed;
      if (z > 8 || z < -84 || w >= W) continue;
      m4.compose(at.set(p.x, 0.4, z), quat.setFromEuler(eul.set(0, 0.4, p.lean)), one.set(1, 1, 1));
      posts.setMatrixAt(w++, m4);
    }
    for (let i = w; i < W; i++) posts.setMatrixAt(i, hidden);
    posts.instanceMatrix.needsUpdate = true;

    bit.forEach((b, i) => {
      if (b.life > 0) { b.life -= dt * 1.9; b.p.addScaledVector(b.v, dt); b.v.y -= 5 * dt; }
      const l = Math.max(0, b.life);
      m4.compose(b.p, quat.setFromEuler(eul.set(b.r + t * 9, b.r, t * 7)), one.setScalar(l)); bits.setMatrixAt(i, m4); bA.setX(i, l);
    });
    bits.instanceMatrix.needsUpdate = true; bA.needsUpdate = true;
    for (const r of rings) if (r.visible) { r.life -= dt * 2.6; r.visible = r.life > 0; r.scale.setScalar(0.25 + (1 - r.life) * r.big); r.position.z += dt * 6; r.quaternion.copy(camera.quaternion); r.material.uniforms.uA.value = Math.max(0, r.life) * 0.8; }
  }
  return { group, frame, burst, pluck: () => { pluck = 1; }, hurt: () => { hurt = 1; } };
}
