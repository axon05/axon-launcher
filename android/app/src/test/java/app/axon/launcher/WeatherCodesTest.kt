package app.axon.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherCodesTest {
    @Test fun wmoCodesMapToKinds() {
        assertEquals(WeatherKind.CLEAR, WeatherCodes.kind(0))
        assertEquals(WeatherKind.PARTLY_CLOUDY, WeatherCodes.kind(2))
        assertEquals(WeatherKind.CLOUDY, WeatherCodes.kind(3))
        assertEquals(WeatherKind.FOG, WeatherCodes.kind(45))
        assertEquals(WeatherKind.DRIZZLE, WeatherCodes.kind(53))
        assertEquals(WeatherKind.RAIN, WeatherCodes.kind(63))
        assertEquals(WeatherKind.RAIN, WeatherCodes.kind(81))
        assertEquals(WeatherKind.SNOW, WeatherCodes.kind(75))
        assertEquals(WeatherKind.SNOW, WeatherCodes.kind(86))
        assertEquals(WeatherKind.THUNDER, WeatherCodes.kind(95))
        assertEquals(WeatherKind.CLOUDY, WeatherCodes.kind(1234))
    }

    @Test fun unitFollowsTheRegion() {
        assertTrue(WeatherCodes.usesFahrenheit("US"))
        assertFalse(WeatherCodes.usesFahrenheit("DE"))
        assertEquals(70, WeatherCodes.degrees(21.0, fahrenheit = true))
        assertEquals(-1, WeatherCodes.degrees(-1.2, fahrenheit = false))
    }
}
