package com.magsin.vpn.ui.util

import org.junit.Assert.assertEquals
import org.junit.Test

/** Formatting used by the ongoing notification must stay stable and compact. */
class FormatsTest {

    @Test
    fun speedCompact_usesBytesForTinyValues() {
        assertEquals("0 B/s", Formats.speedCompact(0))
        assertEquals("512 B/s", Formats.speedCompact(512))
    }

    @Test
    fun speedCompact_usesKilobytesUpToAMegabyte() {
        assertEquals("1 KB/s", Formats.speedCompact(1024))
        assertEquals("84 KB/s", Formats.speedCompact(84 * 1024))
        assertEquals("1023 KB/s", Formats.speedCompact(1023 * 1024))
    }

    @Test
    fun speedCompact_usesMegabytesWithOneDecimal() {
        assertEquals("1.0 MB/s", Formats.speedCompact(1024L * 1024))
        assertEquals("3.5 MB/s", Formats.speedCompact((3.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun speedCompact_neverGoesNegative() {
        assertEquals("0 B/s", Formats.speedCompact(-5))
    }

    @Test
    fun duration_isZeroPadded() {
        assertEquals("00:00:00", Formats.duration(0))
        assertEquals("00:01:05", Formats.duration(65))
        assertEquals("02:03:04", Formats.duration(2 * 3600 + 3 * 60 + 4))
    }

    @Test
    fun bytes_handlesZeroAndNull() {
        assertEquals("—", Formats.bytes(null))
        assertEquals("0 MB", Formats.bytes(0))
        assertEquals("1.0 GB", Formats.bytes(1024L * 1024 * 1024))
    }
}
