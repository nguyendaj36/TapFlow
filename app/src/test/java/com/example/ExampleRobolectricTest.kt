package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ActionType
import com.example.data.AppDatabase
import com.example.data.AppLanguage
import com.example.data.AutomationProfileEntity
import com.example.data.AutomationStepEntity
import com.example.data.ProfileMode
import com.example.data.RecordedStroke
import com.example.data.RepeatMode
import com.example.data.ScriptImportResult
import com.example.data.ScriptJsonCodec
import com.example.service.AutoTapAccessibilityService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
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

    @Test
    fun saveActionSimulationProfileWithPolyline() = runTest {
        val dao = db.automationDao()
        val poly = listOf(100f to 200f, 180f to 340f, 260f to 520f)
        val profile = AutomationProfileEntity(
            name = "Mô phỏng hành động",
            mode = ProfileMode.ACTION_SIMULATION,
            repeatMode = RepeatMode.DURATION_SECONDS,
            durationSeconds = 90,
        )
        val steps = listOf(
            AutomationStepEntity(
                profileId = 0L,
                orderIndex = 0,
                actionType = ActionType.TAP,
                x = 300f,
                y = 600f,
                holdDurationMs = 55L,
                delayAfterMs = 240L,
            ),
            AutomationStepEntity(
                profileId = 0L,
                orderIndex = 1,
                actionType = ActionType.SWIPE,
                x = 100f,
                y = 200f,
                endX = 260f,
                endY = 520f,
                holdDurationMs = 420L,
                delayAfterMs = 500L,
                pathPoints = AutomationStepEntity.encodePathPoints(poly),
            ),
            AutomationStepEntity(
                profileId = 0L,
                orderIndex = 2,
                actionType = ActionType.KEY_BACK,
                delayAfterMs = 350L,
            ),
        )

        val savedId = dao.saveProfileWithSteps(profile, steps)
        val loaded = dao.observeProfile(savedId).first()
        assertNotNull(loaded)
        assertEquals(ProfileMode.ACTION_SIMULATION, loaded?.profile?.mode)
        assertEquals(RepeatMode.DURATION_SECONDS, loaded?.profile?.repeatMode)
        assertEquals(90, loaded?.profile?.durationSeconds)
        assertEquals(3, loaded?.steps?.size)
        assertEquals(3, loaded?.steps?.get(1)?.decodePathPoints()?.size)
    }

    @Test
    fun saveAndDecodeMultiTouchPinchZoom() = runTest {
        val dao = db.automationDao()
        val finger1 = RecordedStroke(
            startOffsetMs = 0L,
            durationMs = 420L,
            points = listOf(420f to 820f, 320f to 700f, 220f to 580f),
        )
        val finger2 = RecordedStroke(
            startOffsetMs = 15L,
            durationMs = 410L,
            points = listOf(620f to 1080f, 740f to 1200f, 840f to 1320f),
        )
        val profile = AutomationProfileEntity(
            name = "Thu phóng 2 ngón",
            mode = ProfileMode.ACTION_SIMULATION,
        )
        val step = AutomationStepEntity(
            profileId = 0L,
            orderIndex = 0,
            actionType = ActionType.MULTI_TOUCH,
            label = "2F 1",
            x = 420f,
            y = 820f,
            endX = 620f,
            endY = 1080f,
            holdDurationMs = 425L,
            delayAfterMs = 400L,
            pathPoints = AutomationStepEntity.encodeMultiStrokes(listOf(finger1, finger2)),
        )

        val savedId = dao.saveProfileWithSteps(profile, listOf(step))
        val loadedStep = dao.observeProfile(savedId).first()?.steps?.singleOrNull()
        assertNotNull(loadedStep)
        assertEquals(ActionType.MULTI_TOUCH, loadedStep?.actionType)
        val decoded = loadedStep?.decodeMultiStrokes().orEmpty()
        assertEquals(2, decoded.size)
        assertEquals(0L, decoded[0].startOffsetMs)
        assertEquals(420L, decoded[0].durationMs)
        assertEquals(3, decoded[0].points.size)
        assertEquals(15L, decoded[1].startOffsetMs)
        assertEquals(410L, decoded[1].durationMs)
        assertEquals(3, decoded[1].points.size)
        assertEquals(0, loadedStep?.decodePathPoints()?.size)
    }

    @Test
    fun shiftedToPreservesMultiTouchAndSwipeStrokes() {
        val finger1 = RecordedStroke(0L, 300L, listOf(100f to 200f, 150f to 250f))
        val finger2 = RecordedStroke(10L, 300L, listOf(300f to 400f, 350f to 450f))
        val multiStep = AutomationStepEntity(
            profileId = 1L,
            orderIndex = 0,
            actionType = ActionType.MULTI_TOUCH,
            x = 100f,
            y = 200f,
            endX = 300f,
            endY = 400f,
            pathPoints = AutomationStepEntity.encodeMultiStrokes(listOf(finger1, finger2)),
        )
        val moved = multiStep.shiftedTo(150f, 260f)
        assertEquals(150f, moved.x, 0.01f)
        assertEquals(260f, moved.y, 0.01f)
        assertEquals(350f, moved.endX, 0.01f)
        assertEquals(460f, moved.endY, 0.01f)
        val movedStrokes = moved.decodeMultiStrokes()
        assertEquals(2, movedStrokes.size)
        assertEquals(200f to 310f, movedStrokes[0].points[1])
        assertEquals(400f to 510f, movedStrokes[1].points[1])
    }

    @Test
    fun withHoldDurationScalesMultiTouchAndPreservesDistinctDurations() {
        val fastTap = AutomationStepEntity(
            profileId = 1L,
            orderIndex = 0,
            actionType = ActionType.TAP,
            holdDurationMs = 45L,
            delayAfterMs = 120L,
        )
        val fastSwipe = AutomationStepEntity(
            profileId = 1L,
            orderIndex = 1,
            actionType = ActionType.SWIPE,
            holdDurationMs = 75L,
            delayAfterMs = 250L,
        ).withHoldDuration(80L)
        val longDrag = AutomationStepEntity(
            profileId = 1L,
            orderIndex = 2,
            actionType = ActionType.SWIPE,
            holdDurationMs = 8500L,
            delayAfterMs = 600L,
        ).withHoldDuration(8500L)

        val finger1 = RecordedStroke(0L, 400L, listOf(100f to 200f, 180f to 260f))
        val finger2 = RecordedStroke(20L, 380L, listOf(300f to 400f, 360f to 460f))
        val multi = AutomationStepEntity(
            profileId = 1L,
            orderIndex = 3,
            actionType = ActionType.MULTI_TOUCH,
            holdDurationMs = 400L,
            delayAfterMs = 300L,
            pathPoints = AutomationStepEntity.encodeMultiStrokes(listOf(finger1, finger2)),
        ).withHoldDuration(800L)

        assertEquals(80L, fastSwipe.holdDurationMs)
        assertEquals(8500L, longDrag.holdDurationMs)
        assertEquals(800L, multi.holdDurationMs)

        val scaledStrokes = multi.decodeMultiStrokes()
        assertEquals(2, scaledStrokes.size)
        assertEquals(800L, scaledStrokes[0].durationMs)
        assertEquals(40L, scaledStrokes[1].startOffsetMs)
        assertEquals(760L, scaledStrokes[1].durationMs)

        val profileWithSteps = com.example.data.AutomationProfileWithSteps(
            profile = AutomationProfileEntity(id = 1L, name = "Mixed Timing"),
            rawSteps = listOf(fastTap, fastSwipe, longDrag, multi),
        )
        assertEquals(
            (45L + 120L) + (80L + 250L) + (8500L + 600L) + (800L + 300L),
            profileWithSteps.estimatedCycleMs,
        )
    }

    @Test
    fun preservesRecordedTimelineGapsAndZeroJitterForActionSimulation() = runTest {
        val dao = db.automationDao()
        val profile = AutomationProfileEntity(
            name = "Bản ghi thời gian thực",
            mode = ProfileMode.ACTION_SIMULATION,
            randomDelayMaxMs = 0,
            randomOffsetPx = 0,
        )
        val steps = listOf(
            AutomationStepEntity(
                profileId = 0L,
                orderIndex = 0,
                actionType = ActionType.TAP,
                x = 200f,
                y = 400f,
                holdDurationMs = 45L,
                delayAfterMs = 1000L,
            ),
            AutomationStepEntity(
                profileId = 0L,
                orderIndex = 1,
                actionType = ActionType.SWIPE,
                x = 200f,
                y = 400f,
                endX = 500f,
                endY = 400f,
                holdDurationMs = 350L,
                delayAfterMs = 3000L,
            ),
            AutomationStepEntity(
                profileId = 0L,
                orderIndex = 2,
                actionType = ActionType.LONG_PRESS,
                x = 500f,
                y = 700f,
                holdDurationMs = 1200L,
                delayAfterMs = 500L,
            ),
        )

        val savedId = dao.saveProfileWithSteps(profile, steps)
        val loaded = dao.observeProfile(savedId).first()
        assertNotNull(loaded)
        assertEquals(0, loaded?.profile?.randomDelayMaxMs)
        assertEquals(0, loaded?.profile?.randomOffsetPx)
        assertEquals(1000L, loaded?.steps?.get(0)?.delayAfterMs)
        assertEquals(3000L, loaded?.steps?.get(1)?.delayAfterMs)
        assertEquals(500L, loaded?.steps?.get(2)?.delayAfterMs)
        assertEquals(45L + 1000L + 350L + 3000L + 1200L + 500L, loaded?.estimatedCycleMs)
    }

    @Test
    fun scriptJsonRoundTripPreservesTemplateAndAllActionTypes() = runTest {
        val dao = db.automationDao()
        val templateJson = ScriptJsonCodec.buildTemplateJson(
            language = AppLanguage.VI,
            screenWidth = 1080f,
            screenHeight = 2400f,
        )

        val decoded = ScriptJsonCodec.decodeAndValidate("\uFEFF$templateJson", AppLanguage.VI)
        assertTrue("Expected Success but got $decoded", decoded is ScriptImportResult.Success)
        val imported = decoded as ScriptImportResult.Success

        assertEquals("Kịch bản mẫu TapFlow", imported.profile.name)
        assertEquals(ProfileMode.ACTION_SIMULATION, imported.profile.mode)
        assertEquals(RepeatMode.COUNT, imported.profile.repeatMode)
        assertEquals(3, imported.profile.repeatCount)
        assertEquals(5, imported.steps.size)

        val savedId = dao.saveProfileWithSteps(imported.profile, imported.steps)
        val loaded = dao.observeProfile(savedId).first()
        assertNotNull(loaded)

        val reEncoded = ScriptJsonCodec.encodeProfile(loaded!!)
        val reDecoded = ScriptJsonCodec.decodeAndValidate(reEncoded, AppLanguage.VI)
        assertTrue("Expected Success on re-decode but got $reDecoded", reDecoded is ScriptImportResult.Success)
        val roundTripped = reDecoded as ScriptImportResult.Success

        assertEquals(imported.profile.name, roundTripped.profile.name)
        assertEquals(imported.profile.mode, roundTripped.profile.mode)
        assertEquals(imported.profile.repeatMode, roundTripped.profile.repeatMode)
        assertEquals(imported.profile.repeatCount, roundTripped.profile.repeatCount)
        assertEquals(5, roundTripped.steps.size)
        assertEquals(ActionType.TAP, roundTripped.steps[0].actionType)
        assertEquals(ActionType.LONG_PRESS, roundTripped.steps[1].actionType)
        assertEquals(ActionType.SWIPE, roundTripped.steps[2].actionType)
        assertEquals(3, roundTripped.steps[2].decodePathPoints().size)
        assertEquals(ActionType.MULTI_TOUCH, roundTripped.steps[3].actionType)
        assertEquals(2, roundTripped.steps[3].decodeMultiStrokes().size)
        assertEquals(ActionType.KEY_BACK, roundTripped.steps[4].actionType)
    }

    @Test
    fun scriptJsonDecodeRejectsInvalidPayloadsWithClearErrors() {
        val cases = listOf(
            "empty" to "   ",
            "malformed" to "{ not valid json",
            "wrong schemaVersion" to """{"schemaVersion":99,"name":"A","steps":[{"actionType":"TAP","x":10,"y":20}]}""",
            "blank name" to """{"schemaVersion":1,"name":"   ","steps":[{"actionType":"TAP","x":10,"y":20}]}""",
            "invalid mode" to """{"schemaVersion":1,"name":"A","mode":"UNKNOWN","steps":[{"actionType":"TAP","x":10,"y":20}]}""",
            "invalid actionType" to """{"schemaVersion":1,"name":"A","steps":[{"actionType":"FLY","x":10,"y":20}]}""",
            "empty steps" to """{"schemaVersion":1,"name":"A","steps":[]}""",
            "negative delayAfterMs" to """{"schemaVersion":1,"name":"A","steps":[{"actionType":"TAP","x":10,"y":20,"delayAfterMs":-5}]}""",
            "swipe missing endpoints" to """{"schemaVersion":1,"name":"A","steps":[{"actionType":"SWIPE","x":10,"y":20}]}""",
            "multi-touch empty strokes" to """{"schemaVersion":1,"name":"A","steps":[{"actionType":"MULTI_TOUCH","strokes":[]}]}""",
        )

        cases.forEach { (caseName, payload) ->
            val result = ScriptJsonCodec.decodeAndValidate(payload, AppLanguage.VI)
            assertTrue("Expected Error for case '$caseName' but got $result", result is ScriptImportResult.Error)
            val err = result as ScriptImportResult.Error
            assertTrue("Expected non-blank error message for '$caseName'", err.message.isNotBlank())
        }
    }

    @Test
    fun scriptJsonSuggestedFileNameNormalizesVietnameseText() {
        assertEquals("kich_ban_farm_1.json", ScriptJsonCodec.suggestedFileName("Kịch bản Farm #1"))
        assertEquals("tapflow_script.json", ScriptJsonCodec.suggestedFileName("!!!"))
    }

    @Test
    fun executionSettleDelayWaitsLongerWhenOverlayChangesTouchability() {
        val withOverlayChange = AutoTapAccessibilityService.initialExecutionSettleMs(true)
        val withoutOverlayChange = AutoTapAccessibilityService.initialExecutionSettleMs(false)
        assertTrue("Expected overlay commit settle >= 100ms, got $withOverlayChange", withOverlayChange >= 100L)
        assertTrue("Expected play transition settle >= 40ms, got $withoutOverlayChange", withoutOverlayChange >= 40L)
        assertTrue("Expected overlay commit settle > play transition settle", withOverlayChange > withoutOverlayChange)
        assertTrue("Expected retry delay >= 40ms", AutoTapAccessibilityService.GESTURE_RETRY_DELAY_MS >= 40L)
    }
}
