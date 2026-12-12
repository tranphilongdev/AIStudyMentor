package com.aistudementor.mentor

import org.junit.Assert.*
import org.junit.Test
import java.time.ZonedDateTime
import java.time.Instant
import java.time.ZoneId

class ReminderTimeTest {
    @Test fun beforeSelectedTimeStaysToday(){
        val now=ZonedDateTime.parse("2026-11-23T18:59:00+07:00[Asia/Bangkok]")
        assertEquals("2026-11-23T12:00:00Z",Instant.ofEpochMilli(nextReminder(now,19,0)).toString())
    }
    @Test fun exactTimeMovesToNextDay(){
        val now=ZonedDateTime.parse("2026-11-23T19:00:00+07:00[Asia/Bangkok]")
        assertEquals("2026-11-24T12:00:00Z",Instant.ofEpochMilli(nextReminder(now,19,0)).toString())
    }
    @Test fun midnightCrossesMonth(){
        val now=ZonedDateTime.parse("2026-11-30T23:59:00+07:00[Asia/Bangkok]")
        val next=Instant.ofEpochMilli(nextReminder(now,0,0)).atZone(ZoneId.of("Asia/Bangkok"))
        assertEquals("2026-12-01T00:00+07:00[Asia/Bangkok]",next.toString())
    }
    @Test(expected=IllegalArgumentException::class) fun invalidHourRejected(){nextReminder(ZonedDateTime.now(),24,0)}
}
