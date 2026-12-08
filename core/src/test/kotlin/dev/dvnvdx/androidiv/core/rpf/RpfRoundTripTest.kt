package dev.dvnvdx.androidiv.core.rpf

import dev.dvnvdx.androidiv.core.rpf.crypto.NgCipher
import java.io.File
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RpfRoundTripTest {

    @Test
    fun `open archive round trips files and directories`() {
        val root = RpfDir("")
        root.getOrCreateDir(listOf("levels", "gta5")).children.add(
            RpfFileFactory.fromBytes("vehicles.txt", "hello vehicles".toByteArray()),
        )
        root.children.add(RpfFileFactory.fromBytes("readme.txt", "hello root".toByteArray()))
        val archive = RpfArchive.createEmpty("test.rpf")

        val bytes = write(archive.copyWithRoot(root), RpfEncryption.OPEN)
        val reopened = RpfArchive.open(ByteArrayRpfSource(bytes), RpfKeys.NONE, "test.rpf")
        reopened.use {
            assertEquals("hello root", String(it.extractBytes(it.findFile("readme.txt")!!)))
            assertEquals("hello vehicles", String(it.extractBytes(it.findFile("levels/gta5/vehicles.txt")!!)))
            assertTrue(it.find("levels/gta5") is RpfDir)
        }
    }

    @Test
    fun `aes encrypted table of contents round trips`() {
        val key = ByteArray(32) { (it * 7).toByte() }
        val keys = RpfKeys.fromMaterials(null, null, null, key)
        val root = RpfDir("")
        root.children.add(RpfFileFactory.fromBytes("data.bin", ByteArray(5000) { it.toByte() }))
        val archive = RpfArchive.createEmpty("aes.rpf", keys)

        val bytes = write(archive.copyWithRoot(root), RpfEncryption.AES, keys)
        // The TOC must not be readable as plain text.
        assertTrue(!String(bytes, Charsets.ISO_8859_1).contains("data.bin"))

        RpfArchive.open(ByteArrayRpfSource(bytes), keys, "aes.rpf").use {
            assertEquals(RpfEncryption.AES, it.encryption)
            assertContentEquals(ByteArray(5000) { i -> i.toByte() }, it.extractBytes(it.findFile("data.bin")!!))
        }
    }

    @Test
    fun `small files compress and large incompressible files stay stored`() {
        val compressible = "A".repeat(100_000).toByteArray()
        val random = Random(1234).nextBytes(50_000)
        val root = RpfDir("")
        root.children.add(RpfFileFactory.fromBytes("compressible.txt", compressible))
        root.children.add(RpfFileFactory.fromBytes("random.bin", random))
        val archive = RpfArchive.createEmpty("compression.rpf")

        val bytes = write(archive.copyWithRoot(root), RpfEncryption.OPEN)
        RpfArchive.open(ByteArrayRpfSource(bytes), RpfKeys.NONE, "compression.rpf").use {
            val a = it.findFile("compressible.txt") as RpfBinaryFile
            assertTrue(a.storedSize > 0, "compressible file should be deflated")
            assertContentEquals(compressible, it.extractBytes(a))

            val b = it.findFile("random.bin") as RpfBinaryFile
            assertEquals(0, b.storedSize, "incompressible file should be stored")
            assertContentEquals(random, it.extractBytes(b))
        }
    }

    @Test
    fun `resource blobs are stored verbatim`() {
        val header = byteArrayOf(0x52, 0x53, 0x43, 0x37, 0x0D, 0, 0, 0, 0x11, 0, 0, 0, 0x22, 0, 0, 0)
        val payload = ByteArray(2048) { (it * 3).toByte() }
        val blob = header + payload
        val root = RpfDir("")
        root.children.add(RpfFileFactory.fromBytes("model.ytd", blob))
        val archive = RpfArchive.createEmpty("resource.rpf")

        val bytes = write(archive.copyWithRoot(root), RpfEncryption.OPEN)
        RpfArchive.open(ByteArrayRpfSource(bytes), RpfKeys.NONE, "resource.rpf").use {
            val file = it.findFile("model.ytd")
            assertTrue(file is RpfResourceFile)
            assertContentEquals(blob, it.extractBytes(file))
        }
    }

    @Test
    fun `nested archives are plain binary entries`() {
        val inner = RpfArchive.createEmpty("inner.rpf")
        inner.root.children.add(RpfFileFactory.fromBytes("inner.txt", "inside".toByteArray()))
        val innerBytes = write(inner, RpfEncryption.OPEN)

        val outer = RpfArchive.createEmpty("outer.rpf")
        outer.root.getOrCreateDir(listOf("dlc")).children.add(
            RpfFileFactory.fromBytes("inner.rpf", innerBytes),
        )
        val outerBytes = write(outer, RpfEncryption.OPEN)

        RpfArchive.open(ByteArrayRpfSource(outerBytes), RpfKeys.NONE, "outer.rpf").use { opened ->
            val nested = opened.findFile("dlc/inner.rpf") as RpfBinaryFile
            assertEquals(0, nested.storedSize, "nested archives must not be compressed")
            val nestedBytes = opened.extractBytes(nested)
            RpfArchive.open(ByteArrayRpfSource(nestedBytes), RpfKeys.NONE, "inner.rpf").use {
                assertEquals("inside", String(it.extractBytes(it.findFile("inner.txt")!!)))
            }
        }
    }

    @Test
    fun `ng cipher matches the straightforward round description`() {
        // Deterministic words so the test does not need Rockstar's tables.
        var x = 0x1234_5678
        fun next(): Int {
            x = x xor (x shl 13)
            x = x xor (x ushr 17)
            x = x xor (x shl 5)
            return x
        }
        val key = IntArray(68) { next() }
        val tables = Array(17) { Array(16) { IntArray(256) { next() } } }
        val block = ByteArray(16) { i -> ((i * 31 + 7) and 0xFF).toByte() }

        val got = block.copyOf()
        NgCipher.decryptBlock(got, 0, key, tables)
        assertContentEquals(referenceNg(block, key, tables), got)
    }

    private fun referenceNg(block: ByteArray, key: IntArray, tables: Array<Array<IntArray>>): ByteArray {
        var b = block.copyOf()
        for (round in 0 until 17) {
            val out = ByteArray(16)
            for (word in 0 until 4) {
                val pick = if (round < 2 || round == 16) {
                    intArrayOf(4 * word, 4 * word + 1, 4 * word + 2, 4 * word + 3)
                } else {
                    arrayOf(
                        intArrayOf(0, 7, 10, 13),
                        intArrayOf(1, 4, 11, 14),
                        intArrayOf(2, 5, 8, 15),
                        intArrayOf(3, 6, 9, 12),
                    )[word]
                }
                var v = key[round * 4 + word]
                for (p in pick) {
                    v = v xor tables[round][p][b[p].toInt() and 0xFF]
                }
                out[word * 4] = (v ushr 0).toByte()
                out[word * 4 + 1] = (v ushr 8).toByte()
                out[word * 4 + 2] = (v ushr 16).toByte()
                out[word * 4 + 3] = (v ushr 24).toByte()
            }
            b = out
        }
        return b
    }

    private fun write(
        archive: RpfArchive,
        encryption: RpfEncryption,
        keys: RpfKeys = RpfKeys.NONE,
    ): ByteArray {
        val file = File.createTempFile("androidiv-rpf-", ".rpf").apply { deleteOnExit() }
        FileChannel.open(
            file.toPath(),
            StandardOpenOption.CREATE,
            StandardOpenOption.READ,
            StandardOpenOption.WRITE,
            StandardOpenOption.TRUNCATE_EXISTING,
        ).use { channel ->
            RpfWriter.write(archive, channel, encryption)
        }
        return file.readBytes()
    }

    /** Copies a tree into a fresh archive so tests can attach nodes before writing. */
    private fun RpfArchive.copyWithRoot(newRoot: RpfDir): RpfArchive {
        val target = RpfArchive.createEmpty(name, keys)
        for (child in newRoot.children.toList()) {
            child.parent = null
            target.root.children.add(child)
        }
        return target
    }
}
