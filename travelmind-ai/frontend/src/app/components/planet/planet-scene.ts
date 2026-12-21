import * as THREE from 'three';

/**
 * The landing page's live planet: a textured Earth with day/night lighting, city lights, ocean glint and a rim,
 * drifting cloud shells, an atmosphere halo, a twinkling starfield, golden pings at well-known destinations and
 * glowing flight arcs leaving Cape Town. Scroll moves it through a few keyframes (big and low, then side to side).
 */

const CONFIG = {
  rimColor: '#c1faff', rimPower: 2.4, nightLights: 1.6, terrainShade: 9.0,
  oceanGlint: 0.45, oceanDeep: 0.12, oceanFlow: 3, oceanFlowSpeed: 0.8, oceanFlowScale: 2.1,
  glowColor: '#3a6cff', glowIntensity: 3.35, planetRadius: 1.95, spin: 0.03, tilt: 0.37,
  cloud1Height: 1.008, cloud1Opacity: 0.85, cloud1Spin: 0.06,
  cloud2Height: 1.03, cloud2Opacity: 0.22, cloud2Spin: 0.14,
  starColor: '#cfe0ff', starCount: 1400, starSize: 1.6, starFlicker: 1,
  markerColor: '#ffd27a', markerSize: 16, markerSpeed: 0.5,
  arcColor: '#5df0a8',
};

/** Places the golden pings mark: [name, lat, lon]. */
const DESTINATIONS: [string, number, number][] = [
  ['Cape Town', -33.92, 18.42], ['Paris', 48.86, 2.35], ['Rome', 41.9, 12.5], ['London', 51.5, -0.13],
  ['Lisbon', 38.72, -9.14], ['Barcelona', 41.39, 2.17], ['Marrakech', 31.63, -8.0], ['Cairo', 30.04, 31.24],
  ['Zanzibar', -6.16, 39.2], ['Nairobi', -1.29, 36.82], ['Victoria Falls', -17.92, 25.86], ['Windhoek', -22.56, 17.08],
  ['Durban', -29.86, 31.03], ['Johannesburg', -26.2, 28.05], ['Mauritius', -20.16, 57.5], ['Dubai', 25.2, 55.27],
  ['Istanbul', 41.01, 28.98], ['Athens', 37.98, 23.73], ['Reykjavik', 64.15, -21.94], ['New York', 40.71, -74.0],
  ['Rio de Janeiro', -22.9, -43.2], ['Buenos Aires', -34.6, -58.38], ['Cusco', -13.53, -71.97], ['Mexico City', 19.43, -99.13],
  ['Vancouver', 49.28, -123.12], ['Tokyo', 35.68, 139.69], ['Kyoto', 35.01, 135.77], ['Bangkok', 13.75, 100.5],
  ['Bali', -8.4, 115.19], ['Singapore', 1.35, 103.82], ['Sydney', -33.87, 151.21], ['Queenstown', -45.03, 168.66],
  ['Mumbai', 19.08, 72.88], ['Maldives', 4.18, 73.51], ['Seoul', 37.57, 126.98], ['Havana', 23.11, -82.37],
  ['San Francisco', 37.77, -122.42], ['Amsterdam', 52.37, 4.9], ['Prague', 50.08, 14.44], ['Dubrovnik', 42.65, 18.09],
  ['Santorini', 36.39, 25.46], ['Petra', 30.33, 35.44], ['Hanoi', 21.03, 105.85], ['Kathmandu', 27.72, 85.32],
];
const ARC_TARGETS = ['Paris', 'Zanzibar', 'Rio de Janeiro', 'Dubai', 'Bali', 'Marrakech', 'Sydney', 'New York', 'Mauritius', 'Victoria Falls'];

const STOPS_X = [{ p: 0, v: 0 }, { p: 0.32, v: -3.1 }, { p: 0.64, v: 3.2 }, { p: 1, v: 0 }];
const STOPS_Y = [{ p: 0, v: -4.5 }, { p: 0.32, v: 0.55 }, { p: 0.64, v: 0.45 }, { p: 1, v: 0.15 }];
const STOPS_S = [{ p: 0, v: 2.15 }, { p: 0.32, v: 1.0 }, { p: 0.64, v: 0.92 }, { p: 1, v: 1.12 }];
const ENTRY_DUR = 1.9;
const ENTRY_START_Y = -6.5;

