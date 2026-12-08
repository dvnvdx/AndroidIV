package dev.dvnvdx.androidiv.core.oiv

import dev.dvnvdx.androidiv.core.vfs.PathUtil
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.Closeable
import java.io.File
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

class OivException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * An OpenIV package (`.oiv`, a ZIP containing `assembly.xml`, `content/` and an optional icon).
 * The ZIP stays open while installing.
 */
class OivPackage private constructor(
    val file: File,
    private val zip: ZipFile,
    val formatVersion: String,
    val target: String,
    val metadata: OivMetadata,
    val colors: OivColors,
    val content: List<OivNode>,
    val icon: ByteArray?,
) : Closeable {

    fun readSource(source: String): ByteArray {
        val normalized = PathUtil.normalize(source)
        val candidates = listOf("content/$normalized", normalized)
        for (candidate in candidates) {
            val entry = zip.getEntry(candidate) ?: continue
            if (entry.isDirectory) continue
            return zip.getInputStream(entry).use { it.readBytes() }
        }
        throw OivException("Package is missing content file: $source")
    }

    override fun close() = zip.close()

    companion object {
        private const val MAX_ASSEMBLY_BYTES = 4 * 1024 * 1024
        private const val MAX_ICON_BYTES = 1024 * 1024

        fun open(file: File): OivPackage {
            val zip = ZipFile(file)
            try {
                val assemblyEntry = zip.getEntry("assembly.xml")
                    ?: throw OivException("Not an OIV package: assembly.xml is missing.")
                val assemblyBytes = zip.getInputStream(assemblyEntry).use { input ->
                    input.readNBytes(MAX_ASSEMBLY_BYTES + 1)
                }
                if (assemblyBytes.size > MAX_ASSEMBLY_BYTES) {
                    throw OivException("assembly.xml is unexpectedly large.")
                }
                val document = parseXml(assemblyBytes)
                val root = document.documentElement
                    ?: throw OivException("assembly.xml has no root element.")
                if (root.tagName != "package") {
                    throw OivException("assembly.xml root must be <package>, found <${root.tagName}>.")
                }
                val formatVersion = root.attr("version") ?: "2.2"
                if (!formatVersion.startsWith("2.")) {
                    throw OivException(
                        "OIV package format $formatVersion is not supported. " +
                            "AndroidIV supports the 2.x (GTA V) format.",
                    )
                }
                val target = root.attr("target") ?: throw OivException("Package has no target game.")
                val metadata = parseMetadata(root.firstChildElement("metadata"))
                    ?: throw OivException("Package has no <metadata> node.")
                val colors = parseColors(root.firstChildElement("colors"))
                val contentElement = root.firstChildElement("content")
                    ?: throw OivException("Package has no <content> node.")
                val content = parseNodes(contentElement)
                val icon = zip.getEntry("icon.png")?.let { entry ->
                    zip.getInputStream(entry).use { it.readNBytes(MAX_ICON_BYTES) }
                }
                return OivPackage(file, zip, formatVersion, target, metadata, colors, content, icon)
            } catch (exception: Throwable) {
                zip.close()
                if (exception is OivException) throw exception
                throw OivException("Unable to read OIV package: ${exception.message}", exception)
            }
        }

        private fun parseMetadata(element: Element?): OivMetadata? {
            if (element == null) return null
            val version = element.firstChildElement("version")
            val author = element.firstChildElement("author")
            val large = element.firstChildElement("largeDescription")
            return OivMetadata(
                name = element.firstChildElement("name")?.text()?.trim() ?: "Unnamed package",
                versionMajor = version?.firstChildElement("major")?.text()?.trim()?.toIntOrNull() ?: 1,
                versionMinor = version?.firstChildElement("minor")?.text()?.trim()?.toIntOrNull() ?: 0,
                versionTag = version?.firstChildElement("tag")?.text()?.trim()?.takeIf { it.isNotEmpty() },
                author = author?.firstChildElement("displayName")?.text()?.trim() ?: "Unknown",
                actionLink = author?.firstChildElement("actionLink")?.text()?.trim()?.takeIf { it.isNotEmpty() },
                web = author?.firstChildElement("web")?.text()?.trim()?.takeIf { it.isNotEmpty() },
                description = element.firstChildElement("description")?.text()?.trim().orEmpty(),
                largeDescription = large?.text()?.trim()?.takeIf { it.isNotEmpty() },
                largeDescriptionTitle = large?.attr("displayName"),
                licence = element.firstChildElement("licence")?.text()?.trim()?.takeIf { it.isNotEmpty() },
            )
        }

        private fun parseColors(element: Element?): OivColors {
            val header = element?.firstChildElement("headerBackground")
            val icon = element?.firstChildElement("iconBackground")
            return OivColors(
                headerArgb = header?.text()?.trim()?.takeIf { it.isNotEmpty() },
                useBlackHeaderText = header?.attr("useBlackTextColor").toBoolean(),
                iconArgb = icon?.text()?.trim()?.takeIf { it.isNotEmpty() },
            )
        }

        private fun parseNodes(parent: Element): List<OivNode> =
            parent.childElements().mapNotNull { element ->
                when (element.tagName) {
                    "add" -> {
                        val source = element.attr("source")
                            ?: throw OivException("<add> is missing its source attribute.")
                        OivAdd(source, element.text().trim())
                    }
                    "delete" -> OivDelete(element.text().trim())
                    "archive" -> OivArchive(
                        path = element.attr("path")
                            ?: throw OivException("<archive> is missing its path attribute."),
                        createIfNotExist = element.attr("createIfNotExist").toBoolean(),
                        type = element.attr("type") ?: "RPF7",
                        children = parseNodes(element),
                    )
                    "text" -> OivText(
                        path = element.attr("path")
                            ?: throw OivException("<text> is missing its path attribute."),
                        createIfNotExist = element.attr("createIfNotExist").toBoolean(),
                        commands = element.childElements().mapNotNull(::parseTextCommand),
                    )
                    "xml" -> OivXml(
                        path = element.attr("path")
                            ?: throw OivException("<xml> is missing its path attribute."),
                        commands = element.childElements().mapNotNull(::parseXmlCommand),
                    )
                    "pso" -> OivPso(
                        path = element.attr("path")
                            ?: throw OivException("<pso> is missing its path attribute."),
                        commands = element.childElements().mapNotNull(::parseXmlCommand),
                    )
                    "defragmentation" -> OivDefragmentation(element.attr("archive").orEmpty())
                    else -> null
                }
            }

        private fun parseTextCommand(element: Element): TextCommand? = when (element.tagName) {
            "add" -> TextAdd(element.text())
            "insert" -> TextInsert(
                text = element.text(),
                where = when (element.attr("where")?.lowercase()) {
                    "before" -> Where.BEFORE
                    "after" -> Where.AFTER
                    else -> throw OivException("<insert> has an invalid where attribute.")
                },
                line = element.attr("line").orEmpty(),
                condition = parseCondition(element.attr("condition")),
            )
            "replace" -> TextReplace(
                text = element.text(),
                line = element.attr("line").orEmpty(),
                condition = parseCondition(element.attr("condition")),
            )
            "delete" -> TextDelete(
                line = element.text(),
                condition = parseCondition(element.attr("condition")),
            )
            else -> null
        }

        private fun parseCondition(value: String?): MatchCondition = when (value?.lowercase()) {
            null, "equal" -> MatchCondition.EQUAL
            "startwith" -> MatchCondition.STARTS_WITH
            "mask" -> MatchCondition.MASK
            else -> throw OivException("Unknown match condition: $value")
        }

        private fun parseXmlCommand(element: Element): XmlCommand? = when (element.tagName) {
            "add" -> XmlAdd(
                append = when (element.attr("append")?.lowercase()) {
                    null, "last" -> XmlAppend.LAST
                    "first" -> XmlAppend.FIRST
                    "before" -> XmlAppend.BEFORE
                    "after" -> XmlAppend.AFTER
                    else -> throw OivException("<add> has an invalid append attribute.")
                },
                xpath = element.attr("xpath")
                    ?: throw OivException("<add> is missing its xpath attribute."),
                nodes = element.childElements().map(::toSpec),
            )
            "replace" -> XmlReplace(
                xpath = element.attr("xpath")
                    ?: throw OivException("<replace> is missing its xpath attribute."),
                nodes = element.childElements().map(::toSpec),
            )
            "remove" -> XmlRemove(
                element.attr("xpath")
                    ?: throw OivException("<remove> is missing its xpath attribute."),
            )
            else -> null
        }

        private fun toSpec(element: Element): XmlSpec {
            val attributes = buildMap {
                val attributeNodes = element.attributes
                for (i in 0 until attributeNodes.length) {
                    val attribute = attributeNodes.item(i)
                    put(attribute.nodeName, attribute.nodeValue)
                }
            }
            val text = buildString {
                val nodes = element.childNodes
                for (i in 0 until nodes.length) {
                    val node = nodes.item(i)
                    if (node.nodeType == Node.TEXT_NODE || node.nodeType == Node.CDATA_SECTION_NODE) {
                        append(node.nodeValue)
                    }
                }
            }.takeIf { it.isNotBlank() }?.trim()
            return XmlSpec(
                name = element.tagName,
                attributes = attributes,
                text = text,
                children = element.childElements().map(::toSpec),
            )
        }

        private fun parseXml(bytes: ByteArray): Document {
            val factory = DocumentBuilderFactory.newInstance()
            factory.isNamespaceAware = false
            factory.isXIncludeAware = false
            factory.isExpandEntityReferences = false
            runCatching {
                factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                factory.setFeature("http://xml.org/sax/features/external-general-entities", false)
                factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            }
            return factory.newDocumentBuilder().parse(bytes.inputStream())
        }
    }
}

internal fun Element.childElements(): List<Element> {
    val result = ArrayList<Element>()
    val nodes = childNodes
    for (i in 0 until nodes.length) {
        val node = nodes.item(i)
        if (node is Element) result.add(node)
    }
    return result
}

internal fun Element.firstChildElement(name: String): Element? =
    childElements().firstOrNull { it.tagName == name }

internal fun Element.attr(name: String): String? =
    if (hasAttribute(name)) getAttribute(name) else null

internal fun Element.text(): String = textContent ?: ""

internal fun String?.toBoolean(): Boolean =
    this != null && (equals("true", ignoreCase = true) || this == "1")
