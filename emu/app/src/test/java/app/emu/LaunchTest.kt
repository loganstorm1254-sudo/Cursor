package app.emu

import androidx.test.core.app.ActivityScenario
import app.emu.ui.LibraryActivity
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LaunchTest {
    @Test
    fun libraryOpens() {
        ActivityScenario.launch(LibraryActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertNotNull(activity.findViewById(android.R.id.content))
            }
        }
    }
}