const SNOISE = /* glsl */ `
vec4 permute(vec4 x){return mod(((x*34.0)+1.0)*x, 289.0);}
vec4 taylorInvSqrt(vec4 r){return 1.79284291400159 - 0.85373472095314 * r;}
float snoise(vec3 v){
  const vec2 C = vec2(1.0/6.0, 1.0/3.0); const vec4 D = vec4(0.0, 0.5, 1.0, 2.0);
  vec3 i = floor(v + dot(v, C.yyy)); vec3 x0 = v - i + dot(i, C.xxx);
  vec3 g = step(x0.yzx, x0.xyz); vec3 l = 1.0 - g;
  vec3 i1 = min(g.xyz, l.zxy); vec3 i2 = max(g.xyz, l.zxy);
  vec3 x1 = x0 - i1 + 1.0 * C.xxx; vec3 x2 = x0 - i2 + 2.0 * C.xxx; vec3 x3 = x0 - 1.0 + 3.0 * C.xxx;
  i = mod(i, 289.0);
  vec4 p = permute(permute(permute(i.z + vec4(0.0, i1.z, i2.z, 1.0)) + i.y + vec4(0.0, i1.y, i2.y, 1.0)) + i.x + vec4(0.0, i1.x, i2.x, 1.0));
  float n_ = 1.0/7.0; vec3 ns = n_ * D.wyz - D.xzx;
  vec4 j = p - 49.0 * floor(p * ns.z *ns.z);
  vec4 x_ = floor(j * ns.z); vec4 y_ = floor(j - 7.0 * x_);
  vec4 x = x_ *ns.x + ns.yyyy; vec4 y = y_ *ns.x + ns.yyyy; vec4 h = 1.0 - abs(x) - abs(y);
  vec4 b0 = vec4(x.xy, y.xy); vec4 b1 = vec4(x.zw, y.zw);
  vec4 s0 = floor(b0)*2.0 + 1.0; vec4 s1 = floor(b1)*2.0 + 1.0; vec4 sh = -step(h, vec4(0.0));
  vec4 a0 = b0.xzyw + s0.xzyw*sh.xxyy; vec4 a1 = b1.xzyw + s1.xzyw*sh.zzww;
  vec3 p0 = vec3(a0.xy,h.x); vec3 p1 = vec3(a0.zw,h.y); vec3 p2 = vec3(a1.xy,h.z); vec3 p3 = vec3(a1.zw,h.w);
  vec4 norm = taylorInvSqrt(vec4(dot(p0,p0), dot(p1,p1), dot(p2, p2), dot(p3,p3)));
  p0 *= norm.x; p1 *= norm.y; p2 *= norm.z; p3 *= norm.w;
  vec4 m = max(0.5 - vec4(dot(x0,x0), dot(x1,x1), dot(x2,x2), dot(x3,x3)), 0.0); m = m * m;
  return 42.0 * dot(m*m, vec4(dot(p0,x0), dot(p1,x1), dot(p2,x2), dot(p3,x3)));
}`;

/** Sun direction in view space: light comes from the upper left, so the right side shows city lights. */
const SUN_VIEW = /* glsl */ `const vec3 SUN = normalize(vec3(-0.9, 0.18, 0.4));`;

const EARTH_VERT = /* glsl */ `
varying vec2 vUv; varying vec3 vNormal; varying vec3 vViewPosition; varying vec3 vEast; varying vec3 vNorth;
void main(){
  vUv = uv;
  vec3 n = normalize(normal);
  vec3 east = normalize(vec3(n.z, 0.0, -n.x) + vec3(1e-5, 0.0, 0.0));
  vec3 north = normalize(vec3(0.0, 1.0, 0.0) - n * n.y + vec3(0.0, 1e-5, 0.0));
  vNormal = normalize(normalMatrix * n);
  vEast = normalize(normalMatrix * east);
  vNorth = normalize(normalMatrix * north);
  vec4 mv = modelViewMatrix * vec4(position, 1.0);
  vViewPosition = -mv.xyz;
  gl_Position = projectionMatrix * mv;
}`;

