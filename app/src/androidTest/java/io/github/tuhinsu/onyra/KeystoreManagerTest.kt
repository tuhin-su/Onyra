package io.github.tuhinsu.onyra

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.tuhinsu.corecommunication.core.crypto.KeystoreManager
import org.junit.Assert.assertArrayEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KeystoreManagerTest {
    @Test
    fun wrapAndUnwrapRoundTripWithAndroidKeystore() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val ks = KeystoreManager(context)
        val secret = "ed25519-private-key-material".toByteArray()
        val wrapped = ks.wrap(secret)
        val unwrapped = ks.unwrap(wrapped)
        assertArrayEquals(secret, unwrapped)
    }
}
