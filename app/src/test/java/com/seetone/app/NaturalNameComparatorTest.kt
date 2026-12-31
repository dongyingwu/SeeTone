package com.seetone.app

import com.seetone.app.data.NaturalNameComparator
import org.junit.Assert.assertEquals
import org.junit.Test

class NaturalNameComparatorTest {

    @Test
    fun p2ComesBeforeP10() {
        val input = listOf("p10.mp3", "p2.mp3", "p1.mp3", "p20.flac", "p3.ogg")
        val sorted = input.sortedWith(NaturalNameComparator)
        assertEquals(listOf("p1.mp3", "p2.mp3", "p3.ogg", "p10.mp3", "p20.flac"), sorted)
    }

    @Test
    fun mixedCaseAndSpaces() {
        val input = listOf("Track 10.m4a", "track 2.m4a", "Track 1.m4a", "TRACK 11.m4a")
        val sorted = input.sortedWith(NaturalNameComparator)
        assertEquals(listOf("Track 1.m4a", "track 2.m4a", "Track 10.m4a", "TRACK 11.m4a"), sorted)
    }

    @Test
    fun leadingZerosAndHugeNumbers() {
        val input = listOf("02.flac", "10.flac", "01.flac", "1.flac", "a99999999999999999999999.mp3", "a100000000000000000000000.mp3")
        val sorted = input.sortedWith(NaturalNameComparator)
        assertEquals(
            listOf("1.flac", "01.flac", "02.flac", "10.flac", "a99999999999999999999999.mp3", "a100000000000000000000000.mp3"),
            sorted
        )
    }

    @Test
    fun chineseAndPrefixMixed() {
        val input = listOf("第10章.mp3", "第2章.mp3", "第1章.mp3")
        val sorted = input.sortedWith(NaturalNameComparator)
        assertEquals(listOf("第1章.mp3", "第2章.mp3", "第10章.mp3"), sorted)
    }
}
