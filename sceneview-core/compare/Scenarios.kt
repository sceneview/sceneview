// What run.py plays on both versions of the code. It is written once, against io.github.sceneview,
// and copied for each version: `new` keeps these imports, `old` gets the old code's packages.
package comparison.new

import comparison.In
import comparison.Out
import comparison.Scenario
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Float4
import dev.romainguy.kotlin.math.Mat4
import dev.romainguy.kotlin.math.rotation
import dev.romainguy.kotlin.math.scale
import dev.romainguy.kotlin.math.translation
import io.github.sceneview.animation.*
import io.github.sceneview.collision.*
import io.github.sceneview.physics.*
import io.github.sceneview.rendering.*
import io.github.sceneview.scene.*
import dev.romainguy.kotlin.math.Quaternion as Turn

internal val scenarios: Map<String, Scenario> = mapOf(
    "vectors" to ::vectors, "quaternions" to ::quaternions, "matrices" to ::matrices, "rays" to ::rays,
    "shapes" to ::shapes, "responses" to ::responses, "meshes" to ::meshes, "physics" to ::physics,
    "pendulum" to ::pendulum, "easings" to ::easings, "keyframes" to ::keyframes, "sequences" to ::sequences,
    "springs" to ::springs, "smoothing" to ::smoothing, "sceneGraph" to ::sceneGraph,
    "nodeTransforms" to ::nodeTransforms
)

// --- Inputs ---

private fun In.vector(scale: Float = 5f) = Vector3(f(scale), f(scale), f(scale))
private fun In.float3(scale: Float = 5f) = Float3(f(scale), f(scale), f(scale))
private fun In.turn() = Turn(f(1f), f(1f), f(1f), f(1f))
private fun In.unitTurn() = dev.romainguy.kotlin.math.normalize(turn())

/** Fields set one by one: the constructor would normalize them. */
private fun In.rawQuaternion() = Quaternion().also { it.x = f(1f); it.y = f(1f); it.z = f(1f); it.w = f(1f) }
private fun In.quaternion() = Quaternion(f(1f), f(1f), f(1f), f(1f))

/** Often along an axis or in a plane, so that the parallel branches run. */
private fun In.direction(): Vector3 = when (int(0, 4)) {
    0 -> Vector3().also { val side = if (chance(2)) 1f else -1f; when (int(0, 3)) { 0 -> it.x = side; 1 -> it.y = side; else -> it.z = side } }
    1 -> Vector3(f(1f), 0f, f(1f))
    else -> vector(1f)
}

private fun In.matrix(): Matrix =
    if (chance(4)) Matrix(FloatArray(16) { f(3f) }) else Matrix().also { it.makeTrs(vector(), quaternion(), Vector3(f(3f), f(3f), f(3f))) }

private fun In.ray(near: Vector3): Ray {
    val origin = vector(8f)
    val toward = if (chance(3)) direction() else Vector3.add(Vector3.subtract(near, origin), vector(1f))
    return Ray(origin, toward)
}

/** Almost parallel to a face at x = 0 and a hair away from it, where the parallel-ray threshold decides. */
private fun In.grazingRay() = Ray(Vector3(f(1f) * 1e-5f, 0.5f, -1f - size()), Vector3(f(1f) * 3e-6f, 0f, 1f))

private fun In.box() = Box(Vector3(size(), size(), size()), vector(3f)).also { if (!chance(3)) it.setRotation(quaternion()) }
private fun In.sphere() = Sphere(size(2f), vector(3f))
private fun In.capsule() = Capsule(size(1f), size(4f), vector(3f)).also { if (!chance(3)) it.setRotation(quaternion()) }

// --- Answers ---

private fun Out.v(label: String, v: Vector3) { f(label, v.x); f(label, v.y); f(label, v.z) }
private fun Out.v(label: String, v: Float3) { f(label, v.x); f(label, v.y); f(label, v.z) }
private fun Out.q(label: String, q: Quaternion) { f(label, q.x); f(label, q.y); f(label, q.z); f(label, q.w) }
private fun Out.q(label: String, q: Turn) { f(label, q.x); f(label, q.y); f(label, q.z); f(label, q.w) }
private fun Out.m(label: String, m: Matrix) = m.data.forEach { f(label, it) }
private fun Out.m(label: String, m: Mat4) = m.toFloatArray().forEach { f(label, it) }
private fun Out.hit(label: String, h: RayHit) { f(label, h.getDistance()); v(label, h.getPoint()) }
private fun Out.box(label: String, b: AABB) { v(label, b.min); v(label, b.max) }
private fun Out.shape(label: String, s: CollisionShape) = when (s) {
    is Box -> { v(label, s.getCenter()); v(label, s.getSize()); v(label, s.getExtents()); q(label, s.getRotation()); m(label, s.getRawRotationMatrix()) }
    is Sphere -> { v(label, s.getCenter()); f(label, s.getRadius()) }
    is Capsule -> {
        v(label, s.getCenter()); f(label, s.getRadius()); f(label, s.getHeight())
        val (bottom, top) = s.getSegmentEndpoints()
        v(label, bottom); v(label, top)
    }
    else -> s(label, "unknown shape")
}

