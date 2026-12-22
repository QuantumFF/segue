package com.quantumff.segue

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Loads the network security config the way the platform does, from the merged manifest. The classes
 * that do it are hidden from the SDK, hence the reflection.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class NetworkSecurityConfigTest {
    private val baseConfig: Any = run {
        val source = Class.forName("android.security.net.config.ManifestConfigSource")
            .getConstructor(Context::class.java)
            .newInstance(ApplicationProvider.getApplicationContext<Context>())
        val applicationConfig = Class.forName("android.security.net.config.ApplicationConfig")
            .getConstructor(Class.forName("android.security.net.config.ConfigSource"))
            .newInstance(source)
        applicationConfig.javaClass
            .getMethod("getConfigForHostname", String::class.java)
            .invoke(applicationConfig, "music.example.com")!!
    }

    @Test
    fun `trusts system and user certificate authorities`() {
        val trusted = (baseConfig.field("mCertificatesEntryRefs") as List<*>)
            .map { it!!.field("mSource").javaClass.simpleName }

        assertThat(trusted).containsExactly("SystemCertificateSource", "UserCertificateSource")
    }

    @Test
    fun `allows servers on plain http`() {
        val permitted = baseConfig.javaClass.getMethod("isCleartextTrafficPermitted").invoke(baseConfig)

        assertThat(permitted).isEqualTo(true)
    }

    private fun Any.field(name: String): Any =
        javaClass.getDeclaredField(name).apply { isAccessible = true }.get(this)!!
}
