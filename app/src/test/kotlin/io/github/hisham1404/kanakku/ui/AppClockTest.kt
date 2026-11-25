package io.github.hisham1404.kanakku.ui

import io.github.hisham1404.kanakku.parser.IST
import org.junit.Test
import java.time.Clock
import kotlin.test.assertEquals

/** The app runs on the phone's own clock, read in India's time zone (decision 25). */
class AppClockTest {

    @Test
    fun theAppRunsOnTheSystemClockInIndia() {
        // Two system clocks are equal when their zones are; a fixed clock, such as the sample's, never is.
        assertEquals(Clock.system(IST), AppClock)
    }
}