// --- Collision ---

private fun vectors(r: In, out: Out) {
    val a = r.vector(); val b = if (r.chance(4)) Vector3(a.x, a.y, a.z + r.f(1e-7f)) else r.vector(); val t = r.fraction()
    val tiny = a.scaled(1e-6f)
    out.v("Vector3()", Vector3()); out.v("Vector3(v)", Vector3(a))
    out.v("normalized", a.normalized()); out.v("normalized tiny", tiny.normalized())
    out.f("length", a.length()); out.f("lengthSquared", a.lengthSquared())
    out.v("negated", a.negated()); out.v("scaled", a.scaled(t))
    out.v("add", Vector3.add(a, b)); out.v("subtract", Vector3.subtract(a, b)); out.v("multiply", Vector3.multiply(a, b))
    out.f("dot", Vector3.dot(a, b)); out.v("cross", Vector3.cross(a, b))
    out.v("min", Vector3.min(a, b)); out.v("max", Vector3.max(a, b)); out.f("componentMax", Vector3.componentMax(a))
    out.v("lerp", Vector3.lerp(a, b, t)); out.f("angle", Vector3.angleBetweenVectors(a, b))
    out.b("Vector3.equals", Vector3.equals(a, b)); out.b("Vector3 ==", a == b); out.fixed("Vector3 == text", a.equals("x"))
    out.i("Vector3.hashCode", a.hashCode()); out.s("Vector3.toString", a.toString())
    val c = Vector3(a); c.set(b); out.v("set", c); c.set(t, a.x, b.y); out.v("set xyz", c); c.setZero(); out.v("setZero", c)
    listOf(Vector3.zero(), Vector3.one(), Vector3.up(), Vector3.down(), Vector3.left(), Vector3.right(), Vector3.forward(), Vector3.back())
        .forEach { out.v("constant", it) }
    out.f("clamp", MathHelper.clamp(a.x, -1f, 1f)); out.attempt("clamp") { out.f("clamp", MathHelper.clamp(t, a.x, b.x)) }
    out.f("MathHelper.lerp", MathHelper.lerp(a.x, b.x, t))
    out.b("almostEqual", MathHelper.almostEqualRelativeAndAbs(a.x, if (r.chance(2)) a.x + tiny.y else b.x))
    val index = r.int(-3, 6); val size = r.int(-2, 6); val text = arrayOf("index", "a %s b", "%s", "")[r.int(0, 4)]
    out.attempt("checkElementIndex") { Preconditions.checkElementIndex(index, size, text) }
    out.attempt("checkElementIndex") { Preconditions.checkElementIndex(index, size) }
    out.attempt("checkState") { Preconditions.checkState(index > 0, text) }
    out.attempt("checkNotNull") { Preconditions.checkNotNull(if (index > 0) text else null, "none") }
}

