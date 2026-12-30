import { objects, last, clamp, layout, measurement, positionAt, tick } from './scale.mjs'
import { bindSharing, room } from './share.js'

const $ = selector => document.querySelector(selector)
const stage = $('.ts-stage')
const surface = $('.ts-scroll')
const slider = $('.ts-scale input')
const reduce = matchMedia('(prefers-reduced-motion: reduce)')
const credits = $('#credits')
const canvas = $('#studio')
const subject = $('#subject')
const number = $('#number')
const unit = $('#unit')
const axis = $('#axis')
const person = $('.ts-person')
const foreground = person.cloneNode(true)
person.after(foreground)
const coin = $('.ts-coin')
const ruler = $('#ruler')
const theme = $('meta[name=theme-color]')
const marker = document.createElement('i')
const ticks = $('#ticks')
const hashIndex = () => objects.findIndex(o => location.hash === '#' + o.id || location.hash === '#room/' + o.id)

let position = Math.max(0, hashIndex())
let target = position
let selected = -1
let frame = 0, previousTime = 0
let view, rulerTop, numberBottom, rulerClear
let engine
const requested = new Set()

// Transparent renders cover slow or failed GLB requests, phones without WebGL 2
// and browsers with data saver turned on.
const prints = objects.map((item, i) => {
  const img = i === 0 ? $('#prints img') : new Image()
  img.alt = ''
  if (i) $('#prints').append(img)
  return img
})

function requestModel(item) {
  if (!engine || !item || requested.has(item)) return
  requested.add(item)
  engine.load(item).then(invalidate).catch(() => {
    // Keep the print. Avoid retrying a failed request on every animation frame.
    addEventListener('online', () => {
      requested.delete(item)
      if (objects[selected] === item) requestModel(item)
    }, { once: true })
  })
}

async function startStudio() {
  if (navigator.connection?.saveData) return
  const gl = canvas.getContext('webgl2', { alpha: true, antialias: true, powerPreference: 'low-power' })
  if (!gl) return
  canvas.addEventListener('webglcontextlost', usePrints)
  // Start the GLB in parallel with the renderer, only on devices that will use it.
  const preload = document.createElement('link')
  preload.rel = 'preload'
  preload.as = 'fetch'
  preload.crossOrigin = 'anonymous'
  preload.href = './models/' + objects[selected].id + '.glb'
  document.head.append(preload)
  const { studio } = await import('./studio.js')
  engine = studio(canvas, gl)
  requestModel(objects[selected])
  invalidate()
}

function usePrints() {
  engine = null
  canvas.hidden = true
  invalidate()
}

function drawModels(v) {
  if (engine) {
    try {
      if (engine.models.size) engine.draw(v, position !== target)
    } catch {
      usePrints()
    }
  }
  objects.forEach((item, i) => {
    const img = prints[i]
    const x = v.width * .5 + (v.centers[i] - v.x) * v.pixels
    const visible = Math.abs(x - v.width / 2) < (v.width + item.width * v.pixels) * .54
    img.hidden = !visible || !!engine?.models.has(item)
    if (!img.src && !engine?.models.has(item) && (visible || i === selected + 1)) {
      img.src = './prints/' + item.id + '.webp'
    }
    if (img.hidden) return
    img.style.width = Math.max(item.width, item.size[1] + (item.lift || 0)) * 1.28 * v.pixels + 'px'
    img.style.left = x + 'px'
    img.style.top = v.height * v.base - (item.size[1] / 2 + (item.lift || 0)) * v.pixels + 'px'
  })
  if (engine?.models.has(objects[selected])) {
    canvas.dataset.ready = objects[selected].id
    // Prime the next stop only after the current one is on screen.
    requestModel(objects[selected + 1])
  } else {
    delete canvas.dataset.ready
  }
}

// The bottom ruler spans decades. All marks sit at their actual log positions.
function mark(tag, meters, label) {
  const el = document.createElement(tag)
  el.style.left = tick(meters) * 100 + '%'
  if (label) el.textContent = label
  ticks.append(el)
}
for (const decade of [.01, .1, 1, 10]) {
  for (let n = 1; n <= 9; n++) {
    const m = n * decade
    if (tick(m) < 0 || tick(m) > 1) continue
    mark(n === 1 ? 'span' : 'i', m)
    if (n === 1) mark('small', m, measurement(m).join(' '))
  }
}
objects.forEach(o => mark('b', o.value))

