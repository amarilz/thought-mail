package com.amarildo.thoughtmail

import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.dateWithTimeIntervalSince1970

internal actual fun localTime(epochMs: Long): String =
    NSDateFormatter().apply { dateFormat = "d MMM, HH:mm" }
        .stringFromDate(NSDate.dateWithTimeIntervalSince1970(epochMs / 1000.0))
