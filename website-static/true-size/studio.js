import {
  WebGLRenderer, Scene, PerspectiveCamera, DirectionalLight, ShadowMaterial, PlaneGeometry, Mesh,
  PMREMGenerator, RoomEnvironment, PCFShadowMap, NeutralToneMapping, GLTFLoader,
} from './three.min.js'
import { objects } from './scale.mjs'

export function studio(canvas, context) {
  const renderer = new WebGLRenderer({ canvas, context, alpha: true, antialias: true })
  renderer.shadowMap.enabled = true
  renderer.shadowMap.type = PCFShadowMap
  renderer.toneMapping = NeutralToneMapping
  renderer.toneMappingExposure = 1.08

  const scene = new Scene()
  const camera = new PerspectiveCamera(26)
  const room = new RoomEnvironment()
  const generator = new PMREMGenerator(renderer)
  scene.environment = generator.fromScene(room, .04).texture
  scene.environmentIntensity = .82
  room.dispose()
  generator.dispose()

  const sun = new DirectionalLight('#fff4e4', 2.5)
  sun.castShadow = true
  sun.shadow.mapSize.set(1024, 1024)
  sun.shadow.radius = 5
  sun.shadow.bias = -.0006
  const floor = new Mesh(new PlaneGeometry(), new ShadowMaterial({ opacity: .24 }))
  floor.rotation.x = -Math.PI / 2
  floor.receiveShadow = true
  scene.add(sun, sun.target, floor)

  const loader = new GLTFLoader()
  const models = new Map()
  async function load(item) {
    const { scene: model } = await loader.loadAsync('./models/' + item.id + '.glb')
    model.rotation.y = item.yaw * Math.PI / 180
    model.position.y = item.lift || 0
    model.traverse(node => {
      if (!node.isMesh) return
      node.castShadow = node.receiveShadow = true
      node.material.map.anisotropy = 4
    })
    models.set(item, model)
    scene.add(model)
  }

  const pitch = 7 * Math.PI / 180
  function draw({ width, height, span, x, base, centers }, moving) {
    const aspect = width / height
    // Spend the full pixel budget once the camera settles.
    const ratio = Math.min(moving ? 1.25 : 2, devicePixelRatio, Math.sqrt(1600000 / (width * height)))
    const w = Math.round(width * ratio), h = Math.round(height * ratio)
    if (canvas.width !== w || canvas.height !== h) renderer.setSize(w, h, false)

    // Keep a single camera and ground plane, even while crossing three orders of magnitude.
    const distance = span / (2 * Math.tan(camera.fov * Math.PI / 360))
    const y = span * (base - .5) * Math.cos(pitch)
    camera.aspect = aspect
    camera.near = distance * .12
    camera.far = distance * 14
    camera.position.set(x, y + Math.sin(pitch) * distance, Math.cos(pitch) * distance)
    camera.lookAt(x, y, 0)
    camera.updateProjectionMatrix()

    const d = span * 1.6
    floor.position.x = sun.target.position.x = x
    floor.scale.setScalar(span * 14)
    sun.position.set(x - d * .42, d * 1.15, d * .62)
    const radius = span * Math.max(.62, aspect * .55)
    Object.assign(sun.shadow.camera, {
      left: -radius, right: radius, top: radius, bottom: -radius, near: d * .1, far: d * 3.2,
    })
    sun.shadow.camera.updateProjectionMatrix()
    sun.shadow.normalBias = span * .0012
    for (const [item, model] of models) {
      model.position.x = centers[objects.indexOf(item)]
      model.visible = Math.abs(model.position.x - x) < (span * aspect + item.width) * .75
    }
    renderer.render(scene, camera)
  }

  return { load, draw, models }
}