const EARTH_FRAG = /* glsl */ `
uniform sampler2D dayMap; uniform sampler2D nightMap; uniform sampler2D bumpMap; uniform sampler2D waterMap;
uniform vec2 bumpTexel; uniform float time;
uniform vec3 rimColor; uniform float rimPower; uniform float nightLights; uniform float terrainShade;
uniform float oceanGlint; uniform float oceanDeep; uniform float oceanFlow; uniform float oceanFlowSpeed; uniform float oceanFlowScale;
varying vec2 vUv; varying vec3 vNormal; varying vec3 vViewPosition; varying vec3 vEast; varying vec3 vNorth;
${SNOISE}
${SUN_VIEW}
void main(){
  vec3 base = texture2D(dayMap, vUv).rgb;
  vec3 n = normalize(vNormal);
  vec3 viewDir = normalize(vViewPosition);
  float waterMask = smoothstep(0.35, 0.65, texture2D(waterMap, vUv).r);

  // Terrain relief from the elevation map, with central differences so it stays smooth up close.
  float hE = texture2D(bumpMap, vUv + vec2(bumpTexel.x, 0.0)).r - texture2D(bumpMap, vUv - vec2(bumpTexel.x, 0.0)).r;
  float hN = texture2D(bumpMap, vUv + vec2(0.0, bumpTexel.y)).r - texture2D(bumpMap, vUv - vec2(0.0, bumpTexel.y)).r;
  vec3 shadeN = normalize(n - terrainShade * (hE * normalize(vEast) + hN * normalize(vNorth)) * (1.0 - waterMask));

  vec3 col = base * 1.06;
  float shimmer = snoise(vec3(vUv.x * 30.0 + time * 1.5, vUv.y * 30.0 - time * 2.0, time * 2.5));
  col += waterMask * shimmer * 0.02;
  float fT = time * oceanFlowSpeed * 4.0; float fS = 4.0 * oceanFlowScale;
  float warp = snoise(vec3(vUv.x * fS - fT * 0.5, vUv.y * fS + fT * 0.4, fT * 0.5));
  float flow = snoise(vec3(vUv.x * fS * 2.0 + fT * 0.6 + warp, vUv.y * fS * 2.0 - fT * 0.5, fT * 0.7));
  flow = warp * 0.6 + flow * 0.4;
  col += waterMask * flow * 0.012 * oceanFlow;
  col = mix(col, vec3(0.01, 0.06, 0.16), waterMask * oceanDeep);

  float ndl = dot(n, SUN);
  float dayAmt = smoothstep(-0.05, 0.35, ndl);
  float lambert = clamp(dot(shadeN, SUN), 0.0, 1.0);
  col *= 0.28 + 0.95 * mix(clamp(ndl * 0.8 + 0.3, 0.0, 1.0), lambert, 0.55);

  float nightFactor = smoothstep(0.18, -0.30, ndl);
  float lightsFactor = smoothstep(0.30, -0.35, ndl);
  col = mix(col, col * 0.06, nightFactor);
  vec3 lights = texture2D(nightMap, vUv).rgb;
  col += pow(lights, vec3(1.4)) * vec3(1.0, 0.78, 0.48) * nightLights * lightsFactor;

  vec3 halfDir = normalize(SUN + viewDir);
  float ripple = snoise(vec3(vUv * 240.0, time * 4.0));
  float ndh = max(dot(n, halfDir) + ripple * 0.02, 0.0);
  col += pow(ndh, 140.0) * waterMask * dayAmt * oceanGlint * vec3(1.0, 0.97, 0.88);
  col += pow(ndh, 18.0) * waterMask * dayAmt * 0.06 * vec3(0.6, 0.8, 1.0);

  float rim = 1.0 - max(dot(viewDir, n), 0.0);
  rim = pow(rim, rimPower); rim = pow(rim, 1.5) * 0.7;
  col = mix(col, rimColor, rim * (0.3 + 0.7 * smoothstep(-0.4, 0.4, ndl)));
  gl_FragColor = vec4(col, 1.0);
}`;

const CLOUD_FRAG = /* glsl */ `
uniform float uTime; uniform float uOpacity; uniform float uPhase; uniform float uScale; uniform sampler2D uMap; uniform float uUseMap;
varying vec2 vUv; varying vec3 vPos; varying vec3 vNormal; varying vec3 vViewPosition;
${SNOISE}
${SUN_VIEW}
float fbm(vec3 p){ float a = 0.5, s = 0.0; for (int i = 0; i < 4; i++){ s += a * snoise(p); p *= 2.03; a *= 0.5; } return s; }
void main(){
  vec3 p = normalize(vPos) * uScale + vec3(uPhase, uTime * 0.6, uPhase * 0.5);
  float n = fbm(p + 0.6 * vec3(snoise(p * 0.5 + uTime * 0.2)));
  float cover = uUseMap > 0.5
    ? texture2D(uMap, vUv).r * mix(0.55, 1.0, smoothstep(-0.4, 0.5, n))
    : smoothstep(0.05, 0.55, n);
  float ndv = max(dot(normalize(vNormal), normalize(vViewPosition)), 0.0);
  float edge = pow(1.0 - ndv, 3.0);
  float ndl = dot(normalize(vNormal), SUN);
  float day = 1.0 - smoothstep(0.30, -0.30, ndl) * 0.92;
  float a = mix(cover, cover * 0.4 + 0.25, edge) * uOpacity * day;
  gl_FragColor = vec4(vec3(1.0) * (0.75 + 0.25 * day), a);
}`;