const marks = []
ruler.append(marker)
function drawRuler(v) {
  const base = v.height * v.base
  const decade = 10 ** Math.floor(Math.log10(68 / v.pixels))
  const step = [1, 2, 5, 10].find(n => n * decade * v.pixels >= 68)
  const divisions = step === 2 ? 4 : 5
  const meters = step * decade / divisions
  let i = 0
  for (; base - i * meters * v.pixels > rulerTop; i++) {
    const y = base - i * meters * v.pixels
    if (!marks[i]) {
      marks[i] = document.createElement('span')
      ruler.append(marks[i])
    }
    const el = marks[i]
    const major = i % divisions === 0
    el.hidden = false
    el.style.top = y + 'px'
    el.style.opacity = Math.min(1, (y - rulerTop) / 30)
    if (major && !el.firstChild) el.append(document.createElement('b'))
    if (!major && el.firstChild) el.replaceChildren()
    if (major) {
      el.firstChild.hidden = !i || (!rulerClear && y < numberBottom)
      const label = measurement(meters * i).join(' ')
      if (label !== el.textContent) el.firstChild.textContent = label
    }
  }
  for (; i < marks.length; i++) marks[i].hidden = true
  marker.hidden = objects[selected].long
  marker.style.top = base - v.value * v.pixels + 'px'
}

function drawReferences({ figure: f, coin: opacity, pixels, width, height, base }) {
  // Fade through the row, never swap the stacking order in a single frame.
  // The two layers composite to the same opacity wherever the figure is unobstructed.
  for (const layer of [person, foreground]) {
    const front = f.opacity * f.front
    const alpha = layer === foreground ? front : (f.opacity - front) / (1 - front)
    layer.style.display = alpha ? 'block' : 'none'
    if (!alpha) continue
    layer.style.height = f.height + 'px'
    layer.style.left = f.x + 'px'
    layer.style.top = f.foot + 'px'
    layer.style.opacity = alpha
  }
  coin.style.display = opacity ? 'flex' : 'none'
  coin.style.opacity = opacity
  const diameter = pixels * .02325
  coin.style.width = coin.style.height = diameter + 'px'
  coin.style.fontSize = diameter * .32 + 'px'
  coin.style.left = width * (width > height ? .73 : .795) + 'px'
  coin.style.top = height * (base + .035) + 'px'
}

function select(index) {
  selected = index
  const item = objects[index]
  subject.textContent = item.name
  $('#caption').textContent = item.line
  axis.textContent = item.long ? 'long' : 'tall'
  const description = item.name + ', ' + measurement(item.value).join(' ') + ' ' + axis.textContent
  slider.setAttribute('aria-valuetext', description)
  $('#announcement').textContent = description + '. ' + item.line
  $('#prev').disabled = index === 0
  $('#next').disabled = index === last
  $('#hint').textContent = index === 0
    ? (matchMedia('(pointer: coarse)').matches ? 'Swipe to the whale ↑' : 'Scroll to the whale ↓')
    : index === 1 ? 'The coin is 23.25 mm across' : 'The person is 1.70 m tall'
  theme.content = item.paper
  requestModel(item)
}

function paint() {
  const v = view(position)
  if (selected !== Math.round(position)) select(Math.round(position))
  const [value, suffix] = measurement(v.value, true)
  if (value !== number.textContent) number.textContent = value
  if (suffix !== unit.textContent) unit.textContent = suffix
  const color = 'rgb(' + v.color.join(',') + ')'
  if (document.body.style.getPropertyValue('--paper') !== color) document.body.style.setProperty('--paper', color)
  slider.value = tick(v.value)
  ticks.style.setProperty('--thumb', tick(v.value) * 100 + '%')
  drawModels(v)
  drawRuler(v)
  drawReferences(v)
}

function resize() {
  const width = stage.clientWidth, height = stage.clientHeight
  view = layout(width, height)
  const title = $('.ts-label')
  const box = $('.ts-number')
  rulerTop = title.offsetTop + title.offsetHeight + 10
  numberBottom = box.offsetTop + box.offsetHeight + 10
  rulerClear = width - parseFloat(getComputedStyle(box).fontSize) * 2.85 > 144
  invalidate()
}

// No perpetual render loop. Drive a continuous camera to the input position,
// even when one wheel event, click or key press covers several models.
function invalidate() {
  if (!frame) frame = requestAnimationFrame(animate)
}
function animate(time) {
  frame = 0
  const dt = previousTime ? Math.min(42, time - previousTime) : 1000 / 60
  previousTime = time
  if (reduce.matches) position = Math.round(target)
  else {
    const delta = target - position
    if (Math.abs(delta) < .00015) position = target
    else {
      position += clamp(delta * (1 - Math.exp(-dt / 90)), -dt / 220, dt / 220)
      invalidate()
    }
  }
  paint()
  if (!frame) previousTime = 0
}

