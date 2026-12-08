package pl.wieczorek.planerpodrozy.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.wieczorek.planerpodrozy.domain.model.Trip
import java.time.Instant
import java.time.LocalDate

class TripDayCountTest {
    @Test
    fun tripFrom12To18JulyHas7Days() {
        val trip = Trip(
            id = 1,
            name = "Włochy",
            startDate = LocalDate.of(2026, 7, 12),
            endDate = LocalDate.of(2026, 7, 18),
            videoPath = null,
            voiceNotePath = null,
            createdAt = Instant.EPOCH,
        )
        assertEquals(7, trip.dayCount)
    }
}
