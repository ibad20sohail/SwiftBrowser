// 3.4.0: the small game on the "You're offline" page: a dot runs round Swift's ring on one of two
// tracks, a tap moves it to the other one, and the blocks in its way have to be dodged. It gets faster.
// ErrorPage.kt puts this in the page and sets BEST; a new best is told to Swift, which keeps it.
(function () {
  const box = document.getElementById('game'), start = document.getElementById('play');
  if (!box || !start) { return; }
  const c = box.querySelector('canvas'), line = box.querySelector('p'), g = c.getContext('2d');
  const css = n => getComputedStyle(document.documentElement).getPropertyValue(n).trim();
  const TAU = Math.PI * 2, SIDE = 300, MID = SIDE / 2, R = [92, 126], GAP = 0.62;
  let best = BEST, playing = false, over = false, at = 0, speed = 0, lane = 0, pos = 0, score = 0, blocks = [], last = 0, overAt = 0;

  function begin() {
    playing = true; over = false; at = -Math.PI / 2; speed = 1.5; lane = 0; pos = 0; score = 0;
    blocks = [{ a: at + 3, l: 0, gone: false }]; // about two seconds to see how it goes
    last = performance.now();
    say();
    requestAnimationFrame(frame);
  }
  function say() {
    line.textContent = over ? 'Dodged ' + score + ' · Best ' + best + '. Tap to play again' :
      score === 0 ? 'Tap to change track' + (best ? ' · Best ' + best : '') : 'Dodged ' + score + ' · Best ' + Math.max(best, score);
  }
  function tap(e) {
    e.preventDefault();
    if (playing) { lane = 1 - lane; } else if (performance.now() - overAt > 500) { begin(); }
  }
  function frame(now) {
    if (!playing) { return; }
    const dt = Math.min(0.05, Math.max(0, (now - last) / 1000));
    last = now;
    at += speed * dt;
    pos += Math.sign(lane - pos) * Math.min(Math.abs(lane - pos), dt * 9);
    // There is always time to change track between two blocks.
    while (blocks.length === 0 || blocks[blocks.length - 1].a < at + 4.6) {
      const from = blocks.length ? blocks[blocks.length - 1].a : at + 1.6;
      blocks.push({ a: from + Math.max(GAP, speed * 0.42) + Math.random() * 0.8, l: Math.random() < 0.5 ? 0 : 1, gone: false });
    }
    for (const b of blocks) {
      const r = R[b.l];
      if (Math.abs(b.a - at) * r < 17 && Math.abs(pos - b.l) < 0.5) {
        playing = false; over = true; overAt = now;
        if (score > best) { best = score; location.href = 'swift-offline:best?' + best; }
      }
      if (!b.gone && b.a < at - 0.2) { b.gone = true; score++; speed = Math.min(3.6, speed + 0.035); say(); }
    }
    blocks = blocks.filter(b => b.a > at - 0.7);
    draw();
    if (over) { say(); } else { requestAnimationFrame(frame); }
  }
  function draw() {
    const k = c.width / SIDE;
    g.setTransform(k, 0, 0, k, 0, 0);
    g.clearRect(0, 0, SIDE, SIDE);
    g.lineCap = 'round';
    g.strokeStyle = css('--chip');
    g.lineWidth = 3;
    for (const r of R) { g.beginPath(); g.arc(MID, MID, r, 0, TAU); g.stroke(); }
    // Swift's ring and dot, as in the app's logo.
    const ring = (colour, a, b) => { g.strokeStyle = colour; g.lineWidth = 15; g.beginPath(); g.arc(MID, MID, 34, a, b); g.stroke(); };
    ring('#6750d8', -2.27, -0.21); ring('#ff7a59', 0.38, 1.81); ring('#12b3a8', 2.41, 3.42);
    g.fillStyle = '#6750d8'; g.beginPath(); g.arc(MID, MID, 15, 0, TAU); g.fill();
    for (const b of blocks) {
      const d = b.a - at, r = R[b.l];
      if (d > 4.4) { continue; }
      g.globalAlpha = Math.max(0, Math.min(1, d < 0 ? 1 + d / 0.6 : (4.4 - d) / 0.6));
      g.strokeStyle = '#ff7a59'; g.lineWidth = 15;
      g.beginPath(); g.arc(MID, MID, r, b.a - 0.03, b.a + 0.03); g.stroke();
    }
    g.globalAlpha = 1;
    const r = R[0] + (R[1] - R[0]) * pos;
    g.fillStyle = css('--a');
    g.beginPath(); g.arc(MID + Math.cos(at) * r, MID + Math.sin(at) * r, 9, 0, TAU); g.fill();
  }
  start.addEventListener('click', () => {
    start.style.display = 'none';
    box.hidden = false;
    c.width = c.height = Math.round(SIDE * Math.min(3, devicePixelRatio || 1));
    begin();
    box.scrollIntoView({ block: 'end' });
  });
  box.addEventListener('pointerdown', tap);
  document.addEventListener('keydown', e => { if (!box.hidden && e.key === ' ') { tap(e); } });
})();
