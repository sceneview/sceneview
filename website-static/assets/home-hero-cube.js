/* Drives subtle 3D parallax tilt and calibrated radial spotlight on the hero cube stage. */
(() => {
  'use strict';
  const hero = document.querySelector('.hero-v4');
  const stage = hero?.querySelector('.hero-cube-stage');
  if (!hero || !stage) return;

  const motion = matchMedia('(prefers-reduced-motion: reduce)');
  const pointer = matchMedia('(hover: hover) and (pointer: fine)');
  let frame = 0, visible = true, disposed = false;
  let targetX = 0, targetY = 0, curX = 0, curY = 0;

  function apply() {
    stage.style.setProperty('--rx', `${(curX * 4.5).toFixed(3)}deg`);
    stage.style.setProperty('--ry', `${(-curY * 4.0).toFixed(3)}deg`);
    hero.style.setProperty('--mx', `${(50 + curX * 14).toFixed(2)}%`);
    hero.style.setProperty('--my', `${(44 + curY * 10).toFixed(2)}%`);
  }

  function step() {
    frame = 0;
    if (disposed || !visible || document.hidden || motion.matches) return;
    curX += (targetX - curX) * 0.08;
    curY += (targetY - curY) * 0.08;
    apply();
    if (Math.abs(targetX - curX) > 0.002 || Math.abs(targetY - curY) > 0.002) {
      frame = requestAnimationFrame(step);
    }
  }

  function schedule() {
    if (!frame && !disposed && visible && !document.hidden && !motion.matches) {
      frame = requestAnimationFrame(step);
    }
  }

  function onMove(event) {
    if (motion.matches || !pointer.matches) return;
    const box = hero.getBoundingClientRect();
    if (!box.width || !box.height) return;
    targetX = Math.max(-1, Math.min(1, ((event.clientX - box.left) / box.width) * 2 - 1));
    targetY = Math.max(-1, Math.min(1, ((event.clientY - box.top) / box.height) * 2 - 1));
    schedule();
  }

  function onLeave() {
    targetX = 0;
    targetY = 0;
    schedule();
  }

  function onMotionChange() {
    if (motion.matches) {
      cancelAnimationFrame(frame);
      frame = 0;
      targetX = targetY = curX = curY = 0;
      apply();
    }
  }

  function onVisibility() {
    if (document.hidden) {
      cancelAnimationFrame(frame);
      frame = 0;
    } else if (Math.abs(targetX - curX) > 0.002 || Math.abs(targetY - curY) > 0.002) {
      schedule();
    }
  }

  const observer = typeof IntersectionObserver === 'function'
    ? new IntersectionObserver(entries => {
        visible = Boolean(entries[0]?.isIntersecting);
        if (!visible) {
          cancelAnimationFrame(frame);
          frame = 0;
        } else {
          schedule();
        }
      }, { threshold: 0.05 })
    : null;
  observer?.observe(hero);

  hero.addEventListener('pointermove', onMove, { passive: true });
  hero.addEventListener('pointerleave', onLeave);
  motion.addEventListener('change', onMotionChange);
  document.addEventListener('visibilitychange', onVisibility);

  function onPageHide(event) {
    cancelAnimationFrame(frame);
    frame = 0;
    if (!event?.persisted) {
      disposed = true;
      observer?.disconnect();
      hero.removeEventListener('pointermove', onMove);
      hero.removeEventListener('pointerleave', onLeave);
      motion.removeEventListener('change', onMotionChange);
      document.removeEventListener('visibilitychange', onVisibility);
      window.removeEventListener('pagehide', onPageHide);
      window.removeEventListener('pageshow', onPageShow);
    }
  }

  function onPageShow() {
    if (!disposed) schedule();
  }

  window.addEventListener('pagehide', onPageHide);
  window.addEventListener('pageshow', onPageShow);
  apply();
})();
