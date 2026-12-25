package com.folenzo.app.communities

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.crashlytics.FirebaseCrashlytics
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.GZIPInputStream

/** What Crashlytics itself writes on the phone after a crash, read back: the kind of error, and none of its words. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class CrashOnPhoneTest {
    private fun words(f: File): String {
        val b = f.readBytes()
        return String(if (b.size > 2 && b[0] == 0x1f.toByte() && b[1] == 0x8b.toByte()) GZIPInputStream(ByteArrayInputStream(b)).readBytes() else b)
    }

    @Test fun `the report on the phone has no file name in it`() {
        val phone = ApplicationProvider.getApplicationContext<Application>()
        val before = Thread.getDefaultUncaughtExceptionHandler()
        try {
            Thread.setDefaultUncaughtExceptionHandler { _, _ -> }
            FirebaseApp.initializeApp(phone, FirebaseOptions.Builder().setApplicationId("1:1234567890:android:abcdef1234567890")
                .setApiKey("AIzaSyA0000000000000000000000000000000").setProjectId("demo-folenzo").build())
            FirebaseCrashlytics.getInstance().setCrashlyticsCollectionEnabled(false)
            CrashReports.cleanFirst()
            assertTrue(Thread.getDefaultUncaughtExceptionHandler() is CrashReports.Clean)
            Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), IllegalStateException("Couldn't read Salary-letter-Asha.pdf"))
            val all = (phone.filesDir.walk() + phone.cacheDir.walk()).filter { it.isFile }.map { it.path + "\n" + words(it) }.toList()
            assertTrue("a report was written: ${all.map { it.lineSequence().first() }}", all.any { "java.lang.IllegalStateException" in it })
            assertFalse(all.any { "Salary" in it })
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before)
            FirebaseApp.clearInstancesForTest()
        }
    }
}
