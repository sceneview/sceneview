package io.github.sceneview.demo.support

import org.junit.Assert.assertEquals
import org.junit.Test

class DonationModeTest {
    @Test fun playStoreUsesPlay() =
        assertEquals(DonationMode.Play, donationMode("com.android.vending"))

    @Test fun packageInstallerUsesExternal() =
        assertEquals(DonationMode.External, donationMode("com.google.android.packageinstaller"))

    @Test fun unknownInstallerUsesExternal() =
        assertEquals(DonationMode.External, donationMode(null))
}
