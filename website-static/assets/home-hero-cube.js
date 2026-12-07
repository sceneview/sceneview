/* The brand's original three facets, projected and bevelled without a 3D runtime. */
(() => {
  'use strict';
  const canvas = document.getElementById('hero-cube-canvas');
  const ctx = canvas?.getContext('2d');
  if (!ctx) return;
  const hero = canvas.parentElement;
  const root = document.documentElement;
  const motion = matchMedia('(prefers-reduced-motion: reduce)');
  const pointer = matchMedia('(hover: hover) and (pointer: fine)');
  // SVG coordinates are the source of truth: keep the gaps at all three seams.
  const facets = [
    [[54,24.5],[77,37.8],[54,51.1],[31,37.8]],
    [[29.7,40.3],[52.7,53.6],[52.7,80.2],[29.7,66.9]],
    [[78.3,40.3],[78.3,66.9],[55.3,80.2],[55.3,53.6]],
  ];
  let width = 0, height = 0, frame = 0, visible = true, disposed = false;
  let targetX = 0, targetY = 0, tiltX = 0, tiltY = 0;
  function polygon(points) {
    ctx.beginPath();
    points.forEach(([x,y], i) => i ? ctx.lineTo(x,y) : ctx.moveTo(x,y));
    ctx.closePath();
  }
  function render(time = 0) {
    const light = root.dataset.theme === 'light';
    const moving = !motion.matches;
    tiltX += (targetX - tiltX) * .045;
    tiltY += (targetY - tiltY) * .045;
    const float = moving ? Math.sin(time / 2400) * 7 : 0;
    const angle = moving ? Math.sin(time / 6000) * .025 + tiltX * .09 : 0;
    const pitch = moving ? tiltY * .07 : 0;
    const size = Math.min(width * .86, 650, height * .86);
    const scale = size / 60;
    const cx = width / 2, cy = Math.min(height * .43, 320) + float;
    ctx.clearRect(0,0,width,height);
    const aura = ctx.createRadialGradient(cx,cy,0,cx,cy,size * .78);
    aura.addColorStop(0,light ? 'rgba(59,130,246,.13)' : 'rgba(37,99,235,.19)');
    aura.addColorStop(.52,light ? 'rgba(56,189,248,.06)' : 'rgba(56,189,248,.07)');
    aura.addColorStop(1,'rgba(37,99,235,0)');
    ctx.fillStyle = aura;
    ctx.fillRect(0,0,width,height);
    const project = ([x,y], depth = 0) => {
      x -= 54; y -= 52.3;
      const z = x * Math.sin(angle) + y * Math.sin(pitch) + depth;
      const perspective = 180 / (180 + z);
      return [cx + (x * Math.cos(angle) + depth * Math.sin(angle)) * scale * perspective,
        cy + (y * Math.cos(pitch) + depth * Math.cos(pitch)) * scale * perspective];
    };
    facets.forEach((face, index) => {
      const points = face.map(p => project(p));
      const back = face.map(p => project(p, .65));
      polygon(back); ctx.fillStyle = light ? '#142654' : '#030716'; ctx.fill();
      ctx.strokeStyle = light ? '#2563EB' : '#1E40AF'; ctx.lineWidth = 1; ctx.stroke();
      const gradient = ctx.createLinearGradient(cx-size/2,cy-size/2,cx+size/2,cy+size/2);
      gradient.addColorStop(0, light ? '#416098' : '#243967');
      gradient.addColorStop(.45,light ? '#23385B' : '#0D162C');
      gradient.addColorStop(1, light ? '#14213F' : '#070B18');
      polygon(points); ctx.fillStyle = gradient; ctx.fill();
      ctx.strokeStyle = light ? '#2563EB' : '#3B82F6';
      ctx.lineWidth = 1.15; ctx.stroke();
      // An inset bevel catches a narrower cyan specular reflection.
      const center = points.reduce((a,p) => [a[0]+p[0]/4,a[1]+p[1]/4],[0,0]);
      const inset = points.map(p => [p[0]+(center[0]-p[0])*.018,p[1]+(center[1]-p[1])*.018]);
      polygon(inset); ctx.strokeStyle = light ? 'rgba(125,170,255,.55)' : 'rgba(56,189,248,.32)';
      ctx.lineWidth = .7; ctx.stroke();
      ctx.beginPath(); ctx.moveTo(...points[index === 2 ? 3 : 0]); ctx.lineTo(...points[index === 2 ? 0 : 1]);
      ctx.strokeStyle = light ? '#93C5FD' : '#38BDF8'; ctx.lineWidth = 1; ctx.stroke();
    });
  }
  function tick(time) {
    frame = 0;
    if (disposed || !visible || document.hidden) return;
    render(time);
    if (!motion.matches) frame = requestAnimationFrame(tick);
  }
  function refresh() {
    cancelAnimationFrame(frame); frame = 0;
    if (!disposed && visible && !document.hidden) {
      render();
      if (!motion.matches) frame = requestAnimationFrame(tick);
    }
  }
  function resize() {
    const bounds = canvas.getBoundingClientRect();
    width = bounds.width; height = bounds.height;
    const dpr = Math.min(devicePixelRatio || 1, 2);
    canvas.width = Math.round(width * dpr); canvas.height = Math.round(height * dpr);
    ctx.setTransform(dpr,0,0,dpr,0,0);
    refresh();
  }
  hero.addEventListener('pointermove', event => {
    if (motion.matches || !pointer.matches) return;
    const box = hero.getBoundingClientRect();
    targetX = (event.clientX - box.left) / box.width * 2 - 1;
    targetY = (event.clientY - box.top) / box.height * 2 - 1;
  }, {passive:true});
  hero.addEventListener('pointerleave', () => { targetX = targetY = 0; });
  const resizeObserver = new ResizeObserver(resize); resizeObserver.observe(canvas);
  const themeObserver = new MutationObserver(refresh);
  themeObserver.observe(root, {attributes:true,attributeFilter:['data-theme']});
  const intersection = new IntersectionObserver(entries => {
    visible = entries[0].isIntersecting; refresh();
  });
  intersection.observe(hero);
  motion.addEventListener('change', refresh);
  document.addEventListener('visibilitychange', refresh);
  // Restore animation after a back/forward-cache navigation.
  window.addEventListener('pagehide', event => {
    cancelAnimationFrame(frame);
    if (event.persisted) return;
    disposed = true;
    resizeObserver.disconnect(); themeObserver.disconnect(); intersection.disconnect();
    motion.removeEventListener('change', refresh);
    document.removeEventListener('visibilitychange', refresh);
  });
  window.addEventListener('pageshow', refresh);
  resize();
})();
