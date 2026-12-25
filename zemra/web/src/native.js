// The phone side. In a browser everything has a harmless stand-in.
const z = window.Zemra;
const call = (name, ...a) => { try { return z?.[name]?.(...a); } catch { return undefined; } };

export const phone = !!z;
export const info = () => { try { return JSON.parse(call('info') || '{}'); } catch { return {}; } };
export const speak = text => call('speak', text);
export const hush = () => call('hush');
export const vibrate = (...ms) => (z ? call('vibrate', ms.join(',')) : navigator.vibrate?.(ms));
export const openApp = id => call('openApp', id);
export const keepOn = on => call('keepOn', !!on);
export const focus = on => call('focus', !!on);
export const share = (uri, mime) => call('share', uri, mime);

/** "sent" when the app took the text, "copied" when it only opened and the text waits in the clipboard. */
export async function sendTo(id, text) {
  if (z) return call('sendTo', id, text) || 'missing';
  try { await navigator.clipboard.writeText(text); return 'copied'; } catch { return 'missing'; }
}

const base64 = bytes => { let s = ''; for (let i = 0; i < bytes.length; i += 0x8000) s += String.fromCharCode(...bytes.subarray(i, i + 0x8000)); return btoa(s); };

/** Saves into Downloads/Zemra. Returns something that share() understands, or null. */
export async function save(name, mime, bytes) {
  if (!z) {
    const a = Object.assign(document.createElement('a'), { href: URL.createObjectURL(new Blob([bytes], { type: mime })), download: name });
    a.click();
    return 'browser';
  }
  if (!call('saveBegin', name, mime)) return null;
  for (let i = 0; i < bytes.length; i += 393216) {
    if (!call('saveChunk', base64(bytes.subarray(i, i + 393216)))) return null;
    await new Promise(r => setTimeout(r));
  }
  return call('saveEnd') || null;
}
