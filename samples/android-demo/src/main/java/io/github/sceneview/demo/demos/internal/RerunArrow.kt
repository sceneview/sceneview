package io.github.sceneview.demo.demos.internal

import io.github.sceneview.demo.demos.internal.RerunFlatBuffer.Node
import io.github.sceneview.demo.demos.internal.RerunFlatBuffer.Slot
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/*
 * A minimal Arrow IPC stream encoder for `.rrd` chunks and the footer's chunk index: the handful
 * of column types Rerun components and manifests use, nulls only where a struct or an index
 * column needs them, no dictionaries, no compression.
 * Spec: https://arrow.apache.org/docs/format/Columnar.html (IPC streaming format, metadata
 * version V5, flatbuffers `Schema.fbs` / `Message.fbs`). The iOS demo's `RerunRRDArrow.swift`.
 */

/**
 * An Arrow logical type, restricted to what the `.rrd` writer emits: its [id] in the `Type` union
 * of Arrow's `Schema.fbs`, its type table's [parameters] by field index, and its child fields.
 */
internal sealed class RerunArrowType(
    val id: Int,
    val parameters: Map<Int, Slot.Scalar> = emptyMap(),
    val children: List<RerunArrowField> = emptyList(),
) {
    sealed class Integer(bits: Int, signed: Boolean) :
        RerunArrowType(2, mapOf(0 to Slot.I32(bits), 1 to Slot.Bool(signed)))

    data object UInt8 : Integer(8, signed = false)
    data object UInt32 : Integer(32, signed = false)

    /** `uint64`: the footer's row counts, byte offsets and byte sizes. */
    data object UInt64 : Integer(64, signed = false)

    /** `int64`: Rerun's type for a sequence timeline (a blueprint's `blueprint` index). */
    data object Int64 : Integer(64, signed = true)

    data object Float32 : RerunArrowType(3, mapOf(0 to Slot.I16(1))) // Precision.SINGLE
    data object Utf8 : RerunArrowType(5)

    /** `bool`, bit-packed: the footer's "is static" flags. */
    data object Bool : RerunArrowType(6)
    data class ListOf(val item: RerunArrowField) : RerunArrowType(12, children = listOf(item))
    data class Struct(val fields: List<RerunArrowField>) : RerunArrowType(13, children = fields)
    data class FixedSizeBinary(val width: Int) : RerunArrowType(15, mapOf(0 to Slot.I32(width)))
    data class FixedSizeList(val item: RerunArrowField, val size: Int) :
        RerunArrowType(16, mapOf(0 to Slot.I32(size)), listOf(item))

    /** `duration[ns]`: Rerun's type for a duration timeline. */
    data object DurationNanoseconds : RerunArrowType(18, mapOf(0 to Slot.I16(3))) // TimeUnit.NANOSECOND
}

/** An Arrow field: name, type, nullability and key/value metadata. */
internal data class RerunArrowField(
    val name: String,
    val type: RerunArrowType,
    val nullable: Boolean,
    val metadata: Map<String, String> = emptyMap(),
) {
    companion object {
        /** The conventional `item` child of a list type. */
        fun item(type: RerunArrowType, nullable: Boolean) = RerunArrowField("item", type, nullable)
    }
}

/**
 * One Arrow array's physical layout: its buffers in IPC order (validity first) and its children,
 * depth-first — exactly what a record batch's `nodes` and `buffers` describe.
 */
