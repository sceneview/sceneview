const $ = selector => document.querySelector(selector)
const page = 'https://sceneview.dev/true-size/'
const android = /Android/i.test(navigator.userAgent)
const apple = /iPhone|iPad|iPod/i.test(navigator.userAgent) ||
  (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1)
const playStore = $('#play').href
const track = target => window.gtag?.('event', 'armv_bridge_click', { target, page: 'true_size' })

async function share(item) {
  const url = page + '#' + item.id
  if (navigator.share) {
    try {
      await navigator.share({ title: item.name + ' at true size', url })
      return
    } catch (error) {
      if (error.name === 'AbortError') return
    }
  }
  try {
    await navigator.clipboard.writeText(url)
    $('#notice').textContent = 'Link copied'
    setTimeout(() => { $('#notice').textContent = '' }, 2200)
  } catch {
    window.prompt('Copy the link to this view', url)
  }
}

export async function room(item) {
  const file = 'models/' + item.id + '.glb'
  const route = '/open?url=' + encodeURIComponent(page + file) + '&name=' + encodeURIComponent(item.name)
  // 3D AR Viewer reads the same base64url route from the Play install referrer on first launch.
  const payload = btoa(route).replaceAll('+', '-').replaceAll('/', '_').replace(/=+$/, '')
  const play = playStore + '%26wif%3D' + payload
  $('#play').href = play
  $('#play').hidden = apple
  $('#ios').hidden = android
  $('#android').hidden = !android
  $('#android').href = 'intent://ar.sceneview.dev' + route +
    '#Intent;scheme=https;package=com.gorisse.thomas.arcamera;S.browser_fallback_url=' +
    encodeURIComponent(play) + ';end'
  $('#download').href = './' + file
  $('#download').setAttribute('aria-label', 'Download ' + item.name + ' (.glb)')
  const preview = $('.ts-app-art img')
  preview.src = './prints/' + item.id + '.webp'
  preview.classList.toggle('ts-wide', !!item.long)
  $('#steps').textContent = android
    ? 'Open the model, tap AR and point your camera at a clear surface. It’s free and you don’t need an account.'
    : apple
      ? 'Save the GLB to Files. In 3D AR Viewer, open Library, tap the folder and choose the file. Then tap AR.'
      : 'Scan the code with your phone for this model and a link to the app.'
  $('#fit').textContent = item.long ? 'You may need to shrink this one to fit your room.' : ''
  const qr = $('#ts-qr')
  qr.replaceChildren()
  $('#app').showModal()
  $('#app').scrollTop = 0
  if (android || apple) return
  try {
    const { renderQrSvg } = await import('/js/qrcode-min.js')
    const svg = await renderQrSvg(page + '#room/' + item.id, { size: 172, padding: 4 })
    if ($('#app').open && $('#download').href.endsWith(file)) qr.innerHTML = svg
  } catch {
    $('#steps').textContent = 'Share this page with your phone to open the model in 3D AR Viewer.'
  }
}

export function bindSharing(current) {
  $('#share').onclick = () => share(current())
  $('#room').onclick = () => room(current())
  for (const link of document.querySelectorAll('[data-vt-armv-track]')) {
    link.addEventListener('click', () => track(link.dataset.vtArmvTrack))
  }
}
