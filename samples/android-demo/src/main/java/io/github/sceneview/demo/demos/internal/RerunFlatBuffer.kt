package io.github.sceneview.demo.demos.internal

/**
 * A tiny FlatBuffers serializer, written front to back: every table, vector and string is laid
 * out after whatever points at it (FlatBuffers offsets are unsigned and point forward), each
 * vtable right before its table. Alignment is relative to the buffer start. The iOS demo's
 * `RerunFlatBuffer`, byte for byte.
 */
internal object RerunFlatBuffer {
    sealed class Node {
        /** Field slot index → value. */
        class Table(val slots: Map<Int, Slot>) : Node()

        class Text(val value: String) : Node()

        /** A vector of tables (or strings). */
        class Vector(val items: List<Node>) : Node()

        /** A vector of structs of two int64 (a record batch's nodes and buffers), already packed. */
        class LongPairs(val bytes: ByteArray) : Node()
    }

    sealed class Slot(val size: Int) {
        /** A number, stored inline in [size] bytes. */
        sealed class Scalar(val value: Long, size: Int) : Slot(size)
        class U8(value: Int) : Scalar(value.toLong(), 1)
        class Bool(value: Boolean) : Scalar(if (value) 1L else 0L, 1)
        class I16(value: Int) : Scalar(value.toLong(), 2)
        class I32(value: Int) : Scalar(value.toLong(), 4)
        class I64(value: Long) : Scalar(value, 8)
        class Child(val node: Node) : Slot(4)
    }

    /** The whole buffer: a root offset, then the root table. */
    fun serialize(root: Node): ByteArray {
        val writer = Writer()
        writer.out.zeros(4)
        writer.patchOffset(0, writer.write(root))
        return writer.out.toByteArray()
    }

    private class Writer {
        val out = LittleEndian()

        fun patchOffset(position: Int, target: Int) = out.set(position, (target - position).toLong(), 4)

        /** Writes [node] at the end of the buffer and returns the position offsets target. */
        fun write(node: Node): Int = when (node) {
            is Node.Text -> writeString(node.value)
            is Node.Vector -> writeVector(node.items)
            is Node.LongPairs -> writeLongPairs(node.bytes)
            is Node.Table -> writeTable(node.slots)
        }

        private fun writeString(value: String): Int {
            out.pad(4)
            val position = out.size
            val utf8 = value.encodeToByteArray()
            out.int(utf8.size)
            out.bytes(utf8)
            out.byte(0)
            return position
        }

        private fun writeVector(items: List<Node>): Int {
            out.pad(4)
            val position = out.size
            out.int(items.size)
            val slots = out.size
            out.zeros(4 * items.size)
            items.forEachIndexed { index, item -> patchOffset(slots + 4 * index, write(item)) }
            return position
        }

        private fun writeLongPairs(bytes: ByteArray): Int {
            // The elements follow the 4-byte length and must be 8-aligned themselves.
            while (out.size % 8 != 4) out.byte(0)
            val position = out.size
            out.int(bytes.size / 16)
            out.bytes(bytes)
            return position
        }

        private fun writeTable(slots: Map<Int, Slot>): Int {
            // Largest fields first keeps the inline part tightly packed and aligned.
            val order = slots.keys.sortedWith(compareByDescending<Int> { slots.getValue(it).size }.thenBy { it })
            val inlineOffset = HashMap<Int, Int>()
            var inlineSize = 4 // the soffset to the vtable
            var maxAlignment = 4
            for (id in order) {
                val slotSize = slots.getValue(id).size
                inlineSize = (inlineSize + slotSize - 1) / slotSize * slotSize
                inlineOffset[id] = inlineSize
                inlineSize += slotSize
                maxAlignment = maxOf(maxAlignment, slotSize)
            }
            val slotCount = (slots.keys.maxOrNull() ?: -1) + 1

            out.pad(2)
            val vtable = out.size
            out.long((4 + 2 * slotCount).toLong(), 2)
            out.long(inlineSize.toLong(), 2)
            for (id in 0 until slotCount) out.long((inlineOffset[id] ?: 0).toLong(), 2)

            out.pad(maxAlignment)
            val table = out.size
            out.int(table - vtable)
            out.zeros(inlineSize - 4)

            val pending = ArrayList<Pair<Int, Node>>()
            for (id in order) {
                val position = table + inlineOffset.getValue(id)
                when (val slot = slots.getValue(id)) {
                    is Slot.Scalar -> out.set(position, slot.value, slot.size)
                    is Slot.Child -> pending += position to slot.node
                }
            }
            for ((position, child) in pending) patchOffset(position, write(child))
            return table
        }
    }
}
