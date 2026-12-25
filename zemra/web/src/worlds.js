// Six landscapes made from the same few parts. "weight" says how much of each world is there, so
// that changing the song makes one landscape grow out of the other.
import * as THREE from 'three';

const NOISE = /* glsl */`
float h1(float n){ return fract(sin(n*127.1)*43758.5453); }
float h2(vec2 p){ return fract(sin(dot(p,vec2(127.1,311.7)))*43758.5453); }
float n2(vec2 x){ vec2 i=floor(x), f=fract(x); f=f*f*(3.-2.*f);
  return mix(mix(h2(i),h2(i+vec2(1,0)),f.x),mix(h2(i+vec2(0,1)),h2(i+vec2(1,1)),f.x),f.y); }
float fbm(vec2 p){ return n2(p)*.55+n2(p*2.1+7.)*.28+n2(p*4.3+3.)*.17; }`;
const COMMON = /* glsl */`uniform vec3 uGround,uFar,uMain,uLight,uSecond; uniform float uTime,uTravel,uBeat,uSnare,uEnergy,uBolt,uLit,uW[6];`;
// Order of the worlds: 0 Monopol, 1 Gazi, 2 Flakë, 3 Keq Fare, 4 U Bo Nami, 5 Zemra

const FLOOR = -3.4, DEPTH = 190;

