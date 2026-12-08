package dev.dvnvdx.androidiv.core.oiv

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.w3c.dom.NodeList
import java.io.ByteArrayOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import javax.xml.xpath.XPathConstants
import javax.xml.xpath.XPathFactory

internal object SecureXml {
    fun parse(bytes: ByteArray): Document {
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

    fun serialize(document: Document): ByteArray {
        val transformer = TransformerFactory.newInstance().newTransformer()
        transformer.setOutputProperty(OutputKeys.INDENT, "yes")
        transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8")
        transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no")
        transformer.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "2")
        val out = ByteArrayOutputStream()
        transformer.transform(DOMSource(document), StreamResult(out))
        return out.toByteArray()
    }
}

internal object XmlEditor {
    fun apply(bytes: ByteArray, commands: List<XmlCommand>): Pair<ByteArray, List<String>> {
        val document = SecureXml.parse(bytes)
        val xpath = XPathFactory.newInstance().newXPath()
        val warnings = ArrayList<String>()

        for (command in commands) {
            when (command) {
                is XmlAdd -> {
                    val nodes = xpath.evaluate(command.xpath, document, XPathConstants.NODESET) as NodeList
                    if (nodes.length == 0) {
                        warnings += "XPath selected nothing for add: ${command.xpath}"
                        continue
                    }
                    when (command.append) {
                        XmlAppend.FIRST, XmlAppend.LAST -> {
                            val target = nodes.item(0) as? Element
                            if (target == null) {
                                warnings += "XPath did not select an element for add: ${command.xpath}"
                                continue
                            }
                            if (command.append == XmlAppend.FIRST) {
                                val reference = target.firstChild
                                for (spec in command.nodes) {
                                    target.insertBefore(toElement(document, spec), reference)
                                }
                            } else {
                                for (spec in command.nodes) {
                                    target.appendChild(toElement(document, spec))
                                }
                            }
                        }
                        XmlAppend.BEFORE, XmlAppend.AFTER -> {
                            val targets = (0 until nodes.length).map { nodes.item(it) }
                            for (target in targets) {
                                val parent = target.parentNode ?: continue
                                val reference = if (command.append == XmlAppend.BEFORE) target else target.nextSibling
                                for (spec in command.nodes) {
                                    parent.insertBefore(toElement(document, spec), reference)
                                }
                            }
                        }
                    }
                }

                is XmlReplace -> {
                    val nodes = xpath.evaluate(command.xpath, document, XPathConstants.NODESET) as NodeList
                    if (nodes.length == 0) {
                        warnings += "XPath selected nothing for replace: ${command.xpath}"
                        continue
                    }
                    val targets = (0 until nodes.length).map { nodes.item(it) }
                    for (target in targets) {
                        val parent = target.parentNode
                        if (parent == null) {
                            warnings += "Cannot replace a root node: ${command.xpath}"
                            continue
                        }
                        for (spec in command.nodes) {
                            parent.insertBefore(toElement(document, spec), target)
                        }
                        parent.removeChild(target)
                    }
                }

                is XmlRemove -> {
                    val nodes = xpath.evaluate(command.xpath, document, XPathConstants.NODESET) as NodeList
                    if (nodes.length == 0) {
                        warnings += "XPath selected nothing for remove: ${command.xpath}"
                        continue
                    }
                    val targets = (0 until nodes.length).map { nodes.item(it) }
                    for (target in targets) {
                        target.parentNode?.removeChild(target)
                    }
                }
            }
        }

        return SecureXml.serialize(document) to warnings
    }

    private fun toElement(document: Document, spec: XmlSpec): Element {
        val element = document.createElement(spec.name)
        for ((name, value) in spec.attributes) {
            element.setAttribute(name, value)
        }
        if (!spec.text.isNullOrEmpty()) {
            element.appendChild(document.createTextNode(spec.text))
        }
        for (child in spec.children) {
            element.appendChild(toElement(document, child))
        }
        return element
    }
}
