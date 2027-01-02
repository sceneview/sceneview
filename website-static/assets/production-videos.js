// Click-to-load YouTube (youtube-nocookie.com) and viewport-gated self-hosted clips for /production.html.
// Zero third-party requests or cookies before a visitor presses Play.
(() => {
  const YT_ID = /^[A-Za-z0-9_-]{11}$/;
  const reducedMotionQuery = typeof window !== 'undefined' && typeof window.matchMedia === 'function'
    ? window.matchMedia('(prefers-reduced-motion: reduce)')
    : { matches: false };

  function activateYouTube(button) {
    const id = button.dataset.ytId || '';
    if (!YT_ID.test(id)) return;
    const clip = button.closest('.prod-clip');
    const stage = button.closest('.prod-stage');
    if (!stage || stage.querySelector('iframe.prod-embed')) return;

    const iframe = document.createElement('iframe');
    iframe.className = 'prod-embed';
    iframe.src = `https://www.youtube-nocookie.com/embed/${id}?autoplay=1&rel=0`;
    iframe.title = button.dataset.ytTitle || 'App video on YouTube';
    iframe.allow = 'accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share';
    iframe.referrerPolicy = 'strict-origin-when-cross-origin';
    iframe.allowFullscreen = true;

    button.hidden = true;
    stage.append(iframe);
    const unload = clip && clip.querySelector('.prod-unload');
    if (unload) unload.hidden = false;
    if (typeof iframe.focus === 'function') iframe.focus();
    if (typeof window !== 'undefined' && typeof window.gtag === 'function') {
      window.gtag('event', 'production_video_play', {
        app: (clip && clip.id ? clip.id.replace(/^clip-/, '') : id),
        source: 'youtube',
      });
    }
  }

  function unloadYouTube(clip, restoreFocus) {
    if (!clip) return;
    const iframe = clip.querySelector('iframe.prod-embed');
    if (!iframe) return;
    iframe.remove();
    const button = clip.querySelector('.prod-play');
    const unload = clip.querySelector('.prod-unload');
    if (unload) unload.hidden = true;
    if (button) {
      button.hidden = false;
      if (restoreFocus && typeof button.focus === 'function') button.focus();
    }
  }

  function updateLoopButton(toggle, playing) {
    toggle.setAttribute('aria-pressed', String(playing));
    toggle.textContent = playing ? 'Pause' : 'Play';
    toggle.setAttribute('aria-label', playing ? 'Pause app video' : 'Play app video');
  }

  function wireSelfHosted(reel) {
    const clips = [...reel.querySelectorAll('.prod-clip[data-video-type="video"]')];
    if (!clips.length) return;

    const pauseAll = () => {
      for (const clip of clips) {
        const video = clip.querySelector('video.prod-video');
        const toggle = clip.querySelector('.prod-loop-toggle');
        if (video && typeof video.pause === 'function') video.pause();
        if (toggle) updateLoopButton(toggle, false);
      }
    };

    const observer = typeof IntersectionObserver === 'function'
      ? new IntersectionObserver(entries => {
          for (const entry of entries) {
            const clip = entry.target;
            const video = clip.querySelector('video.prod-video');
            const toggle = clip.querySelector('.prod-loop-toggle');
            if (!video) continue;
            if (entry.isIntersecting && !reducedMotionQuery.matches && clip.dataset.userPaused !== 'true') {
              const played = video.play();
              if (played && typeof played.catch === 'function') played.catch(() => {});
              if (toggle) updateLoopButton(toggle, true);
            } else {
              video.pause();
              if (toggle) updateLoopButton(toggle, false);
            }
          }
        }, { threshold: 0.45 })
      : null;

    for (const clip of clips) {
      const video = clip.querySelector('video.prod-video');
      const toggle = clip.querySelector('.prod-loop-toggle');
      if (video && toggle) updateLoopButton(toggle, !video.paused);
      if (observer) observer.observe(clip);
    }

    if (typeof reducedMotionQuery.addEventListener === 'function') {
      reducedMotionQuery.addEventListener('change', event => {
        if (event.matches) pauseAll();
      });
    }
  }

  document.addEventListener('click', event => {
    const play = event.target.closest('.prod-play[data-yt-id]');
    if (play) {
      activateYouTube(play);
      return;
    }
    const unload = event.target.closest('.prod-unload');
    if (unload) {
      unloadYouTube(unload.closest('.prod-clip'), true);
      return;
    }
    const toggle = event.target.closest('.prod-loop-toggle');
    if (toggle) {
      const clip = toggle.closest('.prod-clip');
      const video = clip && clip.querySelector('video.prod-video');
      if (!video) return;
      if (video.paused) {
        delete clip.dataset.userPaused;
        const played = video.play();
        if (played && typeof played.catch === 'function') played.catch(() => {});
        updateLoopButton(toggle, true);
      } else {
        clip.dataset.userPaused = 'true';
        video.pause();
        updateLoopButton(toggle, false);
      }
    }
  });

  document.addEventListener('keydown', event => {
    if (event.key !== 'Escape' || event.defaultPrevented) return;
    const active = document.activeElement && document.activeElement.closest
      ? document.activeElement.closest('.prod-clip')
      : null;
    if (active && active.querySelector('iframe.prod-embed')) {
      unloadYouTube(active, true);
    }
  });

  const reel = document.querySelector('[data-app-videos]');
  if (reel) wireSelfHosted(reel);
})();