private fun quaternions(r: In, out: Out) {
    val p = when (r.int(0, 8)) { 0 -> Quaternion().also { it.w = 0f }; 1, 2, 3 -> r.quaternion(); else -> r.rawQuaternion() }
    val q = if (r.chance(3)) Quaternion().also { it.x = p.x; it.y = p.y; it.z = p.z; it.w = p.w } else r.rawQuaternion()
    val a = r.vector(); val b = r.vector(); val angle = r.f(200f); val t = r.fraction()
    out.q("Quaternion()", Quaternion()); out.q("Quaternion(xyzw)", Quaternion(p.x, p.y, p.z, p.w)); out.q("Quaternion(q)", Quaternion(p))
    out.q("Quaternion(axis, angle)", Quaternion(a, angle)); out.q("Quaternion(euler)", Quaternion(a)); out.q("identity", Quaternion.identity())
    out.v("rotateVector", Quaternion.rotateVector(p, a)); out.v("inverseRotateVector", Quaternion.inverseRotateVector(p, a))
    out.q("multiply", Quaternion.multiply(p, q)); out.q("add", Quaternion.add(p, q)); out.f("dot", Quaternion.dot(p, q))
    out.q("lerp", Quaternion.lerp(p, q, t)); out.q("slerp", Quaternion.slerp(p, q, t)); out.q("scaled", p.scaled(t))
    out.q("axisAngle", Quaternion.axisAngle(a, angle)); out.q("eulerAngles", Quaternion.eulerAngles(a)); out.v("getEulerAngles", p.getEulerAngles())
    out.q("rotationBetweenVectors", Quaternion.rotationBetweenVectors(a, b)); out.q("rotationBetweenVectors opposite", Quaternion.rotationBetweenVectors(a, a.negated()))
    out.q("lookRotation", Quaternion.lookRotation(a, b))
    out.b("Quaternion.equals", Quaternion.equals(p, q)); out.b("Quaternion ==", p == q); out.fixed("Quaternion == text", p.equals("x"))
    out.i("Quaternion.hashCode", p.hashCode()); out.s("Quaternion.toString", p.toString())
    out.q("inverted", p.inverted()); out.q("negated", p.negated()); out.q("normalized", p.normalized())
    val c = Quaternion().also { it.x = p.x; it.y = p.y; it.z = p.z; it.w = p.w }; out.b("normalize", c.normalize()); out.q("normalize", c)
    c.set(q); out.q("set q", c); c.set(a, angle); out.q("set axis", c); c.set(a.x, a.y, a.z, t); out.q("set xyzw", c); c.setIdentity(); out.q("setIdentity", c)
}

private fun matrices(r: In, out: Out) {
    val m = r.matrix(); val n = r.matrix(); val a = r.vector(); val s = r.vector(3f)
    if (r.chance(6)) s.x = 0f
    if (r.chance(6)) s.y = 0f
    if (r.chance(6)) s.z = 0f
    val q = Quaternion(); val v = Vector3(); val d = Matrix(FloatArray(16) { it + 0.5f })
    m.extractQuaternion(q); out.q("extractQuaternion", q)
    m.decomposeRotation(s, q); out.q("decomposeRotation quaternion", q)
    m.decomposeScale(v); out.v("decomposeScale", v)
    m.decomposeRotation(v, q); out.q("decomposeRotation own scale", q)
    m.decomposeTranslation(v); out.v("decomposeTranslation", v)
    m.decomposeRotation(s, d); out.m("decomposeRotation matrix", d)
    out.m("decomposeRotation leaves", m)
    out.v("transformPoint", m.transformPoint(a)); out.v("transformDirection", m.transformDirection(a))
    Matrix.multiply(m, n, d); out.m("multiply", d); Matrix.multiply(d, n, d); out.m("multiply in place", d)
    out.b("invert", Matrix.invert(m, d)); out.m("invert", d)
    out.b("Matrix.equals", Matrix.equals(m, if (r.chance(2)) Matrix(m.data.copyOf()) else n))
    val e = Matrix(m.data); out.m("Matrix(data)", e); e.set(n); out.m("set", e)
    e.makeTranslation(a); out.m("makeTranslation", e); e.setTranslation(s); out.m("setTranslation", e)
    val p = r.rawQuaternion(); e.makeRotation(p); out.m("makeRotation", e); out.q("makeRotation argument", p)
    e.makeScale(a); out.m("makeScale", e); e.makeScale(a.x); out.m("makeScale one", e)
    e.makeTrs(a, r.rawQuaternion(), s); out.m("makeTrs", e)
    val self = Matrix(n.data.copyOf()); self.decomposeRotation(s, self); out.m("decomposeRotation in place", self)
}