let wheel
function go(next) {
  clearTimeout(wheel?.timer)
  wheel = null
  target = clamp(next, 0, last)
  invalidate()
}
const advance = step => go(Math.round(target) + step)
$('#next').onclick = () => advance(1)
$('#prev').onclick = () => advance(-1)
slider.oninput = () => go(positionAt(+slider.value))
slider.onchange = () => go(Math.round(target))
reduce.addEventListener('change', () => go(Math.round(target)))

addEventListener('keydown', event => {
  if (event.altKey || event.metaKey || event.ctrlKey || document.querySelector('dialog[open]')) return
  switch (event.key) {
    case 'Home': go(0); break
    case 'End': go(last); break
    case 'ArrowLeft': case 'ArrowUp': case 'PageUp': advance(-1); break
    case 'ArrowRight': case 'ArrowDown': case 'PageDown': advance(1); break
    case ' ':
      if (event.target.closest('button,a')) return
      advance(event.shiftKey ? -1 : 1)
      break
    default: return
  }
  event.preventDefault()
})

let drag
surface.onpointerdown = event => {
  if (!event.isPrimary || event.button !== 0) return
  surface.setPointerCapture(event.pointerId)
  go(position)
  drag = { start: position, x: event.clientX, y: event.clientY }
}
surface.onpointermove = event => {
  if (!drag || !event.isPrimary) return
  const x = drag.x - event.clientX, y = drag.y - event.clientY
  if (!drag.axis && Math.hypot(x, y) > 5) drag.axis = Math.abs(x) > Math.abs(y) ? 'x' : 'y'
  if (drag.axis) go(drag.start + (drag.axis === 'x' ? x : y) / Math.min(340, stage.clientWidth * .66))
}
surface.onlostpointercapture = event => {
  if (!drag || !event.isPrimary) return
  const travel = target - drag.start
  go(Math.abs(travel) > .2 && Math.abs(travel) < .5
    ? Math.round(drag.start) + Math.sign(travel)
    : Math.round(target))
  drag = null
}

stage.addEventListener('wheel', event => {
  if (event.ctrlKey || event.metaKey) return
  event.preventDefault()
  const delta = Math.abs(event.deltaX) > Math.abs(event.deltaY) ? event.deltaX : event.deltaY
  // Use input timestamps and the unsnapped distance. A busy renderer may
  // deliver the rest of one trackpad gesture after the timer has fired.
  const pause = 220
  const gesture = wheel && event.timeStamp - wheel.time < pause
    ? wheel : { start: Math.round(target), distance: target }
  const factor = event.deltaMode === 1 ? 36 : event.deltaMode === 2 ? 400 : 1
  go(gesture.distance + delta * factor / 400)
  wheel = gesture
  wheel.time = event.timeStamp
  wheel.distance = target
  wheel.timer = setTimeout(() => {
    const travel = target - gesture.start
    target = Math.abs(travel) > .08 && Math.abs(travel) < .5
      ? clamp(gesture.start + Math.sign(travel), 0, last) : Math.round(target)
    invalidate()
  }, pause)
}, { passive: false })

credits.close()
$('#sources').onclick = event => {
  event.preventDefault()
  credits.showModal()
  credits.scrollTop = 0
}
objects.forEach((item, i) => {
  const row = document.getElementById(item.id)
  row.style.setProperty('--chip', item.paper)
  row.querySelector('a').onclick = event => {
    event.preventDefault()
    credits.close()
    go(i)
  }
})
for (const panel of document.querySelectorAll('dialog')) {
  panel.onclick = event => {
    if (event.target !== panel) return
    const box = panel.getBoundingClientRect()
    if (event.clientX < box.left || event.clientX > box.right ||
        event.clientY < box.top || event.clientY > box.bottom) panel.close()
  }
}
function followLink() {
  const index = hashIndex()
  if (index < 0) return
  if (credits.open) credits.close()
  if ($('#app').open) $('#app').close()
  go(index)
  if (location.hash.startsWith('#room/')) room(objects[index])
}
addEventListener('hashchange', followLink)
document.body.classList.add('ts-live')
bindSharing(() => {
  go(Math.round(position))
  return objects[Math.round(position)]
})
followLink()
resize()
paint()
const observer = new ResizeObserver(resize)
observer.observe(stage)
observer.observe($('.ts-label'))
document.fonts.ready.then(resize)
// A scan on a phone opens the app links first. The reader may never enter the tour.
const begin = () => startStudio().catch(usePrints)
if ($('#app').open) $('#app').addEventListener('close', begin, { once: true })
else begin()
