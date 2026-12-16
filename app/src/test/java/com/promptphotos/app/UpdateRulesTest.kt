package com.promptphotos.app

import com.promptphotos.app.update.UpdateRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Version comparison and APK choice for the in-app update popup. */
class UpdateRulesTest {
    @Test fun newerOnlyWhenCodeIsHigher() {
        assertTrue(UpdateRules.isNewer(132, 131))
        assertFalse(UpdateRules.isNewer(131, 131))
        assertFalse(UpdateRules.isNewer(8, 131))
    }

    @Test fun picksArm64OnArm64Phones() {
        assertEquals("a", UpdateRules.pickApk(listOf("arm64-v8a", "armeabi-v7a"), "a", "u"))
    }

    @Test fun picksUniversalElsewhere() {
        assertEquals("u", UpdateRules.pickApk(listOf("armeabi-v7a"), "a", "u"))
        assertEquals("u", UpdateRules.pickApk(listOf("x86_64"), "a", "u"))
        assertEquals("a", UpdateRules.pickApk(listOf("x86_64"), "a", ""))
        assertEquals(null, UpdateRules.pickApk(listOf("x86_64"), "", ""))
    }
}