private fun rays(r: In, out: Out) {
    val center = r.vector(); val ray = r.ray(center); val hit = RayHit()
    out.v("origin", ray.getOrigin()); out.v("direction", ray.getDirection()); out.s("Ray.toString", ray.toString())
    out.v("Ray.getPoint", ray.getPoint(r.f()))
    val plane = Plane(center, r.direction()); out.v("Plane", plane.getCenter()); out.v("Plane", plane.getNormal())
    out.b("Plane.ray", plane.rayIntersection(ray, hit)); out.hit("Plane.ray", hit)
    plane.setCenter(r.vector()); plane.setNormal(r.vector()); out.b("Plane.ray", plane.rayIntersection(ray, hit)); out.hit("Plane.ray", hit)
    val set = Ray(); set.setOrigin(r.vector()); set.setDirection(r.vector()); out.v("Ray.set", set.getOrigin()); out.v("Ray.set", set.getDirection())
    val other = RayHit(); other.setDistance(r.f()); other.setPoint(r.vector()); out.hit("RayHit", other)
    hit.set(other); out.hit("RayHit.set", hit); hit.reset(); out.hit("RayHit.reset", hit)
    hit.setDirection(r.vector()); hit.setWorldDirection(r.float3()); out.v("RayHit.world", hit.getWorldDirection()); out.v("RayHit.world", other.getWorldPosition())
    val a = r.vector(3f); val b = if (r.chance(8)) Vector3(a) else r.vector(3f); val c = r.vector(3f)
    val d = when (r.int(0, 6)) { 0 -> Vector3(c); 1 -> Vector3.add(c, Vector3.subtract(b, a)); else -> r.vector(3f) }
    val (t, closest) = closestPointOnSegment(a, b, c); out.f("closestPointOnSegment", t); out.v("closestPointOnSegment", closest)
    val (first, second) = closestPointsBetweenSegments(a, b, c, d); out.v("closestPointsBetweenSegments", first); out.v("closestPointsBetweenSegments", second)
}

private fun shapes(r: In, out: Out) {
    val matrix = r.matrix(); val node = object : TransformProvider { override fun getTransformationMatrix() = matrix }
    val all = listOf(r.box(), r.box(), r.sphere(), r.sphere(), r.capsule(), r.capsule())
    val names = listOf("Box", "Box", "Sphere", "Sphere", "Capsule", "Capsule")
    for ((k, shape) in all.withIndex()) {
        val name = names[k]
        out.shape(name, shape)
        val hit = RayHit()
        repeat(2) {
            val center = when (shape) { is Box -> shape.getCenter(); is Sphere -> shape.getCenter(); is Capsule -> shape.getCenter(); else -> Vector3() }
            out.b("$name.ray", shape.rayIntersection(r.ray(center), hit)); out.hit("$name.ray", hit)
        }
        for ((l, other) in all.withIndex()) if (l > k || l == k - 1) out.b("$name/${names[l]}", shape.shapeIntersection(other))
        out.b("$name.box", shape.boxIntersection(all[0] as Box)); out.b("$name.sphere", shape.sphereIntersection(all[2] as Sphere))
        out.shape("$name.makeCopy", shape.makeCopy())
        val moved = shape.transform(node)
        out.shape("$name.transform", moved); out.b("$name.transform/$name", moved.shapeIntersection(all[k xor 1]))
        out.b("$name.transform.ray", moved.rayIntersection(r.ray((all[0] as Box).getCenter()), hit)); out.hit("$name.transform.ray", hit)
        // A capsule does not give its rotation: the second transform shows what the first one kept.
        out.shape("$name.transform twice", moved.transform(node))
        // Rarely a shape of another type: the SDK then writes a warning, and too many choke the browser.
        val target = all[if (r.chance(500)) r.int(0, all.size) else k xor 1].makeCopy()
        out.attempt("$name.transform into") { shape.transform(node, target) }; out.shape("$name.transform into", target)
        out.attempt("$name.transform into itself") { shape.transform(node, shape) }; out.shape("$name after all", shape)
        out.i("$name change id", shape.getId().get()); out.fixed("$name id empty", shape.getId().isEmpty())
        out.b("$name id changed", shape.getId().checkChanged(r.int(0, 10)))
    }
    val box = Box(); out.shape("Box()", box); box.setCenter(r.vector()); box.setSize(r.vector()); box.setRotation(r.rawQuaternion()); out.shape("Box set", box)
    val hit = RayHit(); out.b("Box.ray grazing", Box(Vector3.one(), Vector3(0.5f, 0.5f, 0.5f)).rayIntersection(r.grazingRay(), hit)); out.hit("Box.ray grazing", hit)
    out.shape("Sphere()", Sphere()); out.shape("Capsule()", Capsule(r.size(), r.size()))
}

private fun responses(r: In, out: Out) {
    val a = r.sphere(); val b = if (r.chance(10)) Sphere(r.size(2f), a.getCenter()) else r.sphere(); val velocity = r.vector()
    fun Out.response(label: String, c: CollisionResult) {
        b(label, c.collided); v(label, c.normal); f(label, c.penetrationDepth); v(label, c.contactPoint); v(label, c.bounceDirection)
    }
    out.response("sphereSphereResponse", sphereSphereResponse(a, b, velocity)); out.response("sphereSphereResponse", sphereSphereResponse(a, b))
    val normal = r.direction().normalized(); val distance = r.f()
    out.response("spherePlaneResponse", spherePlaneResponse(a, normal, distance, velocity)); out.response("spherePlaneResponse", spherePlaneResponse(a, normal, distance))
    out.v("separationVector", separationVector(a, b)); out.v("reflect", reflect(velocity, normal))
}