internal class RerunArrowArray(
    val length: Int,
    val buffers: List<ByteArray>,
    val children: List<RerunArrowArray> = emptyList(),
    val nullCount: Int = 0,
) {
    companion object {
        private val NONE = ByteArray(0)

        // The rows of a column, end to end: primitive arrays, because a dense cloud has millions of values.

        fun floats(rows: List<FloatArray>): RerunArrowArray {
            val count = rows.sumOf { it.size }
            return RerunArrowArray(count, listOf(NONE, le(count * 4) { b -> rows.forEach { it.forEach(b::putFloat) } }))
        }

        /** `uint32` values, stored as their bit patterns. */
        fun uint32s(rows: List<IntArray>): RerunArrowArray {
            val count = rows.sumOf { it.size }
            return RerunArrowArray(count, listOf(NONE, le(count * 4) { b -> rows.forEach { it.forEach(b::putInt) } }))
        }

        fun uint8s(rows: List<ByteArray>): RerunArrowArray {
            val count = rows.sumOf { it.size }
            return RerunArrowArray(count, listOf(NONE, le(count) { b -> rows.forEach(b::put) }))
        }

        fun int64s(values: LongArray) =
            RerunArrowArray(values.size, listOf(NONE, le(values.size * 8) { b -> values.forEach { b.putLong(it) } }))

        /** `int64` (or `duration`) values where `null` is an absent slot. */
        fun nullableInt64s(values: List<Long?>): RerunArrowArray {
            val nulls = values.count { it == null }
            val validity = if (nulls == 0) NONE else bits(values.size) { values[it] != null }
            val data = le(values.size * 8) { b -> values.forEach { b.putLong(it ?: 0L) } }
            return RerunArrowArray(values.size, listOf(validity, data), nullCount = nulls)
        }

        /** `bool` values, one bit each, least significant bit first. */
        fun bools(values: List<Boolean>) = RerunArrowArray(values.size, listOf(NONE, bits(values.size) { values[it] }))

        /** A primitive array where every slot is null. */
        fun allNull(count: Int, byteWidth: Int) =
            RerunArrowArray(count, listOf(ByteArray((count + 7) / 8), ByteArray(count * byteWidth)), nullCount = count)

        /** `fixed_size_binary[width]` from contiguous bytes. */
        fun fixedSizeBinary(bytes: ByteArray, width: Int) = RerunArrowArray(bytes.size / width, listOf(NONE, bytes))

        /** `utf8` strings. */
        fun utf8(strings: List<String>): RerunArrowArray {
            val values = ByteArrayOutputStream()
            val offsets = IntArray(strings.size + 1)
            strings.forEachIndexed { index, string ->
                values.write(string.encodeToByteArray())
                offsets[index + 1] = values.size()
            }
            return RerunArrowArray(strings.size, listOf(NONE, int32s(offsets), values.toByteArray()))
        }

        /** A `list<...>` whose row `i` holds `counts[i]` consecutive child values. */
        fun list(counts: List<Int>, child: RerunArrowArray): RerunArrowArray {
            val offsets = IntArray(counts.size + 1)
            counts.forEachIndexed { index, count -> offsets[index + 1] = offsets[index] + count }
            return RerunArrowArray(counts.size, listOf(NONE, int32s(offsets)), listOf(child))
        }

        /** A `fixed_size_list<...>[size]` over [child]. */
        fun fixedSizeList(size: Int, child: RerunArrowArray) =
            RerunArrowArray(child.length / size, listOf(NONE), listOf(child))

        /** A `struct<...>` of [length] rows. */
        fun structure(length: Int, children: List<RerunArrowArray>) = RerunArrowArray(length, listOf(NONE), children)

        private fun int32s(values: IntArray) = le(values.size * 4) { b -> values.forEach { b.putInt(it) } }

        private inline fun bits(count: Int, set: (Int) -> Boolean): ByteArray {
            val packed = ByteArray((count + 7) / 8)
            for (i in 0 until count) {
                if (set(i)) packed[i / 8] = (packed[i / 8].toInt() or (1 shl (i % 8))).toByte()
            }
            return packed
        }

        private inline fun le(size: Int, fill: (ByteBuffer) -> Unit): ByteArray {
            val buffer = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
            fill(buffer)
            return buffer.array()
        }
    }
}

/**
 * Encodes one schema and one record batch as an Arrow IPC stream (what arrow-rs' `StreamReader`
 * and pyarrow's `ipc.open_stream` read).
 */
internal object RerunArrowIpc {
    private const val CONTINUATION = -1
    private const val HEADER_SCHEMA = 1
    private const val HEADER_RECORD_BATCH = 3
    private const val METADATA_V5 = 4