const CLOUD_VERT = /* glsl */ `
varying vec2 vUv; varying vec3 vPos; varying vec3 vNormal; varying vec3 vViewPosition;
void main(){
  vUv = uv;
  vPos = position;
  vNormal = normalize(normalMatrix * normal);
  vec4 mv = modelViewMatrix * vec4(position, 1.0);
  vViewPosition = -mv.xyz;
  gl_Position = projectionMatrix * mv;
}`;

function hexToVec3(hex: string): THREE.Vector3 {
  const c = new THREE.Color(hex);
  return new THREE.Vector3(c.r, c.g, c.b);
}
function smooth(t: number): number { return t * t * (3 - 2 * t); }
function sample(stops: { p: number; v: number }[], p: number): number {
  if (p <= stops[0].p) return stops[0].v;
  for (let i = 1; i < stops.length; i++) {
    if (p <= stops[i].p) {
      const a = stops[i - 1], b = stops[i];
      return a.v + (b.v - a.v) * smooth((p - a.p) / (b.p - a.p));
    }
  }
  return stops[stops.length - 1].v;
}
const clamp = (v: number, lo: number, hi: number) => Math.min(hi, Math.max(lo, v));

/** Same mapping three.js SphereGeometry uses for an equirectangular texture. */
export function latLonToVector(lat: number, lon: number, r: number): THREE.Vector3 {
  const phi = ((lon + 180) / 360) * Math.PI * 2;
  const theta = ((90 - lat) / 180) * Math.PI;
  return new THREE.Vector3(-r * Math.cos(phi) * Math.sin(theta), r * Math.cos(theta), r * Math.sin(phi) * Math.sin(theta));
}

export interface PlanetOptions {
  /** Follow page scroll through the keyframes (landing page) or stay put (sign-in pages). */
  scroll: boolean;
  reducedMotion: boolean;
  /** Fixed placement when not scrolling. */
  pose?: { x: number; y: number; s: number };
}

export class PlanetScene {
  private renderer: THREE.WebGLRenderer;
  private scene = new THREE.Scene();
  private camera = new THREE.PerspectiveCamera(40, 1, 0.1, 200);
  private world = new THREE.Group();
  private leanGroup = new THREE.Group();
  private tiltGroup = new THREE.Group();
  private spinGroup = new THREE.Group();
  private cloudShells: { mesh: THREE.Mesh; spin: number }[] = [];
  private glow!: THREE.Mesh;
  private uniforms = {
    earth: null as null | Record<string, THREE.IUniform>,
    clouds: [] as Record<string, THREE.IUniform>[],
    stars: null as null | Record<string, THREE.IUniform>,
    markers: null as null | Record<string, THREE.IUniform>,
    arcs: null as null | Record<string, THREE.IUniform>,
  };
  private raf = 0;
  private last = performance.now();
  private running = false;
  private loaded = false;
  private entryT = 0;
  private spinPhase = 0;
  private curP = 0;
  private curX = STOPS_X[0].v;
  private curY = STOPS_Y[0].v;
  private curS = STOPS_S[0].v;
  private disposed = false;
  private readonly baseRotation: number;