export function makeWorlds(shared, songs) {
  const group = new THREE.Group(), weight = songs.map((_, i) => (i ? 0 : 1)), goal = [...weight];
  const u = { ...shared, uTravel: { value: 0 }, uBeat: { value: 0 }, uSnare: { value: 0 }, uEnergy: { value: 0.4 }, uBolt: { value: 0 }, uLit: { value: 0 }, uW: { value: weight } };
  const mat = (vertexShader, fragmentShader, more = {}) => new THREE.ShaderMaterial({ uniforms: u, vertexShader: COMMON + NOISE + vertexShader, fragmentShader: COMMON + NOISE + fragmentShader, ...more });
  const add = (geo, m, order = 0) => { const o = new THREE.Mesh(geo, m); o.frustumCulled = false; o.renderOrder = order; group.add(o); return o; };

  // Sky
  const sky = add(new THREE.SphereGeometry(300, 32, 20), mat(/* glsl */`
    varying vec3 vD; void main(){ vD=position; vec4 p=projectionMatrix*mat4(mat3(viewMatrix))*vec4(position,1.); gl_Position=p.xyww; }`, /* glsl */`
    varying vec3 vD;
    void main(){ vec3 d=normalize(vD); float up=d.y, hor=exp(-abs(up+.02)*7.);
      vec3 c=mix(uFar*.55,uGround,smoothstep(.0,.55,up));
      c+=uFar*hor*(1.1+uEnergy*.5);
      c+=mix(uMain,uSecond,uW[0])*hor*hor*.20*(1.+uBeat*.8)*(uW[0]*.9+uW[1]+uW[2]*1.8+uW[4]*.5);
      // Sun (Zemra) and a golden disc behind the towers (Monopol)
      vec2 q=vec2(d.x,up)/max(.2,-d.z); float front=step(0.,-d.z);
      float sun=length(q-vec2(.0,.115)), moon=length(q-vec2(-.145,.315));
      float disc=smoothstep(.215,.205,sun), cut=smoothstep(.0,.012,abs(fract(q.y*22.-uTravel*.02)-.5)-.12-.34*smoothstep(-.1,.32,q.y));
      c+=front*uW[5]*(mix(uSecond,uMain,smoothstep(.3,-.05,q.y))*disc*mix(.30,1.,cut)*(.50+uBeat*.10)+uMain*exp(-sun*4.6)*.20);
      c+=front*uW[0]*(uLight*smoothstep(.085,.080,moon)*.40*(.55+.45*n2(q*24.))+uMain*exp(-moon*8.)*.15);
      // Clouds, smoke, storm
      float cl=fbm(vec2(atan(d.x,-d.z)*3.,up*7.)+vec2(uTime*.012,0.));
      c+=uFar*smoothstep(.42,.85,cl)*(uW[3]*1.1+uW[2]*.9+uW[5]*.5)*smoothstep(-.05,.25,up);
      c+=uLight*uBolt*uW[3]*(.12+smoothstep(.45,.8,cl)*.8)*smoothstep(-.1,.3,up);
      c+=uSecond*hor*.34*uW[3];
      // Stars
      vec2 sp=vec2(atan(d.x,-d.z),asin(up))*38.; vec2 id=floor(sp); float s=h2(id); vec2 o=fract(sp)-.5-(vec2(h2(id+3.),h2(id+9.))-.5)*.7;
      c+=uLight*step(.86,s)*smoothstep(.09,.0,length(o))*(.35+.65*abs(sin(uTime*(.6+s)+s*50.)))*smoothstep(.02,.3,up)*(uW[4]+uW[5]*.7+uW[0]*.5+uW[1]*.4);
      gl_FragColor=vec4(c*uLit,1.); }`, { side: THREE.BackSide, depthWrite: false, depthTest: false }), -10);

  // Ground
  const plane = new THREE.PlaneGeometry(260, 240, 1, 1);
  plane.rotateX(-Math.PI / 2);
  add(plane, mat(/* glsl */`
    varying vec3 vP; void main(){ vec4 w=modelMatrix*vec4(position,1.); w.y=${FLOOR.toFixed(1)}; w.z-=100.; vP=w.xyz; gl_Position=projectionMatrix*viewMatrix*w; }`, /* glsl */`
    varying vec3 vP;
    float line(float x,float w){ float f=abs(fract(x-.5)-.5), a=fwidth(x); return smoothstep(w+a,w-a*.0,f)*clamp(w*1.6/max(a,.0001),0.,1.); }
    void main(){ vec2 g=vec2(vP.x,vP.z-uTravel); float dist=-vP.z+9., fade=exp(-dist*.016); vec3 c=uGround*.9;
      float near=exp(-dist*.03);
      // Monopol: polished stone with inlaid gold; Nami: neon grid
      float grid=max(line(g.x/4.,.012),line(g.y/8.,.008));
      c+=uW[0]*(uMain*grid*.75+uMain*.13*near*smoothstep(9.,.0,abs(vP.x))+uFar*.8*n2(g*vec2(.7,.12)));
      float net=max(line(g.x/2.4,.022),line(g.y/4.8,.014));
      c+=uW[4]*(mix(uSecond,uMain,.5+.5*sin(g.y*.05+uTime))*net*(.55+uBeat*.8));
      // Gazi: wet motorway
      float road=smoothstep(7.4,7.2,abs(vP.x)), dash=line((vP.x+2.4)/4.8,.02)*step(.45,fract(g.y/9.))*step(abs(vP.x),6.);
      float edge=smoothstep(.09,.05,abs(abs(vP.x)-7.));
      float wet=n2(vec2(g.x*2.2,g.y*.10));
      c+=uW[1]*(uFar*.35*road+uLight*dash*.8+uMain*edge*1.1+uMain*road*wet*wet*.30*near+uSecond*exp(-pow(vP.x-4.8,2.)*1.4)*wet*.28+uLight*exp(-pow(vP.x+4.8,2.)*1.4)*wet*.22);
      // Flakë: cracks of lava
      vec2 l=g*.34; float w=fbm(l+vec2(uTime*.03,0.)), crack=1.-smoothstep(.0,.075,abs(w-.5)); float hot=pow(crack,2.);
      c+=uW[2]*(uFar*.5*w+mix(uMain,uLight,hot*.5)*hot*(1.+uBeat*1.1)+uSecond*crack*.28);
      // Keq Fare: concrete under water, rings of rain
      vec2 cell=floor(g*.9), f=fract(g*.9)-.5; float ph=fract(uTime*1.3+h2(cell)*9.), ring=smoothstep(.05,.0,abs(length(f)-ph*.45))*(1.-ph)*step(.45,h2(cell+4.));
      c+=uW[3]*(uFar*.75*n2(g*vec2(.35,.09))+uSecond*.45*ring*near*2.+uMain*.35*line(g.y/14.,.006)+uLight*uBolt*.22);
      // Zemra: water in the morning, with a path of light
      float wave=n2(vec2(g.x*.55+uTime*.4,g.y*.75)), path=exp(-pow(vP.x/(1.6+dist*.055),2.));
      c+=uW[5]*(uFar*.45*wave+mix(uMain,uSecond,.5)*path*smoothstep(.46,.86,wave)*(.75+uBeat*.3)+uMain*.10*path);
      vec3 sky=uFar*.95+mix(uMain,uSecond,uW[0])*.16*(uW[0]*.7+uW[1]+uW[2]*1.8+uW[4]*.5+uW[5]*1.4);
      gl_FragColor=vec4(mix(sky,c,fade)*uLit,1.); }`), -5);

  // Blocks on both sides: towers, lamp posts, basalt, concrete
  const N = 230, box = new THREE.BoxGeometry(1, 1, 1), blocks = new THREE.InstancedBufferGeometry();
  box.translate(0, 0.5, 0);
  blocks.index = box.index; Object.assign(blocks.attributes, box.attributes);
  const seed = new Float32Array(N * 4);
  for (let i = 0; i < N; i++) seed.set([(i * 0.754877) % 1, (i * 0.569841) % 1, (i * 0.381966) % 1, i % 2 ? 1 : -1], i * 4);
  blocks.setAttribute('aS', new THREE.InstancedBufferAttribute(seed, 4));
  blocks.instanceCount = N;
  add(blocks, mat(/* glsl */`
    attribute vec4 aS; varying vec3 vL,vN,vW; varying vec2 vS; varying float vH,vPost;
    void main(){ float z=mod(aS.x*${DEPTH}.+uTravel,${DEPTH}.); float a=aS.y,b=aS.z,side=aS.w;
      // height, width, distance from the middle, for every world
      float ht=5.+26.*b*b*b+6.*a, wt=2.2+2.4*b, xt=9.+a*34.;
      float post=step(.80,b), hg=post*7.5, wg=.14, xg=7.9+a*.2, zg=floor(aS.x*24.)*${(DEPTH / 24).toFixed(4)};
      float hf=(1.-smoothstep(.0,.8,b))*9.+1.2, wf=1.5+2.2*a, xf=6.8+a*24.;
      float hk=3.5+13.*step(.45,b)*b, wk=3.4+4.5*b, xk=9.5+a*26.;
      float s0=uW[0],s1=uW[1],s2=uW[2],s3=uW[3], sum=max(.0001,s0+s1+s2+s3);
      float h=ht*s0+hg*s1+hf*s2+hk*s3, w=(wt*s0+wg*s1+wf*s2+wk*s3)/sum, x=(xt*s0+xg*s1+xf*s2+xk*s3)/sum;
      z=mix(z,mod(zg+uTravel,${DEPTH}.),step(.5,s1));
      float beat=(1.+uBeat*.05*s0*step(.5,b));
      vec3 p=position*vec3(w,h*beat,w); float lean=s2*(a-.5)*.5; p.x+=lean*p.y; p.x+=side*x+side*w*.5;
      // the arm of a lamp post
      p.x-=side*s1*post*step(.5,position.y)*step(position.x*side,0.)*1.7*step(.5,s1);
      p.y=mix(p.y,p.y+(position.y-1.)*0.,s1);
      p+=vec3(0.,${FLOOR.toFixed(1)},z-${DEPTH - 14}.);
      vL=position; vN=normal; vS=vec2(a,b); vH=h; vW=p; vPost=post; gl_Position=projectionMatrix*viewMatrix*vec4(p,1.); }`, /* glsl */`
    varying vec3 vL,vN,vW; varying vec2 vS; varying float vH,vPost;
    void main(){ float dist=length(vW-cameraPosition), fog=exp(-dist*.0135); vec3 c=uGround*1.15+uFar*(.25+.35*abs(vN.x));
      float across=abs(vN.x)>.5?vL.z:vL.x, y=vL.y*vH, side=1.-step(.5,abs(vN.y));
      vec2 wn=vec2(floor((across+.5)*(5.+floor(vS.y*4.))),floor(y*1.7)); vec2 wf=vec2(fract((across+.5)*(5.+floor(vS.y*4.))),fract(y*1.7));
      float r=h2(wn+vS*71.), on=step(.60,r)*side; float pane=step(.18,wf.x)*step(wf.x,.82)*step(.22,wf.y)*step(wf.y,.78);
      float eq=step(vL.y,.25+.75*fract(vS.x*7.)*(.35+uBeat*.9));
      float edge=smoothstep(.47,.5,max(abs(across),step(.5,abs(vN.y))*.5));
      c+=uW[0]*(mix(uMain,uLight,r*r)*on*pane*(.28+.55*fract(r*13.)+eq*uBeat*.6)*smoothstep(130.,30.,dist)*1.1+uMain*edge*side*.35+uSecond*.16*(1.-vL.y));
      c+=uW[1]*(uSecond*smoothstep(.93,.97,vL.y)*(1.8+uBeat)+uMain*.12);
      c+=uW[2]*(uMain*pow(1.-vL.y,3.)*(.7+uBeat*.5)+uSecond*.12*n2(vec2(across*4.,y*2.))+uMain*smoothstep(.06,.0,abs(fbm(vec2(across*2.+vS.x*9.,y*.7))-.5))*.55*(1.-vL.y));
      float seam=smoothstep(.06,.0,abs(fract(y*.5)-.5)*2.-.0)*.0; float hole=smoothstep(.045,.03,length(vec2(fract(across*3.)-.5,(fract(y*.5)-.5)*2.)));
      c+=uW[3]*(uFar*.9*n2(vec2(across*9.,y*1.3))+uMain*.17*abs(vN.z)*(.6+.4*n2(vec2(across*3.,y*.6)))+uSecond*.12-c*.45*hole+uMain*edge*side*.16+uLight*uBolt*.45*(abs(vN.z)*.6+.4)+seam);
      vec3 sky=uFar*.95+mix(uMain,uSecond,uW[0])*.16*(uW[0]*.7+uW[1]+uW[2]*1.8)+uSecond*.10*uW[3];
      gl_FragColor=vec4(mix(sky,c,fog)*uLit,1.); }`));

  // U Bo Nami: frames of light to fly through
  const F = 22, frame = new THREE.RingGeometry(0.955, 1, 6, 1), frames = new THREE.InstancedBufferGeometry();
  frames.index = frame.index; Object.assign(frames.attributes, frame.attributes);
  frames.setAttribute('aI', new THREE.InstancedBufferAttribute(Float32Array.from({ length: F }, (_, i) => i), 1));
  frames.instanceCount = F;
  const tunnel = add(frames, mat(/* glsl */`
    attribute float aI; varying float vZ,vI; void main(){ float len=${F}.*8., z=mod(aI*8.+uTravel,len), id=aI-floor((aI*8.+uTravel)/len)*${F}.; float a=id*.13+sin(uTime*.12)*.6;
      vec3 p=position*(7.4+uBeat*.5)*mix(3.2,1.,smoothstep(0.,1.,uW[4])); p.xy=mat2(cos(a),sin(a),-sin(a),cos(a))*p.xy; p.y+=.6; p.z=z-len+12.; vZ=p.z; vI=mod(id,3.);
      gl_Position=projectionMatrix*viewMatrix*vec4(p,1.); }`, /* glsl */`
    varying float vZ,vI; void main(){ vec3 c=vI<.5?uSecond:uMain; float fog=exp((vZ-9.)*.018); gl_FragColor=vec4(c*(.75+uBeat*.9)*fog*uW[4]*smoothstep(9.,2.,vZ)*uLit,1.); }`,
  { transparent: true, blending: THREE.AdditiveBlending, depthWrite: false, side: THREE.DoubleSide }), 1);

  // Zemra: three mountain ranges
  const strip = new THREE.PlaneGeometry(1, 1, 180, 1), ranges = new THREE.InstancedBufferGeometry();
  ranges.index = strip.index; Object.assign(ranges.attributes, strip.attributes);
  ranges.setAttribute('aI', new THREE.InstancedBufferAttribute(new Float32Array([0, 1, 2]), 1));
  ranges.instanceCount = 3;
  const mountains = add(ranges, mat(/* glsl */`
    attribute float aI; varying float vI,vY; varying vec2 vP;
    void main(){ float x=position.x*430., q=x*.021*(1.+aI*.35)+aI*17.; float r=1.-abs(n2(vec2(q,aI*5.))*2.-1.); float peak=r*r*.75+n2(vec2(q*3.1,2.))*.22+n2(vec2(q*8.,4.))*.07;
      float valley=mix(1.,smoothstep(.0,60.,abs(x)),.72-.2*(2.-aI)*.5);
      float h=(7.+(2.-aI)*9.)*peak*valley+1.5; float top=position.y+.5; vI=aI; vY=top; vP=vec2(x,h*top);
      gl_Position=projectionMatrix*viewMatrix*vec4(x,${FLOOR.toFixed(1)}-.2+h*top*smoothstep(0.,1.,uW[5])-(1.-uW[5])*4.,-178.+aI*18.,1.); }`, /* glsl */`
    varying float vI,vY; varying vec2 vP; void main(){ vec3 c=mix(mix(uFar*1.5+uMain*.26,uFar*1.0+uMain*.08,vI*.5),uGround*1.6+uFar*.35,step(1.5,vI)); c+=uSecond*.16*smoothstep(.9,1.,vY)*(2.-vI)*.6; c=mix(uFar*1.3+uMain*.34,c,smoothstep(.0,.75,vY));
      if(uW[5]<.02) discard; gl_FragColor=vec4(c*uLit,1.); }`), -4);

  // Everything that floats: gold dust, headlights, embers, rain, sparks, pollen
  const P = 420, quad = new THREE.PlaneGeometry(1, 1), dust = new THREE.InstancedBufferGeometry();
  dust.index = quad.index; Object.assign(dust.attributes, quad.attributes);
  const ds = new Float32Array(P * 4);
  for (let i = 0; i < P; i++) ds.set([(i * 0.754877 + 0.13) % 1, (i * 0.569841 + 0.4) % 1, (i * 0.438579 + 0.7) % 1, (i * 0.618034) % 1], i * 4);
  dust.setAttribute('aS', new THREE.InstancedBufferAttribute(ds, 4));
  dust.instanceCount = P;
  add(dust, mat(/* glsl */`
    attribute vec4 aS; varying vec2 vUv; varying vec4 vC; varying float vSoft;
    void main(){ vUv=uv*2.-1.; float r=aS.w; vec3 v=vec3(0.),size=vec3(.05,.05,0.); vec3 c=uMain; float a=.6, w=0.;
      // speed upwards, width, length
      float vy=.25*uW[0]+0.*uW[1]+1.6*uW[2]-26.*uW[3]+0.*uW[4]+.18*uW[5];
      float wd=.035*uW[0]+.06*uW[1]+.05*uW[2]+.022*uW[3]+.03*uW[4]+.05*uW[5];
      float ln=.0*uW[0]+2.6*uW[1]+.05*uW[2]+.95*uW[3]+1.4*uW[4]+.0*uW[5];
      float own=1.*uW[0]+5.*uW[1]+1.*uW[2]+1.*uW[3]+2.4*uW[4]+1.*uW[5];
      vec3 p=vec3((aS.x-.5)*44.,mod(aS.y*17.+uTime*vy*(.6+.8*r),17.)-3.3,mod(aS.z*70.+uTravel*own,70.)-62.);
      p.x+=sin(uTime*(.4+r)+r*30.)*(.5*uW[0]+.9*uW[2]+.6*uW[5]);
      // cars: red ones ahead, white ones coming towards us
      float lane=floor(r*4.); vec3 car=vec3((lane<1.?-5.8:lane<2.?-3.6:lane<3.?3.6:5.8)+(aS.y>.5?.55:-.55),-2.9,0.);
      p.xy=mix(p.xy,car.xy,step(.5,uW[1])); if(uW[1]>.5&&lane>1.5) p.z=-62.+mod(aS.z*70.+uTravel*.55,70.);
      vec3 dir=normalize(vec3(0.,uW[3]*1.+.0001,uW[1]+uW[4]+.0002)); vec4 vp=viewMatrix*vec4(p,1.), ve=viewMatrix*vec4(dir,0.);
      vec2 along=length(ve.xy)>.02?normalize(ve.xy):vec2(0.,1.), side=vec2(-along.y,along.x);
      vec4 q=viewMatrix*vec4(p+dir*ln*position.y,1.); q.xy+=side*position.x*wd*2.+along*position.y*wd*2.;
      c=mix(uMain,uLight,r*.6)*(uW[0]*.8+uW[5]*.7)+mix(uMain,uLight,step(lane,1.5))*uW[1]*1.2+mix(uMain,uLight,r*r)*uW[2]*1.5+uLight*uW[3]*.85+mix(uSecond,uLight,r)*uW[4]*.9;
      float near=smoothstep(-1.,-6.,vp.z), far=smoothstep(-66.,-40.,vp.z);
      vC=vec4(c*near*far*(.5+.5*sin(uTime*(1.+r*3.)+r*40.)*(uW[0]+uW[2]+uW[5])+.5*(uW[1]+uW[3]+uW[4])),1.); vSoft=uW[3]+uW[1]+uW[4];
      gl_Position=projectionMatrix*q; }`, /* glsl */`
    varying vec2 vUv; varying vec4 vC; varying float vSoft; void main(){ float d=mix(length(vUv),abs(vUv.x),clamp(vSoft,0.,1.)); float a=pow(max(0.,1.-d),1.6)*mix(1.,smoothstep(1.,.7,abs(vUv.y)),clamp(vSoft,0.,1.)); gl_FragColor=vec4(vC.rgb*a*uLit,1.); }`,
  { transparent: true, blending: THREE.AdditiveBlending, depthWrite: false }), 2);

  let bolt = 0, wait = 2;
  return {
    group, weight,
    select(i, instant) { goal.fill(0); goal[i] = 1; if (instant) goal.forEach((g, k) => { weight[k] = g; }); },
    frame(dt, st, camera) {
      for (let i = 0; i < 6; i++) { const d = goal[i] - weight[i]; weight[i] = Math.abs(d) < 0.002 ? goal[i] : weight[i] + d * (1 - Math.exp(-4.5 * dt)); }
      u.uTravel.value = st.travel % 47880;                    // a multiple of every repeat, keeps the shader exact
      u.uBeat.value = st.beat; u.uSnare.value = st.snare;
      u.uEnergy.value += (st.energy - u.uEnergy.value) * (1 - Math.exp(-3 * dt));
      u.uLit.value = st.light * (1 - st.build * 0.62) * st.bright;
      wait -= dt * (0.5 + st.energy);
      if (wait < 0 && !st.calm) { bolt = 1; wait = 3 + Math.random() * 6; }
      bolt *= Math.exp(-5 * dt);
      u.uBolt.value = bolt * (0.7 + 0.3 * Math.sin(u.uTime.value * 60));
      sky.position.copy(camera.position);
      tunnel.visible = weight[4] > 0.02; mountains.visible = weight[5] > 0.02;
    },
  };
}
