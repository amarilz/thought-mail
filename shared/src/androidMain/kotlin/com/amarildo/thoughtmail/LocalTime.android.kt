package com.amarildo.thoughtmail

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal actual fun localTime(epochMs: Long): String =
    DateTimeFormatter.ofPattern("d MMM, HH:mm").withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(epochMs))
