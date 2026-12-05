/* Image-only app journey. No renderer or scene-gate consent is requested here. */
(() => {
  const journey = document.querySelector('[data-home-journey]');
  if (!journey) return;
  const motion = matchMedia('(prefers-reduced-motion: reduce)');
  const desktop = matchMedia('(min-width: 821px) and (hover: hover) and (pointer: fine)');
  const mobile = matchMedia('(max-width: 820px)');
  const mobileScreen = journey.querySelector('.sdk-mobile-ar');
  const frames = journey.querySelector('.sdk-phones');
  mobileScreen.append(journey.querySelector('.sdk-ar-content').cloneNode(true));
  let timer, transition, busy = false, interacted = false;
  const stop = () => { clearTimeout(timer); timer = null; };
  const code = journey.querySelector('[data-journey-code]');
  const status = journey.querySelector('.sdk-journey-status');
  const updateCopy = () => {
    const ar = journey.dataset.mode === 'ar';
    const finish = journey.dataset.finish;
    const name = finish === 'pearl' ? 'Pearl' : 'Graphite';
    code.textContent = ar
      ? `ARSceneView { AnchorNode(anchor) { ModelNode(modelInstance = ${finish}Car) } }`
      : `SceneView { ModelNode(modelInstance = ${finish}Car) }`;
    journey.querySelectorAll('[data-finish-name]').forEach(label => label.textContent = name);
    status.textContent = ar ? `AR montage · ${name} · Scale 1:1` : `Catalogue · ${name} finish selected`;
  };
  const applyMode = mode => {
    journey.dataset.mode = mode;
    mobileScreen.hidden = mode !== 'ar';
    const ar = mode === 'ar';
    journey.querySelector('[data-journey-label]').textContent = ar ? 'Place it in your space' : 'Choose a finish';
    updateCopy();
  };
  const changeMode = async (mode, manual = false) => {
    stop();
    if (busy) return;
    if (manual) interacted = true;
    busy = true;
    const active = document.activeElement;
    const source = journey.querySelector(`[data-car="${journey.dataset.finish}"]`);
    const from = source.getBoundingClientRect();
    const target = journey.querySelector(mobile.matches ? '.sdk-mobile-ar .sdk-ar-scene' : '.sdk-ar-phone .sdk-ar-scene');
    const targetImage = target.querySelector(`[data-ar-image="${journey.dataset.finish}"]`);
    const nativeTransition = !motion.matches && Boolean(document.startViewTransition);
    const update = () => {
      applyMode(mode);
      if (nativeTransition && mode === 'ar') {
        source.style.viewTransitionName = '';
        targetImage.style.viewTransitionName = 'home-car';
      }
    };
    // Stripe: native app-frame transition, with a CSS camera fade as fallback.
    if (nativeTransition) {
      if (mode === 'ar') source.style.viewTransitionName = 'home-car';
      document.documentElement.style.viewTransitionName = 'none';
      if (mobile.matches) frames.style.viewTransitionName = 'home-app';
      transition = document.startViewTransition(update);
      try { await transition.ready; } catch { /* An interrupted snapshot still applies state. */ }
    } else update();
    if (!motion.matches && !nativeTransition && mode === 'ar' && source.animate) {
      const to = target.getBoundingClientRect();
      const flight = source.cloneNode();
      flight.removeAttribute('data-car');
      flight.removeAttribute('aria-hidden');
      flight.alt = '';
      flight.className = 'sdk-car-flight';
      Object.assign(flight.style, {left:`${from.x}px`,top:`${from.y}px`,width:`${from.width}px`,height:`${from.height}px`});
      document.body.append(flight);
      const animation = flight.animate([
        {transform:'translate(0,0) scale(.8)',opacity:.85},
        {transform:`translate(${to.x-from.x}px,${to.y-from.y}px) scale(1.12)`,opacity:0}
      ], {duration:700,easing:'cubic-bezier(.2,.8,.2,1)'});
      animation.finished.catch(() => {}).then(() => flight.remove());
      flightAnimation = animation;
    }
    if (transition) {
      try { await transition.finished; } catch { /* Page navigation may skip the animation. */ }
      transition = null;
      source.style.viewTransitionName = '';
      if (mode === 'ar') targetImage.style.viewTransitionName = '';
      frames.style.viewTransitionName = '';
      document.documentElement.style.viewTransitionName = '';
    }
    // Move focus only if the activated control disappeared in the mobile frame.
    if (manual && mobile.matches && (active?.matches('[data-open-ar]') || active?.matches('[data-back-catalogue]'))) {
      journey.querySelector(mode === 'ar' ? '.sdk-mobile-ar [data-back-catalogue]' : '[data-open-ar]').focus({preventScroll:true});
    }
    busy = false;
  };
  let flightAnimation;
  const materialAnimations = [];
  const finishAnimations = () => materialAnimations.splice(0).forEach(animation => animation.cancel());
  const selectFinish = finish => {
    if (journey.dataset.finish === finish) return;
    finishAnimations();
    journey.dataset.finish = finish;
    journey.querySelectorAll('[data-finish]').forEach(button => button.setAttribute('aria-pressed', String(button.dataset.finish === finish)));
    journey.querySelectorAll('[data-car]').forEach(img => img.setAttribute('aria-hidden', String(img.dataset.car !== finish)));
    journey.querySelectorAll('.sdk-ar-scene').forEach(scene => {
      scene.querySelectorAll('[data-ar-image]').forEach(img => {
        const selected = img.dataset.arImage === finish;
        img.setAttribute('aria-hidden', String(!selected));
        img.style.zIndex = selected ? '1' : '0';
        // Apple iPhone / AirPods Max configurator: aligned material reveal, 650ms diagonal sweep.
        if (selected && !motion.matches && img.animate) {
          materialAnimations.push(img.animate([
            {clipPath:'polygon(0 0, 0 0, 0 0)'},
            {clipPath:'polygon(0 0, 200% 0, 0 200%)'}
          ], {duration:mobile.matches ? 600 : 650,easing:'cubic-bezier(.4,0,.2,1)'}));
        }
      });
      const light = scene.querySelector('.sdk-material-light');
      if (!motion.matches && light.animate) materialAnimations.push(light.animate([
        {clipPath:'polygon(0 0, 0 0, 0 0, 0 0)',opacity:0},
        {opacity:.65,offset:.15},
        {clipPath:'polygon(200% 0, 199% 0, 0 199%, 0 200%)',opacity:0}
      ], {duration:mobile.matches ? 600 : 650,easing:'cubic-bezier(.4,0,.2,1)'}));
    });
    updateCopy();
  };
  journey.querySelectorAll('[data-finish]').forEach(button => {
    button.addEventListener('click', () => { stop(); interacted = true; selectFinish(button.dataset.finish); });
    // Linear: pointer-tracked radial highlight, only with a precise desktop pointer.
    button.addEventListener('pointermove', event => {
      if (!desktop.matches || motion.matches) return;
      const rect = button.getBoundingClientRect();
      button.style.setProperty('--glow-x', `${event.clientX - rect.x}px`);
      button.style.setProperty('--glow-y', `${event.clientY - rect.y}px`);
    });
  });
  journey.querySelectorAll('[data-open-ar]').forEach(button => button.addEventListener('click', () => changeMode('ar', true)));
  journey.querySelectorAll('[data-back-catalogue]').forEach(button => button.addEventListener('click', () => changeMode('catalogue', true)));
  const resetPointer = () => {
    journey.style.removeProperty('--pointer-x'); journey.style.removeProperty('--pointer-y');
  };
  journey.addEventListener('pointermove', event => {
    if (!desktop.matches || motion.matches) return;
    const rect = journey.getBoundingClientRect();
    const clamp = value => Math.max(-6, Math.min(6, value));
    journey.style.setProperty('--pointer-x', `${clamp((event.clientX - rect.x) / rect.width * 12 - 6)}px`);
    journey.style.setProperty('--pointer-y', `${clamp((event.clientY - rect.y) / rect.height * 12 - 6)}px`);
  });
  journey.addEventListener('pointerleave', resetPointer);
  journey.addEventListener('focusin', () => { stop(); interacted = true; });
  const reduce = () => { stop(); resetPointer(); if (motion.matches) { transition?.skipTransition(); flightAnimation?.cancel(); finishAnimations(); } };
  motion.addEventListener('change', reduce);
  desktop.addEventListener('change', reduce);
  document.addEventListener('visibilitychange', () => { if (document.hidden) stop(); });
  const autoplay = () => {
    if (desktop.matches && !motion.matches && !interacted && !document.hidden) timer = setTimeout(async () => {
      await changeMode('ar');
      if (interacted || motion.matches || !desktop.matches || document.hidden) return;
      timer = setTimeout(() => {
        selectFinish('pearl');
        timer = setTimeout(() => { selectFinish('graphite'); timer = null; }, 1500);
      }, 1200);
    }, 2200);
  };
  if (document.readyState === 'complete') autoplay();
  else window.addEventListener('load', autoplay, {once:true});
  // Framer: animate only on entry; no hidden class ever survives a script failure.
  if ('IntersectionObserver' in window && !motion.matches) {
    const observer = new IntersectionObserver(entries => entries.forEach(entry => {
      if (!entry.isIntersecting) return;
      if (!motion.matches) entry.target.classList.add('sdk-section-arrival');
      observer.unobserve(entry.target);
    }), {threshold:.08});
    document.querySelectorAll('.sdk-home main > .section:not(.sdk-intro):not(#in-production):not(#built-with-sceneview)').forEach(section => observer.observe(section));
  }
  window.addEventListener('pagehide', () => { stop(); flightAnimation?.cancel(); finishAnimations(); });
})();
