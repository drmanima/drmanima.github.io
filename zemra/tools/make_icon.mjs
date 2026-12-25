// Draws the app icon: the crystal heart of the app, seen from the front, facet by facet.
// Run in zemra/web after npm install: npx esbuild ../tools/make_icon.mjs --bundle --platform=node --format=esm | node --input-type=module - ../app/src/main/res/drawable
import fs from 'node:fs';
import * as THREE from 'three';
import { heartGeometry } from '../web/src/scene.js';

const out = process.argv.at(-1), g = heartGeometry(1).rotateY(0.30).rotateX(0.06), p = g.attributes.position, V = THREE.Vector3;
const c = h => new THREE.Color().setStyle(h, THREE.LinearSRGBColorSpace), light = new V(-0.45, 0.75, 0.6).normalize(), low = new V(0.7, -0.5, 0.45).normalize();
const faces = [];
for (let i = 0; i < p.count; i += 3) {
  const t = [0, 1, 2].map(k => new V().fromBufferAttribute(p, i + k)), n = t[1].clone().sub(t[0]).cross(t[2].clone().sub(t[0])).normalize();
  if (n.z <= 0.02) continue;
  const d = Math.max(0, n.dot(light)), r = Math.max(0, n.dot(low)), shade = c('#7a1238').lerp(c('#ff4f66'), Math.min(1, d * 1.15 + 0.1)).lerp(c('#ffe9d2'), Math.max(0, d - 0.74) * 3.2).lerp(c('#ff9a4a'), r * r * 0.8);
  faces.push([t, shade]);
}
// 108 units wide, the visible circle is 66
const S = 27, X = v => (54 + v.x * S).toFixed(2), Y = v => (55.5 - v.y * S).toFixed(2), path = t => `M${X(t[0])},${Y(t[0])}L${X(t[1])},${Y(t[1])}L${X(t[2])},${Y(t[2])}Z`;
const hex = col => '#' + [col.r, col.g, col.b].map(v => Math.round(Math.max(0, Math.min(1, v)) * 255).toString(16).padStart(2, '0')).join('');
const vector = body => `<?xml version="1.0" encoding="utf-8"?>\n<!-- Made by tools/make_icon.mjs -->\n<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n${body}\n</vector>\n`;
fs.writeFileSync(`${out}/ic_heart.xml`, vector(faces.map(([t, col]) => `    <path android:fillColor="${hex(col)}" android:strokeColor="${hex(col)}" android:strokeWidth="0.25" android:pathData="${path(t)}" />`).join('\n')));
fs.writeFileSync(`${out}/ic_heart_plain.xml`, vector(`    <path android:fillColor="#ffffff" android:strokeColor="#ffffff" android:strokeWidth="0.4" android:pathData="${faces.map(([t]) => path(t)).join('')}" />`));
fs.writeFileSync(`${out}/icon.svg`, `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108"><rect width="108" height="108"/><radialGradient id="g"><stop stop-color="#5a1830"/><stop offset="1" stop-color="#0a0410"/></radialGradient><circle cx="54" cy="54" r="54" fill="url(#g)"/>${faces.map(([t, col]) => `<path fill="${hex(col)}" stroke="${hex(col)}" stroke-width=".25" d="${path(t)}"/>`).join('')}</svg>`);
