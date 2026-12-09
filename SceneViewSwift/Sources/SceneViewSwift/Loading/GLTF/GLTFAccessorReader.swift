import Foundation
import simd

/// Reads glTF accessors into flat Swift arrays.
///
/// Handles every component type (`BYTE` … `FLOAT`), the `normalized` flag, interleaved
/// buffer views (`byteStride`), accessors with no buffer view (all zeros, as the spec
/// says) and sparse accessors (a dense base patched by index/value pairs). Every read
/// is bounds-checked: a file that lies about its sizes throws
/// ``ModelLoadingError/malformed(reason:)`` instead of reading past a buffer.
struct GLTFAccessorReader {

    let document: GLTFDocument

    /// Upper bound on `count × components` for one accessor (64 Mi values, 256 MB of
    /// floats). A view-less or sparse accessor is legal and filled with zeros, so its
    /// `count` is not bounded by any buffer: without this cap a two-line file could ask
    /// for terabytes.
    static let maxValues = 1 << 26

    enum ComponentType: Int {
        case byte = 5120, unsignedByte = 5121, short = 5122, unsignedShort = 5123
        case unsignedInt = 5125, float = 5126

        var size: Int {
            switch self {
            case .byte, .unsignedByte: return 1
            case .short, .unsignedShort: return 2
            case .unsignedInt, .float: return 4
            }
        }
    }

    static func componentCount(of type: String) -> Int? {
        switch type {
        case "SCALAR": return 1
        case "VEC2": return 2
        case "VEC3": return 3
        case "VEC4": return 4
        case "MAT2": return 4
        case "MAT3": return 9
        case "MAT4": return 16
        default: return nil
        }
    }

    // MARK: - Public reads

    /// Every element of an accessor as floats, flattened — `count × components` values.
    /// Normalized integers map to `0…1` / `-1…1`; non-normalized integers keep their value.
    func floats(_ index: Int) throws -> (values: [Float], components: Int) {
        let accessor = try self.accessor(index)
        guard let components = Self.componentCount(of: accessor.type),
              let type = ComponentType(rawValue: accessor.componentType) else {
            throw ModelLoadingError.malformed(reason: "accessor \(index) has an unknown type")
        }
        let normalized = accessor.normalized ?? false
        let total = try Self.valueCount(accessor.count, components: components, accessorIndex: index)

        // Every span is validated before anything is allocated.
        let dense = try accessor.bufferView.map {
            try span(view: $0, byteOffset: accessor.byteOffset ?? 0, count: accessor.count,
                     components: components, type: type, accessorIndex: index)
        }
        var sparseSpans: (indices: Span, values: Span)?
        if let sparse = accessor.sparse, sparse.count != 0 {
            guard sparse.count > 0, sparse.count <= accessor.count else {
                throw ModelLoadingError.malformed(reason: "accessor \(index) has an invalid sparse count \(sparse.count)")
            }
            let indexType = try Self.indexType(sparse.indices.componentType, accessorIndex: index)
            sparseSpans = (
                try span(view: sparse.indices.bufferView, byteOffset: sparse.indices.byteOffset ?? 0,
                         count: sparse.count, components: 1, type: indexType, accessorIndex: index),
                try span(view: sparse.values.bufferView, byteOffset: sparse.values.byteOffset ?? 0,
                         count: sparse.count, components: components, type: type, accessorIndex: index,
                         packed: true)
            )
        }

        var values = [Float](repeating: 0, count: total)
        if let dense {
            forEachComponent(dense) { element, component, raw in
                values[element * components + component] = Self.decode(raw, type: type, normalized: normalized)
            }
        }
        if let sparseSpans {
            var targets = [UInt32](repeating: 0, count: sparseSpans.indices.count)
            forEachComponent(sparseSpans.indices) { element, _, raw in targets[element] = raw.integer }
            forEachComponent(sparseSpans.values) { element, component, raw in
                let target = Int(targets[element])
                guard target < accessor.count else { return }
                values[target * components + component] = Self.decode(raw, type: type, normalized: normalized)
            }
        }
        return (values, components)
    }

