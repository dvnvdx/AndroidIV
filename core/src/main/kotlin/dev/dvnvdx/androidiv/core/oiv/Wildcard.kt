package dev.dvnvdx.androidiv.core.oiv

import java.util.regex.Pattern

internal object Wildcard {
    fun matches(condition: MatchCondition, pattern: String, value: String): Boolean = when (condition) {
        MatchCondition.EQUAL -> value == pattern
        MatchCondition.STARTS_WITH -> value.startsWith(pattern)
        MatchCondition.MASK -> mask(pattern).matcher(value).matches()
    }

    /**
     * Delphi-style mask used by OIV: `*` matches any run of characters and `?` matches exactly one.
     * Matching is case-insensitive.
     */
    fun mask(pattern: String): Pattern {
        val regex = StringBuilder("^")
        for (ch in pattern) {
            when (ch) {
                '*' -> regex.append(".*")
                '?' -> regex.append('.')
                else -> regex.append(Pattern.quote(ch.toString()))
            }
        }
        regex.append('$')
        return Pattern.compile(regex.toString(), Pattern.CASE_INSENSITIVE or Pattern.DOTALL)
    }
}
