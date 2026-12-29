package com.neddy.nnotes.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class FdroidReleaseTest {
    private val answer = """{"packageName":"com.neddy.nnotes","suggestedVersionCode":144,"packages":[
        {"versionName":"1.23.0","versionCode":145},{"versionName":"1.22.0","versionCode":144},{"versionName":"1.21.0","versionCode":143}]}"""

    @Test fun onlyANewerSuggestedVersionCounts() {
        assertEquals("1.22.0", newerFdroidRelease(answer, 143))
        assertNull(newerFdroidRelease(answer, 144))
        assertNull(newerFdroidRelease(answer, 145))
    }

    @Test fun anAnswerThatIsNotTheirsIsAnError() {
        assertThrows(org.json.JSONException::class.java) { newerFdroidRelease("{}", 1) }
    }
}