    /// An accessor as `SIMD2`s; throws when it is not `VEC2`.
    func vec2(_ index: Int) throws -> [SIMD2<Float>] {
        let (v, c) = try floats(index)
        guard c == 2 else { throw typeMismatch(index, expected: "VEC2") }
        return stride(from: 0, to: v.count, by: 2).map { SIMD2(v[$0], v[$0 + 1]) }
    }

    /// An accessor as `SIMD3`s; throws when it is not `VEC3`.
    func vec3(_ index: Int) throws -> [SIMD3<Float>] {
        let (v, c) = try floats(index)
        guard c == 3 else { throw typeMismatch(index, expected: "VEC3") }
        return stride(from: 0, to: v.count, by: 3).map { SIMD3(v[$0], v[$0 + 1], v[$0 + 2]) }
    }

    /// An accessor as `SIMD4`s. A `VEC3` colour is widened with alpha 1.
    func vec4(_ index: Int, widenVec3: Bool = false) throws -> [SIMD4<Float>] {
        let (v, c) = try floats(index)
        if c == 3, widenVec3 {
            return stride(from: 0, to: v.count, by: 3).map { SIMD4(v[$0], v[$0 + 1], v[$0 + 2], 1) }
        }
        guard c == 4 else { throw typeMismatch(index, expected: "VEC4") }
        return stride(from: 0, to: v.count, by: 4).map { SIMD4(v[$0], v[$0 + 1], v[$0 + 2], v[$0 + 3]) }
    }

    /// A `MAT4` accessor — glTF matrices are column-major, like `simd_float4x4`.
    func matrices(_ index: Int) throws -> [simd_float4x4] {
        let (v, c) = try floats(index)
        guard c == 16 else { throw typeMismatch(index, expected: "MAT4") }
        return stride(from: 0, to: v.count, by: 16).map { o in
            simd_float4x4(
                SIMD4(v[o], v[o + 1], v[o + 2], v[o + 3]),
                SIMD4(v[o + 4], v[o + 5], v[o + 6], v[o + 7]),
                SIMD4(v[o + 8], v[o + 9], v[o + 10], v[o + 11]),
                SIMD4(v[o + 12], v[o + 13], v[o + 14], v[o + 15])
            )
        }
    }

    /// An index accessor (`SCALAR` of an unsigned integer type) as `UInt32`s.
    func indices(_ index: Int) throws -> [UInt32] {
        let accessor = try self.accessor(index)
        guard accessor.type == "SCALAR" else { throw typeMismatch(index, expected: "SCALAR") }
        _ = try Self.indexType(accessor.componentType, accessorIndex: index)
        let total = try Self.valueCount(accessor.count, components: 1, accessorIndex: index)
        var targets: [UInt32] = []
        var replacements: [UInt32] = []
        if let sparse = accessor.sparse, sparse.count != 0 {
            guard sparse.count > 0, sparse.count <= accessor.count else {
                throw ModelLoadingError.malformed(reason: "accessor \(index) has an invalid sparse count \(sparse.count)")
            }
            targets = try integers(
                view: sparse.indices.bufferView, byteOffset: sparse.indices.byteOffset ?? 0,
                count: sparse.count, componentTypeRaw: sparse.indices.componentType,
                accessorIndex: index, packed: true
            )
            guard targets.allSatisfy({ Int($0) < accessor.count }) else {
                throw ModelLoadingError.malformed(reason: "accessor \(index) has an out-of-range sparse target")
            }
            replacements = try integers(
                view: sparse.values.bufferView, byteOffset: sparse.values.byteOffset ?? 0,
                count: sparse.count, componentTypeRaw: accessor.componentType,
                accessorIndex: index, packed: true
            )
        }
        var values: [UInt32]
        if let view = accessor.bufferView {
            values = try integers(
                view: view, byteOffset: accessor.byteOffset ?? 0, count: accessor.count,
                componentTypeRaw: accessor.componentType, accessorIndex: index
            )
        } else {
            values = [UInt32](repeating: 0, count: total)
        }
        // Keep indices integral, including sparse patches: Float rounds UInt32.max to 2^32.
        for (target, replacement) in zip(targets, replacements) {
            values[Int(target)] = replacement
        }
        return values
    }

