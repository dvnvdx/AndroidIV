package dev.dvnvdx.androidiv.core.oiv

import dev.dvnvdx.androidiv.core.rpf.ChannelRpfSource
import dev.dvnvdx.androidiv.core.rpf.RpfArchive
import dev.dvnvdx.androidiv.core.rpf.RpfEncryption
import dev.dvnvdx.androidiv.core.rpf.RpfFileFactory
import dev.dvnvdx.androidiv.core.rpf.RpfKeys
import dev.dvnvdx.androidiv.core.rpf.RpfResourceFile
import dev.dvnvdx.androidiv.core.rpf.RpfWriter
import dev.dvnvdx.androidiv.core.vfs.LocalFileSystem
import dev.dvnvdx.androidiv.core.vfs.PathUtil
import java.io.File
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OivInstallerTest {

    @Test
    fun `installs loose files text xml archives and nested archives`() {
        val game = createGame()
        val fs = LocalFileSystem(game)
        fs.write("obsolete.txt", "remove me".toByteArray())
        fs.write("common/data/info.dat", "keep\nold line\n# comment\n".toByteArray())
        fs.write("common/data/dlclist.xml", DLCLIST.toByteArray())
        createRpf(
            File(game, "update/update.rpf"),
            mapOf("common/data/inside.txt" to "inside original\n".toByteArray()),
        )

        val packageFile = createPackage()
        OivPackage.open(packageFile).use { pkg ->
            assertEquals("Test OIV", pkg.metadata.name)
            assertEquals("2.2", pkg.formatVersion)
            val report = OivInstaller(
                fs = fs,
                keys = RpfKeys.NONE,
                tempDir = File(game, ".tmp").apply { mkdirs() },
                options = InstallOptions(useModsFolder = false),
            ).install(pkg)

            assertTrue(report.operations.any { it.kind == "add" && it.path == "ScriptMod.asi" })
            assertTrue(report.operations.any { it.kind == "archive" && it.path == "update/update.rpf" })
        }

        assertEquals("plugin", fs.read("ScriptMod.asi").use { String(it.readBytes()) })
        assertEquals("nested", fs.read("docs/new.txt").use { String(it.readBytes()) })
        assertFalse(fs.exists("obsolete.txt"))

        val info = fs.read("common/data/info.dat").use { String(it.readBytes()) }
        assertTrue(info.contains("new line"))
        assertTrue(info.contains("added line"))
        assertFalse(info.contains("# comment"))

        val dlclist = fs.read("common/data/dlclist.xml").use { String(it.readBytes()) }
        assertTrue(dlclist.contains("dlcpacks:\\testmod\\"))

        readRpf(File(game, "update/update.rpf")).use { archive ->
            assertEquals("script bytes", String(archive.extractBytes(archive.findFile("x64/script.ysc")!!)))
            val inside = String(archive.extractBytes(archive.findFile("common/data/inside.txt")!!))
            assertTrue(inside.contains("inside original"))
            assertTrue(inside.contains("inside added"))

            val nestedBytes = archive.extractBytes(archive.findFile("nested/dlc.rpf")!!)
            val nestedFile = File(game, ".tmp/nested.rpf").apply { writeBytes(nestedBytes) }
            readRpf(nestedFile).use { nested ->
                assertEquals("from nested", String(nested.extractBytes(nested.findFile("dlc.txt")!!)))
            }
        }
    }

    @Test
    fun `mods folder mode copies the base archive and leaves the base alone`() {
        val game = createGame()
        val fs = LocalFileSystem(game)
        fs.write("common/data/info.dat", "keep\nold line\n".toByteArray())
        fs.write("common/data/dlclist.xml", DLCLIST.toByteArray())
        createRpf(
            File(game, "update/update.rpf"),
            mapOf("common/data/inside.txt" to "base\n".toByteArray()),
        )
        val baseBefore = File(game, "update/update.rpf").readBytes()

        val packageFile = createPackage()
        OivPackage.open(packageFile).use { pkg ->
            OivInstaller(
                fs = fs,
                keys = RpfKeys.NONE,
                tempDir = File(game, ".tmp").apply { mkdirs() },
                options = InstallOptions(useModsFolder = true),
            ).install(pkg)
        }

        assertContentEquals(baseBefore, File(game, "update/update.rpf").readBytes())
        assertTrue(fs.exists("mods/ScriptMod.asi"))
        assertTrue(fs.exists("mods/update/update.rpf"))
        readRpf(File(game, "mods/update/update.rpf")).use { archive ->
            assertTrue(archive.findFile("x64/script.ysc") != null)
        }
    }

    @Test
    fun `dry run reports operations without writing`() {
        val game = createGame()
        val fs = LocalFileSystem(game)
        fs.write("common/data/info.dat", "keep\nold line\n".toByteArray())
        fs.write("common/data/dlclist.xml", DLCLIST.toByteArray())
        createRpf(
            File(game, "update/update.rpf"),
            mapOf("common/data/inside.txt" to "inside original\n".toByteArray()),
        )

        val packageFile = createPackage()
        OivPackage.open(packageFile).use { pkg ->
            val report = OivInstaller(
                fs = fs,
                keys = RpfKeys.NONE,
                tempDir = File(game, ".tmp").apply { mkdirs() },
                options = InstallOptions(useModsFolder = false, dryRun = true),
            ).install(pkg)
            assertTrue(report.operations.isNotEmpty())
        }

        assertFalse(fs.exists("ScriptMod.asi"))
        assertTrue(fs.read("common/data/info.dat").use { String(it.readBytes()) }.contains("old line"))
    }

    @Test
    fun `resource files added to an archive keep their RSC7 blob`() {
        val game = createGame()
        val fs = LocalFileSystem(game)
        createRpf(File(game, "update/update.rpf"), emptyMap())
        val blob = byteArrayOf(0x52, 0x53, 0x43, 0x37, 0x0D, 0, 0, 0, 0x11, 0, 0, 0, 0x22, 0, 0, 0) +
            ByteArray(1024) { it.toByte() }

        val packageFile = File(game, "resource.oiv")
        writeZip(
            packageFile,
            mapOf(
                "assembly.xml" to resourceAssembly().toByteArray(),
                "content/model.ytd" to blob,
            ),
        )

        OivPackage.open(packageFile).use { pkg ->
            OivInstaller(
                fs = fs,
                keys = RpfKeys.NONE,
                tempDir = File(game, ".tmp").apply { mkdirs() },
                options = InstallOptions(useModsFolder = false),
            ).install(pkg)
        }

        readRpf(File(game, "update/update.rpf")).use { archive ->
            val file = archive.findFile("model.ytd")
            assertTrue(file is RpfResourceFile)
            assertContentEquals(blob, archive.extractBytes(file))
        }
    }

    private fun createGame(): File {
        val game = File.createTempFile("androidiv-game-", "").apply {
            delete()
            mkdirs()
        }
        File(game, "update").mkdirs()
        File(game, "common/data").mkdirs()
        File(game, ".tmp").mkdirs()
        return game
    }

    private fun createRpf(file: File, contents: Map<String, ByteArray>) {
        file.parentFile?.mkdirs()
        val archive = RpfArchive.createEmpty(file.name)
        for ((path, bytes) in contents) {
            val parts = PathUtil.parts(path)
            val directory = archive.root.getOrCreateDir(parts.dropLast(1))
            val entry = RpfFileFactory.fromBytes(parts.last(), bytes)
            entry.parent = directory
            directory.children.add(entry)
        }
        FileChannel.open(
            file.toPath(),
            StandardOpenOption.CREATE,
            StandardOpenOption.READ,
            StandardOpenOption.WRITE,
            StandardOpenOption.TRUNCATE_EXISTING,
        ).use { RpfWriter.write(archive, it, RpfEncryption.OPEN) }
    }

    private fun readRpf(file: File): RpfArchive =
        RpfArchive.open(
            ChannelRpfSource(FileChannel.open(file.toPath(), StandardOpenOption.READ)),
            RpfKeys.NONE,
            file.name,
        )

    private fun createPackage(): File {
        val file = File.createTempFile("androidiv-", ".oiv").apply { deleteOnExit() }
        writeZip(
            file,
            mapOf(
                "assembly.xml" to ASSEMBLY.toByteArray(),
                "icon.png" to ByteArray(16),
                "content/ScriptMod.asi" to "plugin".toByteArray(),
                "content/new.txt" to "nested".toByteArray(),
                "content/script.ysc" to "script bytes".toByteArray(),
                "content/dlc.txt" to "from nested".toByteArray(),
            ),
        )
        return file
    }

    private fun writeZip(file: File, entries: Map<String, ByteArray>) {
        ZipOutputStream(file.outputStream()).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }

    private val DLCLIST = """
        <?xml version="1.0" encoding="UTF-8"?>
        <SMandatoryPacksData>
          <Paths>
            <Item>dlcpacks:\patchday\</Item>
          </Paths>
        </SMandatoryPacksData>
    """.trimIndent()

    private val ASSEMBLY = """
        <?xml version="1.0" encoding="UTF-8"?>
        <package version="2.2" id="{11111111-2222-3333-4444-555555555555}" target="Five">
          <metadata>
            <name>Test OIV</name>
            <version><major>1</major><minor>2</minor><tag>BETA</tag></version>
            <author><displayName>Tester</displayName></author>
            <description><![CDATA[A test package]]></description>
          </metadata>
          <colors>
            <headerBackground useBlackTextColor="False">${'$'}FF23366A</headerBackground>
            <iconBackground>${'$'}FF3b5998</iconBackground>
          </colors>
          <content>
            <add source="ScriptMod.asi">ScriptMod.asi</add>
            <add source="new.txt">docs/new.txt</add>
            <delete>obsolete.txt</delete>
            <text path="common\data\info.dat" createIfNotExist="False">
              <add>added line</add>
              <replace line="old line" condition="Equal">new line</replace>
              <delete condition="Mask">#*</delete>
            </text>
            <xml path="common\data\dlclist.xml">
              <add append="Last" xpath="/SMandatoryPacksData/Paths">
                <Item>dlcpacks:\testmod\</Item>
              </add>
            </xml>
            <archive path="update\update.rpf" createIfNotExist="False" type="RPF7">
              <add source="script.ysc">x64\script.ysc</add>
              <text path="common\data\inside.txt" createIfNotExist="False">
                <add>inside added</add>
              </text>
              <archive path="nested\dlc.rpf" createIfNotExist="True" type="RPF7">
                <add source="dlc.txt">dlc.txt</add>
              </archive>
            </archive>
          </content>
        </package>
    """.trimIndent()

    private fun resourceAssembly(): String = """
        <?xml version="1.0" encoding="UTF-8"?>
        <package version="2.2" id="{AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE}" target="Five">
          <metadata>
            <name>Resource test</name>
            <version><major>1</major><minor>0</minor></version>
            <author><displayName>Tester</displayName></author>
            <description>Resource</description>
          </metadata>
          <colors>
            <headerBackground useBlackTextColor="False">${'$'}FF000000</headerBackground>
            <iconBackground>${'$'}FF000000</iconBackground>
          </colors>
          <content>
            <archive path="update\update.rpf" createIfNotExist="False" type="RPF7">
              <add source="model.ytd">model.ytd</add>
            </archive>
          </content>
        </package>
    """.trimIndent()
}
