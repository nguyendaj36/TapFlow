package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ActionType
import com.example.data.AppDatabase
import com.example.data.AutomationProfileEntity
import com.example.data.AutomationStepEntity
import com.example.data.ProfileMode
import com.example.data.RepeatMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun readAppNameFromContext() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("TapFlow", appName)
    }

    @Test
    fun saveAndObserveProfileWithSteps() = runTest {
        val dao = db.automationDao()
        val profile = AutomationProfileEntity(
            name = "Chuỗi test",
            mode = ProfileMode.MULTI_SEQUENCE,
            repeatMode = RepeatMode.COUNT,
            repeatCount = 10,
        )
        val steps = listOf(
            AutomationStepEntity(
                profileId = 0L,
                orderIndex = 0,
                actionType = ActionType.TAP,
                x = 240f,
                y = 480f,
                delayAfterMs = 200L,
            ),
            AutomationStepEntity(
                profileId = 0L,
                orderIndex = 1,
                actionType = ActionType.KEY_BACK,
                delayAfterMs = 300L,
            ),
        )

        val savedId = dao.saveProfileWithSteps(profile, steps)
        val loaded = dao.observeProfile(savedId).first()
        assertNotNull(loaded)
        assertEquals("Chuỗi test", loaded?.profile?.name)
        assertEquals(2, loaded?.steps?.size)
        assertEquals(ActionType.KEY_BACK, loaded?.steps?.get(1)?.actionType)
    }
}
