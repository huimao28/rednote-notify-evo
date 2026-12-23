package com.huimaotech.rednotenotifyevo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AndroidAutoCompatAutoPolicyTest {
    @Test fun enablesOnlyForConnectedCarModes() {
        assertEquals(true, AndroidAutoCompatAutoPolicy.simulatedActionsEnabled(AndroidAutoConnectionType.PROJECTION))
        assertEquals(true, AndroidAutoCompatAutoPolicy.simulatedActionsEnabled(AndroidAutoConnectionType.NATIVE))
        assertEquals(false, AndroidAutoCompatAutoPolicy.simulatedActionsEnabled(AndroidAutoConnectionType.NOT_CONNECTED))
        assertNull(AndroidAutoCompatAutoPolicy.simulatedActionsEnabled(AndroidAutoConnectionType.UNKNOWN))
    }

    @Test fun forcedModesIgnoreConnectionState() {
        assertEquals(true, AndroidAutoCompatAutoPolicy.effectiveEnabled(Prefs.ANDROID_AUTO_MODE_ON, AndroidAutoConnectionType.NOT_CONNECTED, false))
        assertEquals(false, AndroidAutoCompatAutoPolicy.effectiveEnabled(Prefs.ANDROID_AUTO_MODE_OFF, AndroidAutoConnectionType.PROJECTION, true))
    }

    @Test fun automaticModeUsesConnectionAndKeepsUnknownValue() {
        assertEquals(true, AndroidAutoCompatAutoPolicy.effectiveEnabled(Prefs.ANDROID_AUTO_MODE_AUTO, AndroidAutoConnectionType.PROJECTION, false))
        assertEquals(false, AndroidAutoCompatAutoPolicy.effectiveEnabled(Prefs.ANDROID_AUTO_MODE_AUTO, AndroidAutoConnectionType.NOT_CONNECTED, true))
        assertEquals(true, AndroidAutoCompatAutoPolicy.effectiveEnabled(Prefs.ANDROID_AUTO_MODE_AUTO, AndroidAutoConnectionType.UNKNOWN, true))
    }
}
