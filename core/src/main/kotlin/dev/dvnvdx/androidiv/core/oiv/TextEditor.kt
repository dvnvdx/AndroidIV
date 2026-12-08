package dev.dvnvdx.androidiv.core.oiv

internal data class TextLine(var text: String, var ending: String)

internal data class EditResult(val output: String, val warnings: List<String>)

internal object TextEditor {
    fun apply(bytes: ByteArray, commands: List<TextCommand>): Pair<ByteArray, List<String>> {
        val decoded = TextCodec.decode(bytes)
        val lines = splitLines(decoded.text).toMutableList()
        val warnings = ArrayList<String>()
        val defaultEnding = when {
            lines.any { it.ending == "\r\n" } -> "\r\n"
            lines.any { it.ending == "\n" } -> "\n"
            lines.any { it.ending == "\r" } -> "\r"
            else -> "\n"
        }

        for (command in commands) {
            when (command) {
                is TextAdd -> lines.add(TextLine(command.text, defaultEnding))

                is TextInsert -> {
                    val index = lines.indexOfFirst {
                        Wildcard.matches(command.condition, command.line, it.text)
                    }
                    if (index < 0) {
                        warnings += "Line not found for insert: '${command.line}'"
                    } else {
                        val at = if (command.where == Where.BEFORE) index else index + 1
                        lines.add(at, TextLine(command.text, defaultEnding))
                    }
                }

                is TextReplace -> {
                    val index = lines.indexOfFirst {
                        Wildcard.matches(command.condition, command.line, it.text)
                    }
                    if (index < 0) {
                        warnings += "Line not found for replace: '${command.line}'"
                    } else {
                        lines[index].text = command.text
                    }
                }

                is TextDelete -> {
                    val before = lines.size
                    lines.removeAll { Wildcard.matches(command.condition, command.line, it.text) }
                    if (lines.size == before) {
                        warnings += "Line not found for delete: '${command.line}'"
                    }
                }
            }
        }

        val output = joinLines(lines)
        return TextCodec.encode(output, decoded) to warnings
    }

    private fun splitLines(text: String): List<TextLine> {
        if (text.isEmpty()) return emptyList()
        val lines = ArrayList<TextLine>()
        var start = 0
        var index = 0
        while (index < text.length) {
            when (text[index]) {
                '\r' -> {
                    val crlf = index + 1 < text.length && text[index + 1] == '\n'
                    lines.add(TextLine(text.substring(start, index), if (crlf) "\r\n" else "\r"))
                    index += if (crlf) 2 else 1
                    start = index
                }
                '\n' -> {
                    lines.add(TextLine(text.substring(start, index), "\n"))
                    index++
                    start = index
                }
                else -> index++
            }
        }
        if (start < text.length) {
            lines.add(TextLine(text.substring(start), ""))
        }
        return lines
    }

    private fun joinLines(lines: List<TextLine>): String = buildString {
        for (line in lines) {
            append(line.text)
            append(line.ending)
        }
    }
}
