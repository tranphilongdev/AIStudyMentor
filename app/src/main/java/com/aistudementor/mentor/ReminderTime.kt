package com.aistudementor.mentor

import java.time.ZonedDateTime

fun nextReminder(now:ZonedDateTime,hour:Int,minute:Int):Long {
    require(hour in 0..23 && minute in 0..59)
    var next=now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
    if(!next.isAfter(now))next=next.plusDays(1)
    return next.toInstant().toEpochMilli()
}
