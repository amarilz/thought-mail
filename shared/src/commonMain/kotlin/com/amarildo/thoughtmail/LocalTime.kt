package com.amarildo.thoughtmail

/** Formats an instant in the device time zone and language, for example "23 Dec, 07:53". */
internal expect fun localTime(epochMs: Long): String