private fun meshes(r: In, out: Out) {
    val flat = r.chance(4); val spread = r.vector(5f)
    fun near(c: Vector3, s: Float) = Vector3(c.x + r.f(s), if (flat) 1f else c.y + r.f(s), c.z + r.f(s))
    val triangles = List(r.int(0, 70)) {
        val c = r.vector(5f); val s = if (r.chance(3)) 3f else 0.4f
        MeshCollider.Triangle(near(c, s), near(c, s), near(c, s))
    }
    for (t in triangles) { out.box("Triangle.aabb", t.aabb()); out.v("Triangle.normal", t.normal()); out.v("Triangle.centroid", t.centroid()) }
    out.attempt("AABB.fromTriangles") { out.box("AABB.fromTriangles", AABB.fromTriangles(triangles)) }
    fun Out.mesh(label: String, h: MeshCollider.MeshHitResult) {
        b(label, h.hit); f(label, h.distance); i(label, h.triangleIndex); v(label, h.point); v(label, h.normal); f(label, h.u); f(label, h.v)
    }
    fun aabb(): AABB { val p = r.vector(); val e = r.vector(2f); return AABB(Vector3.min(p, Vector3.add(p, e)), Vector3.max(p, Vector3.add(p, e))) }
    out.attempt("Octree") {
        val octree = Octree.fromTriangles(triangles, r.int(0, 7))
        val small = Octree(aabb().union(aabb()), maxObjectsPerNode = r.int(1, 4), maxDepth = r.int(0, 5))
        repeat(20) { val box = aabb(); small.insert(box, it); out.i("Octree.insert", small.objectCount) }
        for (tree in listOf(octree, small)) {
            out.i("Octree.objectCount", tree.objectCount); out.b("Octree.isSubdivided", tree.isSubdivided)
            repeat(6) {
                val ray = r.ray(spread); val region = aabb()
                // The order of the answers counts too: it decides between two triangles at the same distance.
                tree.queryRay(ray).forEach { out.i("Octree.queryRay", it) }; tree.query(region).forEach { out.i("Octree.query", it) }
                out.s("Octree sink", tree.queryRay(ray, mutableListOf(7)).toString() + tree.query(region, mutableListOf(7)))
                if (tree === octree) {
                    out.mesh("rayMeshIntersection", MeshCollider.rayMeshIntersection(ray, triangles))
                    out.mesh("acceleratedRayMeshIntersection", acceleratedRayMeshIntersection(ray, triangles, tree))
                }
            }
            tree.clear(); out.i("Octree.clear", tree.objectCount); out.fixed("Octree.cleared", tree.isSubdivided)
        }
    }
    val a = aabb(); val b = if (r.chance(2)) aabb() else AABB(a.center, Vector3.add(a.center, r.vector()))
    out.box("AABB.union", a.union(b)); out.v("AABB.size", a.size); out.v("AABB.center", a.center)
    out.b("AABB.intersects", a.intersects(b)); out.b("AABB.contains", a.contains(r.vector()) || a.contains(a.center))
    out.b("AABB.ray grazing", AABB(Vector3.zero(), Vector3.one()).rayIntersection(r.grazingRay()))
    out.b("AABB.ray", a.rayIntersection(r.ray(a.center))); out.b("AABB.ray", a.rayIntersection(Ray(r.vector(), r.direction())))
}

// --- Physics ---

private fun Out.state(label: String, s: PhysicsState) {
    v(label, s.position); v(label, s.velocity)
    if (label == "simulateStep") b("$label asleep", s.isAsleep) else fixed("$label asleep", s.isAsleep)
    f(label, s.floorY); f(label, s.radius); f(label, s.restitution); v(label, s.gravity)
}