    /** Schema message, record batch message, then the end-of-stream marker. */
    fun stream(
        fields: List<RerunArrowField>,
        columns: List<RerunArrowArray>,
        rowCount: Int,
        metadata: Map<String, String>,
    ): ByteArray {
        require(fields.size == columns.size) { "one column per field" }
        val nodes = LittleEndian()
        val buffers = LittleEndian()
        val body = LittleEndian()
        fun flatten(array: RerunArrowArray) {
            nodes.long(array.length.toLong())
            nodes.long(array.nullCount.toLong())
            for (buffer in array.buffers) {
                buffers.long(body.size.toLong())
                buffers.long(buffer.size.toLong())
                body.bytes(buffer)
                body.pad(8)
            }
            array.children.forEach(::flatten)
        }
        columns.forEach(::flatten)

        val schemaSlots = linkedMapOf<Int, Slot>(
            0 to Slot.I16(0), // Endianness.Little
            1 to Slot.Child(Node.Vector(fields.map(::fieldTable))),
        )
        if (metadata.isNotEmpty()) schemaSlots[2] = Slot.Child(Node.Vector(keyValues(metadata)))
        val schema = Node.Table(schemaSlots)
        val recordBatch = Node.Table(
            mapOf(
                0 to Slot.I64(rowCount.toLong()),
                1 to Slot.Child(Node.LongPairs(nodes.toByteArray())),
                2 to Slot.Child(Node.LongPairs(buffers.toByteArray())),
            ),
        )
        val out = LittleEndian()
        appendMessage(schema, HEADER_SCHEMA, ByteArray(0), out)
        appendMessage(recordBatch, HEADER_RECORD_BATCH, body.toByteArray(), out)
        out.int(CONTINUATION)
        out.int(0)
        return out.toByteArray()
    }

    private fun appendMessage(header: Node, headerType: Int, body: ByteArray, out: LittleEndian) {
        val message = Node.Table(
            mapOf(
                0 to Slot.I16(METADATA_V5),
                1 to Slot.U8(headerType),
                2 to Slot.Child(header),
                3 to Slot.I64(body.size.toLong()),
            ),
        )
        val flat = RerunFlatBuffer.serialize(message)
        // The prefix is 8 bytes, so padding the flatbuffer to 8 keeps the body 8-aligned.
        val metadata = flat.copyOf((flat.size + 7) / 8 * 8)
        out.int(CONTINUATION)
        out.int(metadata.size)
        out.bytes(metadata)
        out.bytes(body)
    }

    private fun fieldTable(field: RerunArrowField): Node {
        val slots = linkedMapOf<Int, Slot>(
            0 to Slot.Child(Node.Text(field.name)),
            1 to Slot.Bool(field.nullable),
            2 to Slot.U8(field.type.id),
            3 to Slot.Child(Node.Table(field.type.parameters)),
            5 to Slot.Child(Node.Vector(field.type.children.map(::fieldTable))),
        )
        if (field.metadata.isNotEmpty()) slots[6] = Slot.Child(Node.Vector(keyValues(field.metadata)))
        return Node.Table(slots)
    }

    /** Sorted by key so the output is deterministic. */
    private fun keyValues(metadata: Map<String, String>): List<Node> = metadata.keys.sorted().map { key ->
        Node.Table(mapOf(0 to Slot.Child(Node.Text(key)), 1 to Slot.Child(Node.Text(metadata.getValue(key)))))
    }
}

/** A growable little-endian byte buffer. */
internal class LittleEndian {
    private var bytes = ByteArray(INITIAL_CAPACITY)
    var size = 0
        private set

    fun toByteArray(): ByteArray = bytes.copyOf(size)

    fun zeros(count: Int) {
        if (size + count > bytes.size) bytes = bytes.copyOf(maxOf(bytes.size * 2, size + count))
        size += count // The array is zero-filled past `size`: it only ever grows.
    }

    fun bytes(value: ByteArray) {
        zeros(value.size)
        value.copyInto(bytes, size - value.size)
    }

    fun byte(value: Int) = long(value.toLong(), 1)

    fun int(value: Int) = long(value.toLong(), Int.SIZE_BYTES)

    fun long(value: Long, width: Int = Long.SIZE_BYTES) {
        zeros(width)
        set(size - width, value, width)
    }

    /** Overwrites the [width] bytes at [position]. */
    fun set(position: Int, value: Long, width: Int) {
        for (i in 0 until width) bytes[position + i] = (value ushr (Byte.SIZE_BITS * i)).toByte()
    }

    /** Zeros up to a multiple of [alignment]. */
    fun pad(alignment: Int) = zeros((alignment - size % alignment) % alignment)

    private companion object {
        const val INITIAL_CAPACITY = 256
    }
}
