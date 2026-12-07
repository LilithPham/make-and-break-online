/* Make 'N' Break — small synthesised sound effects (Web Audio, no files) */
(function (root) {
  'use strict';
  let ac = null;
  let enabled = true;

  function ctx() {
    if (!enabled) return null;
    try {
      if (!ac) ac = new (window.AudioContext || window.webkitAudioContext)();
      if (ac.state === 'suspended') ac.resume();
      return ac;
    } catch (e) { return null; }
  }

  function tone(freq, dur, type = 'sine', vol = 0.15, when = 0, slideTo) {
    const a = ctx(); if (!a) return;
    const t = a.currentTime + when;
    const o = a.createOscillator(), g = a.createGain();
    o.type = type;
    o.frequency.setValueAtTime(freq, t);
    if (slideTo) o.frequency.exponentialRampToValueAtTime(slideTo, t + dur);
    g.gain.setValueAtTime(0.0001, t);
    g.gain.exponentialRampToValueAtTime(vol, t + 0.008);
    g.gain.exponentialRampToValueAtTime(0.0001, t + dur);
    o.connect(g).connect(a.destination);
    o.start(t); o.stop(t + dur + 0.02);
  }

  /** wooden "clack": filtered noise burst + low knock */
  function knock(when = 0, pitch = 1, vol = 0.5) {
    const a = ctx(); if (!a) return;
    const t = a.currentTime + when;
    const len = Math.floor(a.sampleRate * 0.06);
    const buf = a.createBuffer(1, len, a.sampleRate);
    const data = buf.getChannelData(0);
    for (let i = 0; i < len; i++) data[i] = (Math.random() * 2 - 1) * Math.pow(1 - i / len, 3);
    const src = a.createBufferSource(); src.buffer = buf;
    const bp = a.createBiquadFilter(); bp.type = 'bandpass'; bp.frequency.value = 1300 * pitch; bp.Q.value = 3;
    const g = a.createGain(); g.gain.value = vol;
    src.connect(bp).connect(g).connect(a.destination);
    src.start(t);
    tone(180 * pitch, 0.08, 'sine', vol * 0.35, when);
  }

  const sfx = {
    place: () => knock(0, 1 + Math.random() * 0.15),
    lift: () => knock(0, 1.6, 0.25),
    select: () => tone(880, 0.05, 'triangle', 0.06),
    topple: () => { knock(0, 0.9); knock(0.12, 0.8); knock(0.26, 0.7, 0.35); tone(300, 0.35, 'sawtooth', 0.04, 0, 90); },
    done: () => { [523, 659, 784, 1046].forEach((f, i) => tone(f, 0.22, 'triangle', 0.12, i * 0.08)); },
    tick: (urgent) => tone(urgent ? 1400 : 1000, 0.035, 'square', urgent ? 0.05 : 0.025),
    buzzer: () => { tone(220, 0.6, 'sawtooth', 0.12, 0, 110); tone(233, 0.6, 'sawtooth', 0.08, 0, 116); },
    dice: () => { for (let i = 0; i < 9; i++) knock(i * 0.09 + Math.random() * 0.03, 1.8 + Math.random() * 0.5, 0.18); },
    chip: (i = 0) => tone(1568 + (i % 3) * 120, 0.09, 'triangle', 0.07, i * 0.05),
    start: () => { tone(660, 0.12, 'square', 0.06); tone(990, 0.18, 'square', 0.06, 0.12); },
    fanfare: () => { [523, 523, 659, 784, 659, 784, 1046].forEach((f, i) => tone(f, 0.25, 'triangle', 0.11, i * 0.13)); }
  };

  root.MNB = Object.assign(root.MNB || {}, {
    audio: { sfx, setEnabled: v => { enabled = v; }, isEnabled: () => enabled, unlock: () => ctx() }
  });
})(window);