private fun physics(r: In, out: Out) {
    val gravity = when (r.int(0, 4)) { 0 -> r.float3(); 1 -> Float3(); else -> Float3(0f, -9.8f, 0f) }
    var state = PhysicsState(r.float3(), r.float3(), if (r.chance(3)) 0f else r.fraction(), r.f(1f), r.size(1f), r.chance(10), gravity)
    val step = r.f(0.08f); val impulse = r.float3()
    out.state("applyImpulse", applyImpulse(state, impulse))
    val floor = if (r.chance(2)) null else r.f(1f)
    var moving = state
    repeat(8) {
        val before = moving
        moving = simulateStep(moving, step) { x, y, z, radius ->
            out.v("floorLookup", Float3(x, y, z)); out.f("floorLookup", radius)
            if (it % 3 == 2) null else floor
        }
        out.state("simulateStep on a surface", moving); out.state("simulateStep leaves its input", before)
    }
    repeat(24) {
        val before = state
        state = simulateStep(state, 0.02f + step * 0.2f); out.state("simulateStep", state); out.state("simulateStep leaves its input", before)
    }
    out.state("PhysicsState()", simulateStep(PhysicsState(), step))
}

private fun pendulum(r: In, out: Out) {
    fun link() = DoublePendulumLink(if (r.chance(8)) 0f else r.size(2f), if (r.chance(8)) 0f else r.size(2f), r.f(4f), r.f(4f))
    var state = DoublePendulumState(link(), link(), r.float3(), r.size(10f), if (r.chance(2)) 0f else r.fraction())
    val step = r.f(0.05f)
    repeat(12) {
        state = DoublePendulum.step(state, step)
        for (l in listOf(state.link1, state.link2)) { out.f("length", l.length); out.f("mass", l.mass); out.f("angle", l.angle); out.f("speed", l.angularVelocity) }
        out.v("joint", state.joint); out.v("tip", state.tip); out.f("totalEnergy", state.totalEnergy)
    }
}

// --- Animation ---

private val easing = with(Easing) {
    listOf(
        Linear, EaseIn, EaseOut, EaseInOut, EaseInQuad, EaseOutQuad, EaseInOutQuad, EaseInQuart, EaseOutQuart, EaseInQuint, EaseOutQuint,
        EaseInExpo, EaseOutExpo, EaseInSine, EaseOutSine, EaseInOutSine, EaseInCirc, EaseOutCirc, EaseInBack, EaseOutBack,
        EaseInElastic, EaseOutElastic, EaseInBounce, EaseOutBounce
    )
}

private fun easings(r: In, out: Out) {
    val t = r.fraction(); val odd = r.f(2f)
    easing.forEachIndexed { k, ease -> out.f("easing $k", ease(t)); out.f("easing $k", ease(odd)) }
    out.f("cubicBezier", Easing.cubicBezier(r.f(1f), r.f(1f), r.f(1f), r.f(1f))(t)); out.f("spring", Easing.spring(r.fraction(), r.size(500f))(t)); out.f("spring", Easing.spring()(t))
    out.f("lerp", lerp(r.f(), r.f(), t))
    val f = lerp(Float4(r.f(), r.f(), r.f(), r.f()), Float4(r.f(), r.f(), r.f(), r.f()), t); out.f("lerp", f.x); out.f("lerp", f.y); out.f("lerp", f.z); out.f("lerp", f.w)
    val a = r.unitTurn(); val b = when (r.int(0, 4)) { 0 -> dev.romainguy.kotlin.math.normalize(Turn(a.x + r.f(0.02f), a.y, a.z, a.w)); 1 -> Turn(-a.x, -a.y, -a.z, -a.w); else -> r.unitTurn() }
    out.q("slerp", slerp(a, b, t)); out.q("slerp raw", slerp(r.turn(), r.turn(), t)); out.q("slerp self", slerp(a, a, t))
}

private fun keyframes(r: In, out: Out) {
    out.attempt("KeyframeTrack") {
        val track = KeyframeTrack(List(r.int(0, 6)) { Keyframe(if (r.chance(8)) r.f(2f) else r.int(0, 5) * 0.5f, r.f(), easing[r.int(0, easing.size)]) })
        out.f("duration", track.duration)
        track.keyframes.forEach { out.f("keyframe", it.time); out.f("keyframe", it.value) }
        repeat(6) { out.f("evaluate", track.evaluate(if (r.chance(3)) r.int(-1, 6) * 0.5f else r.f(3f))) }
        var state = KeyframeAnimationState(track, if (r.chance(3)) 0f else r.f(3f), if (r.chance(2)) 1f else r.f(2f), r.chance(2), !r.chance(8))
        val step = r.f(0.7f)
        repeat(8) {
            state = advanceKeyframeAnimation(state, step)
            out.f("elapsed", state.elapsedSeconds); out.f("value", state.value); out.b("isRunning", state.isRunning); out.b("isFinished", state.isFinished); out.b("loop", state.loop); out.f("speed", state.speed)
        }
    }
    val duration = r.size(4f); val now = r.int(0, 2_000_000_000).toLong() * r.int(1, 8)
    val frame = computeAnimationFrame(r.int(0, 2_000_000_000).toLong(), now, r.f(2f), duration, r.chance(2))
    out.f("animationTime", frame.animationTime); out.b("finished", frame.finished)
    out.f("scaleToFitUnits", scaleToFitUnits(r.size(), r.size(), r.size(), r.size()))
}

