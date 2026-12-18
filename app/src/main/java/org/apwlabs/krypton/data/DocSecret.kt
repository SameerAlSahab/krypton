package org.apwlabs.krypton.data

import java.nio.ByteBuffer

/** Encrypted body of a Document item: notes, a screen-reader description, and an optional JPEG picture. */
class DocSecret(val notes: ByteArray, val alt: ByteArray, val image: ByteArray) {
    private val all get() = listOf(notes, alt, image)

    fun pack(): ByteArray {
        val out = ByteBuffer.allocate(1 + all.sumOf { 4 + it.size }).put(1.toByte())
        all.forEach { out.putInt(it.size).put(it) }
        return out.array()
    }

    fun wipe() = all.forEach { it.fill(0) }

    companion object {
        fun unpack(plain: ByteArray): DocSecret {
            val b = ByteBuffer.wrap(plain)
            require(b.get().toInt() == 1) { "Unknown document format" }
            fun field() = ByteArray(b.int).also { b.get(it) }
            return DocSecret(field(), field(), field())
        }
    }
}