    /// Element count of an accessor, without reading it.
    func count(_ index: Int) throws -> Int { try accessor(index).count }

    // MARK: - Internals

    private func accessor(_ index: Int) throws -> GLTFAccessorDef {
        guard let accessor = document.root.accessors?[safe: index] else {
            throw ModelLoadingError.malformed(reason: "accessor \(index) does not exist")
        }
        return accessor
    }

    private func typeMismatch(_ index: Int, expected: String) -> ModelLoadingError {
        .malformed(reason: "accessor \(index) is not \(expected)")
    }

    /// `count × components`, refusing a negative count, an overflow and anything over
    /// ``maxValues``.
    static func valueCount(_ count: Int, components: Int, accessorIndex: Int) throws -> Int {
        let (total, overflow) = count.multipliedReportingOverflow(by: components)
        guard count >= 0, !overflow, total <= maxValues else {
            throw ModelLoadingError.malformed(reason: "accessor \(accessorIndex) has an invalid count \(count)")
        }
        return total
    }

    private static func indexType(_ raw: Int, accessorIndex: Int) throws -> ComponentType {
        guard let type = ComponentType(rawValue: raw),
              type == .unsignedByte || type == .unsignedShort || type == .unsignedInt else {
            throw ModelLoadingError.malformed(reason: "accessor \(accessorIndex): indices must be unsigned integers")
        }
        return type
    }

    private func integers(
        view: Int, byteOffset: Int, count: Int, componentTypeRaw: Int, accessorIndex: Int,
        packed: Bool = false
    ) throws -> [UInt32] {
        let type = try Self.indexType(componentTypeRaw, accessorIndex: accessorIndex)
        let total = try Self.valueCount(count, components: 1, accessorIndex: accessorIndex)
        let span = try span(view: view, byteOffset: byteOffset, count: count, components: 1,
                            type: type, accessorIndex: accessorIndex, packed: packed)
        var out = [UInt32](repeating: 0, count: total)
        forEachComponent(span) { element, _, raw in out[element] = raw.integer }
        return out
    }

    /// One raw component, before normalization.
    private enum Raw {
        case int(Int32), uint(UInt32), float(Float)
        var integer: UInt32 {
            switch self {
            case .int(let v): return UInt32(max(v, 0))
            case .uint(let v): return v
            case .float(let v): return UInt32(max(v, 0))
            }
        }
    }

    private static func decode(_ raw: Raw, type: ComponentType, normalized: Bool) -> Float {
        switch raw {
        case .float(let v):
            return v
        case .int(let v):
            guard normalized else { return Float(v) }
            switch type {
            case .byte: return max(Float(v) / 127, -1)
            case .short: return max(Float(v) / 32767, -1)
            default: return Float(v)
            }
        case .uint(let v):
            guard normalized else { return Float(v) }
            switch type {
            case .unsignedByte: return Float(v) / 255
            case .unsignedShort: return Float(v) / 65535
            case .unsignedInt: return Float(Double(v) / 4_294_967_295)
            default: return Float(v)
            }
        }
    }

    /// A validated run of `count` elements inside one buffer: every offset the walk will
    /// read is known to lie inside both the buffer view and the buffer.
    private struct Span {
        let buffer: Data
        let first: Int
        let stride: Int
        let count: Int
        let components: Int
        let type: ComponentType
        let isMatrix: Bool
        let rows: Int
        let columnStride: Int
    }