private fun sequences(r: In, out: Out) {
    out.attempt("animationSequence") {
        val sequence = animationSequence {
            loop = r.chance(2)
            repeat(r.int(0, 6)) {
                val duration = if (r.chance(8)) r.f(1f) else r.int(0, 4) * 0.25f
                if (r.chance(4)) delay(duration) else step(r.f(), r.f(), duration, easing[r.int(0, easing.size)])
            }
        }
        out.f("totalDuration", sequence.totalDuration); out.b("sequence loop", sequence.loop); out.i("steps", sequence.steps.size)
        sequence.steps.forEach { out.f("step", it.startValue); out.f("step", it.endValue); out.f("step", it.durationSeconds) }
        repeat(6) { out.f("evaluate", sequence.evaluate(if (r.chance(2)) r.int(-2, 12) * 0.25f else r.f(3f))) }
        var state = SequenceState(sequence, if (r.chance(2)) 0f else r.f(3f), !r.chance(8))
        val step = r.f(0.5f)
        repeat(8) {
            state = advanceSequence(state, step)
            out.f("elapsed", state.elapsedSeconds); out.f("value", state.value); out.i("currentStepIndex", state.currentStepIndex)
            out.b("isRunning", state.isRunning); out.b("isFinished", state.isFinished)
        }
    }
}

private fun springs(r: In, out: Out) {
    out.attempt("SpringAnimator") {
        val config = when (r.int(0, 6)) {
            0 -> SpringConfig.BOUNCY; 1 -> SpringConfig.SMOOTH; 2 -> SpringConfig.STIFF
            else -> SpringConfig(r.f(400f).let { if (r.chance(4)) it else kotlin.math.abs(it) }, if (r.chance(3)) 1f else r.f(2f).let { if (r.chance(4)) it else kotlin.math.abs(it) }, r.f(10f))
        }
        val spring = SpringAnimator(config, if (r.chance(2)) 0.001f else r.size(0.1f)); val step = if (r.chance(8)) r.f(0.1f) else r.size(0.05f)
        repeat(30) { out.f("update", spring.update(step)); out.f("value", spring.value); out.b("isSettled", spring.isSettled) }
        spring.reset(); out.f("reset", spring.value); out.f("reset", spring.update(step))
    }
}

private fun smoothing(r: In, out: Out) {
    fun placed() = translation(r.float3()) * rotation(r.unitTurn()) * scale(Float3(r.size() + 0.1f, r.size() + 0.1f, r.size() + 0.1f))
    val step = r.size(0.2f).toDouble()
    var state = SmoothTransformState(placed(), null, r.size(20f), if (r.chance(2)) 0.001f else r.size(0.1f))
    if (!r.chance(8)) state = setSmoothTarget(state, placed(), if (r.chance(2)) null else r.size(20f))
    repeat(10) {
        val result = updateSmoothTransform(state, step); state = result.state
        out.b("arrived", result.arrived); out.m("current", state.current); out.b("has target", state.target != null); out.f("speed", state.speed)
    }
    out.fixed("cancelled", cancelSmooth(state).target == null)
    fun target() = SmoothTransformTRSTarget(r.float3(), r.unitTurn(), r.float3())
    var trs = SmoothTransformTRSState(r.float3(), r.unitTurn(), r.float3(), null, r.size(20f), if (r.chance(2)) 0.001f else r.size(0.1f))
    if (!r.chance(8)) trs = setSmoothTarget(trs, target(), if (r.chance(2)) null else r.size(20f))
    repeat(10) {
        val result = updateSmoothTransform(trs, step); trs = result.state
        out.b("TRS arrived", result.arrived); out.v("position", trs.position); out.q("quaternion", trs.quaternion); out.v("scale", trs.scale); out.b("TRS has target", trs.target != null)
    }
    out.fixed("TRS cancelled", cancelSmooth(trs).target == null)
}

// --- Scene graph and node transforms ---

