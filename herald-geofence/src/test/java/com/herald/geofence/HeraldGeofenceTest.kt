package com.herald.geofence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeraldGeofenceTest {
    private val store = GeofenceItem("g1", "Store 12", 40.7, -74.0, 200f)

    @Test
    fun parsesTheServerBodyAndTheCachedCopy() {
        val body = """{"data":{"enabled":true,"geofences":[{"id":"g1","name":"Store 12","latitude":40.7,"longitude":-74,"radiusMeters":200}]}}"""
        val list = GeofenceList.parse(body)
        assertEquals(GeofenceList(true, listOf(store)), list)
        assertEquals(list, GeofenceList.parse(list!!.toJson()))
        assertEquals(false, GeofenceList.parse("""{"data":{"enabled":false,"geofences":[]}}""")?.enabled)
        assertNull(GeofenceList.parse("nope"))
    }

    @Test
    fun rateLimitsEachTransitionForFiveMinutes() {
        val t = 1_000_000L
        val last = mapOf("g1:\$geofence_enter" to t)
        assertFalse(GeofenceRateLimit.allows("g1:\$geofence_enter", t + 299_000, last))
        assertTrue(GeofenceRateLimit.allows("g1:\$geofence_enter", t + 300_000, last))
        assertTrue(GeofenceRateLimit.allows("g1:\$geofence_exit", t, last))
        assertTrue(GeofenceRateLimit.allows("g2:\$geofence_enter", t, last))
    }
}