    /// Validates `count` elements of `components` components in a buffer view.
    ///
    /// `packed` ignores the view's `byteStride` — sparse value arrays are always tightly
    /// packed. Matrix columns of 1- and 2-byte types are padded to 4 bytes per the spec;
    /// that padding is honoured for `MAT3` (`MAT2` of bytes is not used by any attribute).
    /// All arithmetic on file-supplied sizes is overflow-checked.
    private func span(
        view viewIndex: Int, byteOffset: Int, count: Int, components: Int, type: ComponentType,
        accessorIndex: Int, packed: Bool = false
    ) throws -> Span {
        func overrun() -> ModelLoadingError {
            .malformed(reason: "accessor \(accessorIndex) overruns its bufferView")
        }
        _ = try Self.valueCount(count, components: components, accessorIndex: accessorIndex)
        guard let view = document.root.bufferViews?[safe: viewIndex],
              let buffer = document.buffers[safe: view.buffer] else {
            throw ModelLoadingError.malformed(reason: "accessor \(accessorIndex) points at a missing bufferView")
        }
        let size = type.size
        // MAT3 columns of 1- and 2-byte components are padded to 4 bytes (spec 3.6.2.4).
        let isMatrix = components == 9 && size < 4
        let rows = isMatrix ? 3 : components
        let columnStride = isMatrix ? ((3 * size + 3) / 4) * 4 : components * size
        let elementSize = isMatrix ? columnStride * 3 : components * size
        let stride = packed ? elementSize : (view.byteStride ?? elementSize)

        let viewStart = view.byteOffset ?? 0
        let viewLength = view.byteLength
        guard viewStart >= 0, viewLength >= 0, byteOffset >= 0, stride > 0 else { throw overrun() }
        let (viewEnd, o1) = viewStart.addingReportingOverflow(viewLength)
        let (first, o2) = viewStart.addingReportingOverflow(byteOffset)
        guard !o1, !o2, viewEnd <= buffer.count else { throw overrun() }
        if count > 0 {
            let (body, o3) = stride.multipliedReportingOverflow(by: count - 1)
            let (lastStart, o4) = first.addingReportingOverflow(body)
            let (last, o5) = lastStart.addingReportingOverflow(elementSize)
            guard !o3, !o4, !o5, last <= viewEnd else { throw overrun() }
        }
        return Span(
            buffer: buffer, first: first, stride: stride, count: count, components: components,
            type: type, isMatrix: isMatrix, rows: rows, columnStride: columnStride
        )
    }

    /// Reads every component of a validated span.
    private func forEachComponent(_ span: Span, _ body: (Int, Int, Raw) -> Void) {
        let (buffer, first, stride, count, components, type) =
            (span.buffer, span.first, span.stride, span.count, span.components, span.type)
        let (isMatrix, rows, columnStride, size) = (span.isMatrix, span.rows, span.columnStride, type.size)
        guard count > 0 else { return }

        // Offsets are relative to the buffer's first byte, including for a GLB BIN slice.
        buffer.withUnsafeBytes { raw in
            for element in 0..<count {
                let base = first + element * stride
                for component in 0..<components {
                    let offset: Int
                    if isMatrix {
                        offset = base + (component / rows) * columnStride + (component % rows) * size
                    } else {
                        offset = base + component * size
                    }
                    let value: Raw
                    switch type {
                    case .byte: value = .int(Int32(raw.loadUnaligned(fromByteOffset: offset, as: Int8.self)))
                    case .unsignedByte: value = .uint(UInt32(raw.loadUnaligned(fromByteOffset: offset, as: UInt8.self)))
                    case .short: value = .int(Int32(Int16(littleEndian: raw.loadUnaligned(fromByteOffset: offset, as: Int16.self))))
                    case .unsignedShort: value = .uint(UInt32(UInt16(littleEndian: raw.loadUnaligned(fromByteOffset: offset, as: UInt16.self))))
                    case .unsignedInt: value = .uint(UInt32(littleEndian: raw.loadUnaligned(fromByteOffset: offset, as: UInt32.self)))
                    case .float:
                        value = .float(Float(bitPattern: UInt32(littleEndian: raw.loadUnaligned(fromByteOffset: offset, as: UInt32.self))))
                    }
                    body(element, component, value)
                }
            }
        }
    }
}