private class TestNode(override var name: String?, val log: (String) -> Unit, val frame: (TestNode) -> Unit = {}) : SceneNode {
    override var isVisible = true
    override var isHittable = true
    override var position = Float3()
    override var quaternion = Turn()
    override var rotation = Float3()
    override var scale = Float3(1f)
    override var transform = Mat4()
    override var worldPosition = Float3()
    override var worldQuaternion = Turn()
    override var worldRotation = Float3()
    override var worldScale = Float3(1f)
    override var worldTransform = Mat4()
    override var parent: SceneNode? = null
    val children = LinkedHashSet<SceneNode>()
    override val childNodes: Set<SceneNode> get() = children
    override fun addChildNode(node: SceneNode) { children.add(node); (node as TestNode).parent = this }
    override fun removeChildNode(node: SceneNode) { children.remove(node); (node as TestNode).parent = null }
    override fun lookAt(targetWorldPosition: Float3, upDirection: Float3) = Unit
    override fun lookTowards(lookDirection: Float3, upDirection: Float3) = Unit
    override fun onAddedToScene() = log("added $name")
    override fun onRemovedFromScene() = log("removed $name")
    override fun onFrame(deltaTime: Float) { log("frame $name $deltaTime"); frame(this) }
    override fun destroy() = Unit
}

private fun sceneGraph(r: In, out: Out) {
    val graph = SceneGraph(); val nodes = ArrayList<TestNode>(); val log: (String) -> Unit = { out.s("event", it) }
    repeat(r.int(0, 12)) { k ->
        // Some nodes change the tree while a frame is being dispatched.
        val kind = r.int(0, 24)
        val node = TestNode("n${k % 5}#$k", log) { self ->
            when (kind) {
                0 -> if (self.children.size < 4) graph.addNode(TestNode("late${self.children.size}", log), self)
                1 -> graph.addNode(TestNode("root", log))
                2 -> self.children.firstOrNull()?.let { graph.removeNode(it) }
                3 -> nodes.lastOrNull()?.let { graph.removeNode(it) }
            }
        }
        graph.addNode(node, if (nodes.isEmpty() || r.chance(3)) null else nodes[r.int(0, nodes.size)]); nodes += node
        when (r.int(0, 4)) { 0 -> graph.setCollisionShape(node, r.box()); 1 -> graph.setCollisionShape(node, r.sphere()); 2 -> graph.setCollisionShape(node, r.capsule()) }
        node.isVisible = !r.chance(6); node.isHittable = !r.chance(6)
    }
    val prefix = "n${r.int(0, 6)}"
    fun find() {
        // The order of the calls is part of the behavior, not only the answer.
        out.b("findNode", graph.findNode { log("asked ${it.name}"); it.name!!.startsWith(prefix) }.also { out.s("findNode", it?.name) } != null)
        out.s("findAllNodes", graph.findAllNodes { log("asked ${it.name}"); it.name!!.startsWith(prefix) }.joinToString { it.name!! })
        repeat(2) {
            val hits = graph.hitTest(r.ray(Vector3())); out.b("hitTest", hits.isNotEmpty())
            hits.forEach { out.s("hitTest", it.node.name); out.f("hitTest", it.distance); out.v("hitTest", it.point) }
        }
    }
    find()
    repeat(2) { out.attempt("dispatchFrame") { graph.dispatchFrame(0.016f) } }
    if (nodes.isNotEmpty()) { graph.removeCollisionShape(nodes[r.int(0, nodes.size)]); graph.removeNode(nodes[r.int(0, nodes.size)]) }
    find(); out.s("rootNodes", graph.rootNodes.joinToString { it.name!! })
}

private fun nodeTransforms(r: In, out: Out) {
    val parent = translation(r.float3()) * rotation(r.unitTurn()) * scale(r.float3()); val child = translation(r.float3()) * rotation(r.unitTurn()) * scale(r.float3())
    val a = r.unitTurn(); val b = r.unitTurn(); val p = r.float3()
    out.v("getLocalPosition", NodeTransform.getLocalPosition(parent, p)); out.v("getWorldPosition", NodeTransform.getWorldPosition(parent, p))
    out.q("getLocalQuaternion", NodeTransform.getLocalQuaternion(a, b)); out.q("getWorldQuaternion", NodeTransform.getWorldQuaternion(a, b))
    out.v("getLocalRotation", NodeTransform.getLocalRotation(a, p)); out.v("getWorldRotation", NodeTransform.getWorldRotation(a, p))
    out.m("getLocalTransform", NodeTransform.getLocalTransform(parent, child)); out.m("getWorldTransform", NodeTransform.getWorldTransform(parent, child))
}
