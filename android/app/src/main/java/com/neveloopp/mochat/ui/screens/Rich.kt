package com.neveloopp.mochat.ui.screens

import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextDecoration

private val marks = Regex("""(https?://[^\s]+[^\s.,;:!?)])|\*\*(.+?)\*\*|`([^`]+)`|~~(.+?)~~|(?<![\p{L}\d_])_(.+?)_(?![\p{L}\d_])|\*([^*\n]+)\*""")

fun rich(text: String): AnnotatedString = buildAnnotatedString {
    var last = 0
    for (m in marks.findAll(text)) {
        append(text.substring(last, m.range.first))
        val (url, bold, code, strike, italic, star) = m.destructured
        when {
            url.isNotEmpty() -> withLink(LinkAnnotation.Url(url, TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline)))) { append(url) }
            bold.isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(bold) }
            code.isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(code) }
            strike.isNotEmpty() -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { append(strike) }
            italic.isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(italic) }
            else -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(star) }
        }
        last = m.range.last + 1
    }
    append(text.substring(last))
}