  constructor(private canvas: HTMLCanvasElement, private opts: PlanetOptions) {
    this.renderer = new THREE.WebGLRenderer({ canvas, antialias: true, alpha: true, powerPreference: 'high-performance' });
    const mobile = window.innerWidth < 760;
    this.renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, mobile ? 1.5 : 1.75));
    this.renderer.setClearColor(0x000000, 0);
    this.camera.position.set(0, 0, 8);
    this.scene.add(this.camera);

    // Face Africa (and Cape Town) toward the camera to start.
    const ct = latLonToVector(-28, 22, 1);
    this.baseRotation = Math.atan2(-ct.x, ct.z);

    if (opts.pose) {
      this.curX = opts.pose.x; this.curY = opts.pose.y; this.curS = opts.pose.s;
    }
    this.world.position.set(this.curX, this.curY, 0);
    this.world.scale.setScalar(this.curS);
    this.tiltGroup.rotation.z = CONFIG.tilt;
    this.tiltGroup.add(this.spinGroup);
    this.leanGroup.add(this.tiltGroup);
    this.world.add(this.leanGroup);
    this.world.visible = false;
    this.scene.add(this.world);

    this.buildStars(mobile);
    this.buildGlow();
    this.resize();
    this.load();
  }

  private load(): void {
    const loader = new THREE.TextureLoader();
    // Sharper 4K imagery on big screens, 2K on phones and small GPUs.
    const hi = window.innerWidth >= 900 && this.renderer.capabilities.maxTextureSize >= 4096;
    const files = {
      day: hi ? 'planet/earth-day-4k.jpg' : 'planet/earth-day.jpg',
      night: hi ? 'planet/earth-night-4k.jpg' : 'planet/earth-night.jpg',
      bump: 'planet/earth-topology.jpg',
      water: 'planet/earth-water.jpg',
      clouds: 'planet/earth-clouds.jpg',
    };
    const tex: Partial<Record<keyof typeof files, THREE.Texture>> = {};
    const anisotropy = Math.min(8, this.renderer.capabilities.getMaxAnisotropy());
    const keys = Object.keys(files) as (keyof typeof files)[];
    for (const k of keys) {
      loader.load(files[k], t => {
        t.anisotropy = anisotropy;
        tex[k] = t;
        if (keys.every(x => tex[x]) && !this.disposed) {
          this.buildEarth(tex as Record<keyof typeof files, THREE.Texture>);
          this.loaded = true;
          this.world.visible = true;
          this.entryT = this.opts.reducedMotion ? ENTRY_DUR : 0;
          this.canvas.classList.add('ready');
        }
      });
    }
  }

  private buildEarth(t: Record<'day' | 'night' | 'bump' | 'water' | 'clouds', THREE.Texture>): void {
    const R = CONFIG.planetRadius;
    const img = t.bump.image as { width: number; height: number };
    const u: Record<string, THREE.IUniform> = {
      dayMap: { value: t.day }, nightMap: { value: t.night }, bumpMap: { value: t.bump }, waterMap: { value: t.water },
      bumpTexel: { value: new THREE.Vector2(1 / img.width, 1 / img.height) }, time: { value: 0 },
      rimColor: { value: hexToVec3(CONFIG.rimColor) }, rimPower: { value: CONFIG.rimPower },
      nightLights: { value: CONFIG.nightLights }, terrainShade: { value: CONFIG.terrainShade },
      oceanGlint: { value: CONFIG.oceanGlint }, oceanDeep: { value: CONFIG.oceanDeep }, oceanFlow: { value: CONFIG.oceanFlow },
      oceanFlowSpeed: { value: CONFIG.oceanFlowSpeed }, oceanFlowScale: { value: CONFIG.oceanFlowScale },
    };
    this.uniforms.earth = u;
    const earth = new THREE.Mesh(
      new THREE.SphereGeometry(R, 128, 96),
      new THREE.ShaderMaterial({ uniforms: u, vertexShader: EARTH_VERT, fragmentShader: EARTH_FRAG }),
    );
    this.spinGroup.add(earth);

    t.clouds.wrapS = THREE.RepeatWrapping;
    const layers = [
      { h: CONFIG.cloud1Height, o: CONFIG.cloud1Opacity, s: CONFIG.cloud1Spin, ry: 0, phase: 0, scale: 6.0, map: true },
      { h: CONFIG.cloud2Height, o: CONFIG.cloud2Opacity, s: CONFIG.cloud2Spin, ry: 2.2, phase: 13, scale: 3.2, map: false },
    ];
    for (const l of layers) {
      const cu: Record<string, THREE.IUniform> = {
        uTime: { value: 0 }, uOpacity: { value: l.o }, uPhase: { value: l.phase }, uScale: { value: l.scale },
        uMap: { value: t.clouds }, uUseMap: { value: l.map ? 1 : 0 },
      };
      this.uniforms.clouds.push(cu);
      const mesh = new THREE.Mesh(
        new THREE.SphereGeometry(R * l.h, 64, 48),
        new THREE.ShaderMaterial({ uniforms: cu, vertexShader: CLOUD_VERT, fragmentShader: CLOUD_FRAG, transparent: true, depthWrite: false }),
      );
      mesh.rotation.y = l.ry;
      mesh.renderOrder = 2;
      this.tiltGroup.add(mesh);
      this.cloudShells.push({ mesh, spin: l.s });
    }

    this.buildMarkers(earth, R);
    this.buildArcs(earth, R);
  }

  private buildGlow(): void {
    this.glow = new THREE.Mesh(
      new THREE.PlaneGeometry(2, 2),
      new THREE.ShaderMaterial({
        uniforms: { uGlow: { value: hexToVec3(CONFIG.glowColor) }, uIntensity: { value: CONFIG.glowIntensity } },
        vertexShader: 'varying vec2 vUv; void main(){ vUv = uv; gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0); }',
        fragmentShader: `uniform vec3 uGlow; uniform float uIntensity; varying vec2 vUv;
          void main(){ float d = length(vUv - 0.5) * 2.0; float a = pow(clamp(1.0 - d, 0.0, 1.0), 2.2);
          gl_FragColor = vec4(uGlow * a * uIntensity, a); }`,
        transparent: true, depthWrite: false, blending: THREE.AdditiveBlending, side: THREE.DoubleSide,
      }),
    );
    this.glow.scale.setScalar(CONFIG.planetRadius * 2.3);
    this.glow.position.z = -0.5;
    this.glow.renderOrder = -1;
    this.world.add(this.glow);
  }

  private buildStars(mobile: boolean): void {
    const count = mobile ? 800 : CONFIG.starCount;
    const pos = new Float32Array(count * 3);
    const seed = new Float32Array(count);
    const bright = new Float32Array(count);
    for (let i = 0; i < count; i++) {
      const u = Math.random() * 2 - 1, a = Math.random() * Math.PI * 2, s = Math.sqrt(1 - u * u);
      pos.set([90 * s * Math.cos(a), 90 * u, 90 * s * Math.sin(a)], i * 3);
      seed[i] = Math.random() * 100;
      bright[i] = 0.35 + Math.random() * 0.65;
    }
    const g = new THREE.BufferGeometry();
    g.setAttribute('position', new THREE.BufferAttribute(pos, 3));
    g.setAttribute('seed', new THREE.BufferAttribute(seed, 1));
    g.setAttribute('bright', new THREE.BufferAttribute(bright, 1));
    const u: Record<string, THREE.IUniform> = {
      uTime: { value: 0 }, uSize: { value: CONFIG.starSize }, uFlicker: { value: CONFIG.starFlicker },
      uColor: { value: hexToVec3(CONFIG.starColor) }, uRes: { value: new THREE.Vector2(1, 1) },
    };
    this.uniforms.stars = u;
    const pts = new THREE.Points(g, new THREE.ShaderMaterial({
      uniforms: u, transparent: true, depthWrite: false, blending: THREE.AdditiveBlending,
      vertexShader: `attribute float seed; attribute float bright; uniform float uTime; uniform float uSize; uniform float uFlicker; uniform vec2 uRes;
        varying float vTw;
        void main(){ vec4 mv = modelViewMatrix * vec4(position, 1.0); float tw = 0.6 + 0.4 * sin(uTime * uFlicker + seed);
          vTw = bright * tw; gl_PointSize = max(uSize * uRes.y / 900.0 * (90.0 / max(-mv.z, 1.0)), 1.0); gl_Position = projectionMatrix * mv; }`,
      fragmentShader: `uniform vec3 uColor; varying float vTw;
        void main(){ vec2 p = gl_PointCoord - 0.5; float l = length(p); if (l > 0.5) discard;
          gl_FragColor = vec4(uColor, smoothstep(0.5, 0.0, l) * vTw); }`,
    }));
    pts.frustumCulled = false;
    this.scene.add(pts);
  }

  private buildMarkers(earth: THREE.Mesh, R: number): void {
    const pos = new Float32Array(DESTINATIONS.length * 3);
    const seed = new Float32Array(DESTINATIONS.length);
    DESTINATIONS.forEach(([, lat, lon], i) => {
      pos.set(latLonToVector(lat, lon, R * 1.012).toArray(), i * 3);
      seed[i] = Math.random();
    });
    const g = new THREE.BufferGeometry();
    g.setAttribute('position', new THREE.BufferAttribute(pos, 3));
    g.setAttribute('seed', new THREE.BufferAttribute(seed, 1));
    const u: Record<string, THREE.IUniform> = {
      uTime: { value: 0 }, uColor: { value: hexToVec3(CONFIG.markerColor) }, uSize: { value: CONFIG.markerSize },
      uSpeed: { value: CONFIG.markerSpeed }, uRes: { value: new THREE.Vector2(1, 1) },
    };
    this.uniforms.markers = u;
    const pts = new THREE.Points(g, new THREE.ShaderMaterial({
      uniforms: u, transparent: true, depthWrite: false, blending: THREE.AdditiveBlending,
      vertexShader: `attribute float seed; uniform float uSize; uniform vec2 uRes; varying float vSeed; varying float vFade;
        void main(){ vSeed = seed; vec4 mv = modelViewMatrix * vec4(position, 1.0);
          vec3 vn = normalize(normalMatrix * normalize(position)); vec3 vd = normalize(-mv.xyz);
          vFade = smoothstep(0.15, 0.5, dot(vn, vd));
          gl_PointSize = max(uSize * uRes.y / 900.0 * (7.0 / max(-mv.z, 1.0)), 2.0); gl_Position = projectionMatrix * mv; }`,
      fragmentShader: `uniform vec3 uColor; uniform float uTime; uniform float uSpeed; varying float vSeed; varying float vFade;
        void main(){ if (vFade <= 0.001) discard; vec2 p = gl_PointCoord - 0.5; float d = length(p) * 2.0; if (d > 1.0) discard;
          float core = smoothstep(0.30, 0.0, d) * 1.2; float ph = fract(uTime * uSpeed + vSeed);
          float ring = smoothstep(0.07, 0.0, abs(d - ph)) * (1.0 - ph);
          gl_FragColor = vec4(uColor, clamp(core + ring, 0.0, 1.0) * vFade); }`,
    }));
    pts.renderOrder = 3;
    earth.add(pts);
  }

  /** Flight paths out of Cape Town: great circles lifted off the surface, with a bright pulse running along each. */
  private buildArcs(earth: THREE.Mesh, R: number): void {
    const from = DESTINATIONS.find(d => d[0] === 'Cape Town')!;
    const a = latLonToVector(from[1], from[2], 1).normalize();
    const SEG = 96;
    const positions: number[] = [];
    const along: number[] = [];
    const offsets: number[] = [];
    const indices: number[] = [];
    let base = 0;
    ARC_TARGETS.forEach((name, k) => {
      const to = DESTINATIONS.find(d => d[0] === name)!;
      const b = latLonToVector(to[1], to[2], 1).normalize();
      const angle = a.angleTo(b);
      const lift = 0.03 + angle * 0.055;
      for (let i = 0; i <= SEG; i++) {
        const t = i / SEG;
        const p = new THREE.Vector3().copy(a).multiplyScalar(Math.sin((1 - t) * angle) / Math.sin(angle))
          .add(new THREE.Vector3().copy(b).multiplyScalar(Math.sin(t * angle) / Math.sin(angle)))
          .normalize().multiplyScalar(R * (1.01 + lift * Math.sin(Math.PI * t)));
        positions.push(p.x, p.y, p.z);
        along.push(t);
        offsets.push(k / ARC_TARGETS.length);
        if (i > 0) indices.push(base + i - 1, base + i);
      }
      base += SEG + 1;
    });
    const g = new THREE.BufferGeometry();
    g.setAttribute('position', new THREE.Float32BufferAttribute(positions, 3));
    g.setAttribute('along', new THREE.Float32BufferAttribute(along, 1));
    g.setAttribute('offset', new THREE.Float32BufferAttribute(offsets, 1));
    g.setIndex(indices);
    const u: Record<string, THREE.IUniform> = { uTime: { value: 0 }, uColor: { value: hexToVec3(CONFIG.arcColor) } };
    this.uniforms.arcs = u;
    const lines = new THREE.LineSegments(g, new THREE.ShaderMaterial({
      uniforms: u, transparent: true, depthWrite: false, blending: THREE.AdditiveBlending,
      vertexShader: `attribute float along; attribute float offset; varying float vAlong; varying float vOffset; varying float vFade;
        void main(){ vAlong = along; vOffset = offset; vec4 mv = modelViewMatrix * vec4(position, 1.0);
          vec3 vn = normalize(normalMatrix * normalize(position)); vFade = smoothstep(-0.05, 0.35, dot(vn, normalize(-mv.xyz)));
          gl_Position = projectionMatrix * mv; }`,
      fragmentShader: `uniform float uTime; uniform vec3 uColor; varying float vAlong; varying float vOffset; varying float vFade;
        void main(){ float head = fract(uTime * 0.16 + vOffset * 1.7);
          float trail = smoothstep(0.0, 0.22, 0.22 - (head - vAlong)) * step(vAlong, head);
          float a = (0.14 + trail * 0.95) * vFade;
          gl_FragColor = vec4(uColor * (0.7 + trail * 0.8), a); }`,
    }));
    lines.renderOrder = 4;
    earth.add(lines);
  }

  resize(): void {
    const w = window.innerWidth;
    const h = window.innerHeight;
    this.renderer.setSize(w, h, false);
    this.camera.aspect = w / h;
    this.camera.updateProjectionMatrix();
    const res = new THREE.Vector2(w, h);
    if (this.uniforms.stars) this.uniforms.stars['uRes'].value = res;
    if (this.uniforms.markers) this.uniforms.markers['uRes'].value = res;
  }

  start(): void {
    if (this.running || this.disposed) return;
    this.running = true;
    this.last = performance.now();
    const loop = (now: number) => {
      if (!this.running) return;
      this.frame(now);
      this.raf = requestAnimationFrame(loop);
    };
    this.raf = requestAnimationFrame(loop);
  }

  stop(): void {
    this.running = false;
    cancelAnimationFrame(this.raf);
  }

  private frame(now: number): void {
    const dt = Math.min(0.05, (now - this.last) / 1000);
    this.last = now;
    const motion = this.opts.reducedMotion ? 0.15 : 1;

    if (this.opts.scroll) {
      const max = Math.max(1, document.documentElement.scrollHeight - window.innerHeight);
      const pTarget = clamp(window.scrollY / max, 0, 1);
      this.curP += (pTarget - this.curP) * Math.min(1, dt * 4.5);
      const sideScale = clamp(window.innerWidth / 1200, 0.5, 1);
      const k = Math.min(1, dt * 3.2);
      this.curX += (sample(STOPS_X, this.curP) * sideScale - this.curX) * k;
      this.curY += (sample(STOPS_Y, this.curP) - this.curY) * k;
      this.curS += (sample(STOPS_S, this.curP) - this.curS) * k;
    }
    let entryY = 0;
    if (this.loaded && this.entryT < ENTRY_DUR) {
      this.entryT += dt;
      const t = clamp(this.entryT / ENTRY_DUR, 0, 1);
      entryY = (ENTRY_START_Y - this.curY) * (1 - (1 - (1 - t) ** 3)) * (this.opts.scroll ? 1 : 0.4);
    }
    this.world.position.set(this.curX, this.curY + entryY, 0);
    this.world.scale.setScalar(this.curS);

    this.spinPhase += dt * CONFIG.spin * motion;
    this.spinGroup.rotation.y = this.baseRotation + this.spinPhase + this.curP * Math.PI * 1.6;
    // In the hero the globe leans forward so Africa and Cape Town sit on the horizon, then straightens as you scroll.
    const lean = this.opts.scroll ? 1 - smooth(clamp(this.curP / 0.32, 0, 1)) : 0.35;
    this.leanGroup.rotation.x = -0.95 * lean;
    for (const c of this.cloudShells) c.mesh.rotation.y += dt * c.spin * 0.35 * motion;
    this.glow.quaternion.copy(this.camera.quaternion);

    const t = now / 1000;
    if (this.uniforms.earth) this.uniforms.earth['time'].value = (t / 12) * motion;
    for (const c of this.uniforms.clouds) c['uTime'].value = (t / 20) * motion;
    if (this.uniforms.stars) this.uniforms.stars['uTime'].value = t * motion;
    if (this.uniforms.markers) this.uniforms.markers['uTime'].value = t * motion;
    if (this.uniforms.arcs) this.uniforms.arcs['uTime'].value = t * motion;

    this.renderer.render(this.scene, this.camera);
  }

  dispose(): void {
    this.disposed = true;
    this.stop();
    this.scene.traverse(o => {
      const m = o as THREE.Mesh;
      m.geometry?.dispose();
      const mat = m.material as THREE.Material | THREE.Material[] | undefined;
      if (Array.isArray(mat)) mat.forEach(x => x.dispose()); else mat?.dispose();
    });
    this.renderer.dispose();
  }
}
