package dev.dvnvdx.androidiv.core.oiv

/** Metadata shown in the installer preview. */
data class OivMetadata(
    val name: String,
    val versionMajor: Int,
    val versionMinor: Int,
    val versionTag: String?,
    val author: String,
    val actionLink: String?,
    val web: String?,
    val description: String,
    val largeDescription: String?,
    val largeDescriptionTitle: String?,
    val licence: String?,
) {
    val version: String
        get() = buildString {
            append(versionMajor).append('.').append(versionMinor)
            if (!versionTag.isNullOrBlank()) append('-').append(versionTag)
        }
}

data class OivColors(
    val headerArgb: String?,
    val useBlackHeaderText: Boolean,
    val iconArgb: String?,
)

sealed interface OivNode

data class OivAdd(val source: String, val target: String) : OivNode

data class OivDelete(val target: String) : OivNode

data class OivArchive(
    val path: String,
    val createIfNotExist: Boolean,
    val type: String,
    val children: List<OivNode>,
) : OivNode

data class OivText(
    val path: String,
    val createIfNotExist: Boolean,
    val commands: List<TextCommand>,
) : OivNode

data class OivXml(
    val path: String,
    val commands: List<XmlCommand>,
) : OivNode

/** PSO/META editing is not implemented yet; parsed so the preview can show it. */
data class OivPso(
    val path: String,
    val commands: List<XmlCommand>,
) : OivNode

data class OivDefragmentation(val archive: String) : OivNode

enum class Where { BEFORE, AFTER }

enum class MatchCondition { EQUAL, STARTS_WITH, MASK }

sealed interface TextCommand

data class TextAdd(val text: String) : TextCommand

data class TextInsert(
    val text: String,
    val where: Where,
    val line: String,
    val condition: MatchCondition,
) : TextCommand

data class TextReplace(
    val text: String,
    val line: String,
    val condition: MatchCondition,
) : TextCommand

data class TextDelete(
    val line: String,
    val condition: MatchCondition,
) : TextCommand

enum class XmlAppend { FIRST, LAST, BEFORE, AFTER }

sealed interface XmlCommand

data class XmlAdd(
    val append: XmlAppend,
    val xpath: String,
    val nodes: List<XmlSpec>,
) : XmlCommand

data class XmlReplace(
    val xpath: String,
    val nodes: List<XmlSpec>,
) : XmlCommand

data class XmlRemove(val xpath: String) : XmlCommand

/** A small DOM-independent description of an XML element to create. */
data class XmlSpec(
    val name: String,
    val attributes: Map<String, String>,
    val text: String?,
    val children: List<XmlSpec>,
)
