package com.chinesepoetry.tv.data

/** Count Unicode code points so a supplementary character occupies one verse position. */
internal fun String.hasExactlyHanCharacters(count: Int): Boolean {
    var offset = 0
    repeat(count) {
        if (offset >= length) return false
        val codePoint = Character.codePointAt(this, offset)
        if (!isHan(codePoint)) return false
        offset += Character.charCount(codePoint)
    }
    return offset == length
}

// Pin Script=Han across Android versions, independent of the device's ICU and regex support.
// https://www.unicode.org/Public/17.0.0/ucd/Scripts.txt
private fun isHan(codePoint: Int): Boolean = when (codePoint) {
    in 0x4E00..0x9FFF, in 0x3400..0x4DBF,
    in 0xF900..0xFA6D, in 0xFA70..0xFAD9,
    in 0x2E80..0x2E99, in 0x2E9B..0x2EF3, in 0x2F00..0x2FD5,
    0x3005, 0x3007, in 0x3021..0x3029, in 0x3038..0x303B,
    in 0x16FE2..0x16FE3, in 0x16FF0..0x16FF6,
    in 0x20000..0x2A6DF, in 0x2A700..0x2B81D, in 0x2B820..0x2CEAD,
    in 0x2CEB0..0x2EBE0, in 0x2EBF0..0x2EE5D, in 0x2F800..0x2FA1D,
    in 0x30000..0x3134A, in 0x31350..0x33479 -> true
    else -> false
}
