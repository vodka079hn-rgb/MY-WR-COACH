package com.mywrcoach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoachEngineTest {

    @Test
    fun detectChampion_doesNotFalseMatchViInsideVidFilename() {
        val detected = LocalMatchEngine.detectRoleAndChampionFromName("VID_20261213_221744_Wild Rift.mp4")
        assertNull(detected)
    }

    @Test
    fun detectChampion_matchesExactWordBoundaryToken() {
        val detected = LocalMatchEngine.detectRoleAndChampionFromName("WildRift_Ahri_ranked_1080p.mp4")
        assertEquals("Mid" to "Ahri", detected)
    }

    @Test
    fun normalizeWrRole_migratesLegacyAndRejectsUnknownWithoutSilentDefault() {
        assertEquals("Mid", normalizeWrRole("Mid Lane"))
        assertEquals("ADC / Dragon Lane", normalizeWrRole("ADC / Dragon Lane"))
        assertNull(normalizeWrRole("Unknown Lane"))
        assertNull(normalizeWrRole("   "))
    }

    @Test
    fun validateRoleAndChampion_rejectsInvalidPairs() {
        assertTrue(validateRoleAndChampion("Mid", "Ahri").isValid)
        assertFalse(validateRoleAndChampion("Unknown", "Ahri").isValid)
        assertFalse(validateRoleAndChampion("Mid", "Jinx").isValid)
    }

    @Test
    fun pixelRect_andVideoMeta_enforceBoundsOverflowAndFiniteSize() {
        val rect = PixelRect(left = 10, top = 20, width = 200, height = 150)
        assertTrue(rect.validateWithinFrame(1000, 500).isValid)
        assertFalse(rect.validateWithinFrame(150, 500).isValid)

        val overflowRect = PixelRect(left = Int.MAX_VALUE - 5, top = 0, width = 20, height = 10)
        assertFalse(overflowRect.validateWithinFrame(2340, 1080).isValid)

        val baseVideo = LocalVideoMeta(
            uriString = "content://test",
            fileName = "clip.mp4",
            sizeMb = 12.5,
            durationSec = 48,
            width = 2340,
            height = 1080,
            rotationDeg = 0,
            bitrateKbps = 12000,
            qualityLabel = "1080p",
            validationWarning = null
        )
        assertFalse(baseVideo.copy(sizeMb = Double.NaN).validate().isValid)
        assertFalse(baseVideo.copy(sizeMb = Double.POSITIVE_INFINITY).validate().isValid)
        assertFalse(baseVideo.copy(sizeMb = -1.0).validate().isValid)
        assertFalse(baseVideo.copy(durationSec = 0, rotationDeg = 45).validate().isValid)
    }

    @Test(expected = IllegalArgumentException::class)
    fun evidenceReference_forbidsVideoSignalWithoutValidTimestamp() {
        EvidenceReference(
            timestampSec = null,
            sourceKind = EvidenceKind.VIDEO_SIGNAL,
            detail = "مرجع بصري بلا توقيت"
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun matchSituationItem_forbidsVideoSignalWithoutMatchingTimestampRef() {
        MatchSituationItem(
            id = "sit-bad-1",
            timestampSec = 30,
            title = "اختبار تطابق التوقيت",
            causes = listOf("التمركز"),
            attribution = "خطأ اللاعب",
            evidenceKind = EvidenceKind.VIDEO_SIGNAL,
            evidenceLabel = EvidenceKind.VIDEO_SIGNAL.labelAr,
            confidence = ConfidenceLevel.MEDIUM,
            evidenceRefs = emptyList(),
            feedback = "وصف",
            betterAction = "إجراء"
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun skillScoreItem_forbidsNumericScoreWhenEvidenceInsufficient() {
        SkillScoreItem(
            skill = "Farming",
            score = 7,
            evidenceKind = EvidenceKind.INSUFFICIENT_DATA,
            evidenceLabel = EvidenceKind.INSUFFICIENT_DATA.labelAr,
            confidence = ConfidenceLevel.UNVERIFIED,
            evidenceTimestampSec = null,
            note = "يجب أن يرفض النموذج هذه الدرجة"
        )
    }

    @Test
    fun skillDisplayNameAr_andTrainingCatalog_markPatchAsProvisional() {
        assertEquals("التمركز", skillDisplayNameAr("Positioning"))
        assertTrue(trainingDrillsFor("Support").none { it.roleScope == "ADC / Dragon Lane" })
        assertTrue(CoachDataVersions.ANALYSIS_RULES_VERSION.isNotBlank())
        assertFalse(CoachDataVersions.IS_PATCH_TAG_CONFIRMED)
        assertTrue(CoachDataVersions.CURRENT_PATCH_TAG.contains("مؤقت"))
    }

    @Test
    fun validateMatchInput_rejectsSecondsOutOfRangeAndBeyondVideoDuration() {
        val badSec = LocalMatchEngine.validateMatchInput("4", "2", "5", "01", "75", null)
        assertFalse(badSec.first.isValid)

        val shortMeta = LocalVideoMeta(
            uriString = "content://test",
            fileName = "clip.mp4",
            sizeMb = 10.0,
            durationSec = 48,
            width = 2340,
            height = 1080,
            rotationDeg = 0,
            bitrateKbps = 12000,
            qualityLabel = "1080p",
            validationWarning = null
        )
        val beyondDur = LocalMatchEngine.validateMatchInput("4", "2", "5", "01", "10", shortMeta)
        assertFalse(beyondDur.first.isValid)

        val valid = LocalMatchEngine.validateMatchInput("4", "2", "5", "00", "30", shortMeta)
        assertTrue(valid.first.isValid)
        assertNotNull(valid.second)
    }

    @Test
    fun computeMinimapRect_handlesPortraitLetterboxAndMirroredCorner() {
        val landscapeLeft = VideoFrameProcessor.computeMinimapRect(
            frameWidth = 2340,
            frameHeight = 1080,
            rotationDeg = 0,
            placement = MinimapPlacement.TOP_LEFT_STANDARD
        )
        assertTrue(landscapeLeft.left < 100)
        assertTrue(landscapeLeft.width in 400..520)

        val landscapeRight = VideoFrameProcessor.computeMinimapRect(
            frameWidth = 2340,
            frameHeight = 1080,
            rotationDeg = 0,
            placement = MinimapPlacement.TOP_RIGHT_MIRRORED
        )
        assertTrue(landscapeRight.left > 1700)

        val portraitLetterbox = VideoFrameProcessor.computeMinimapRect(
            frameWidth = 1080,
            frameHeight = 1920,
            rotationDeg = 0,
            placement = MinimapPlacement.TOP_LEFT_STANDARD
        )
        assertTrue(portraitLetterbox.top > 400)
    }

    @Test
    fun buildLocalMatchReport_neverFabricatesUnobservableSkillsOrExtraErrors() {
        val params = MatchInputParams(
            role = "ADC / Dragon Lane",
            champion = "Xayah",
            result = "خسارة",
            kills = 3,
            deaths = 6,
            assists = 4,
            focusTimestampSec = 25,
            selectedCause = "التمركز",
            attribution = "خطأ اللاعب",
            playerNote = ""
        )
        val report = LocalMatchEngine.buildLocalMatchReport(params, videoMeta = null, frames = emptyList())

        assertEquals(1, report.situations.size)
        val farming = report.skills.first { it.skill == "Farming" }
        assertNull(farming.score)
        assertEquals(EvidenceKind.INSUFFICIENT_DATA, farming.evidenceKind)
        assertEquals(ConfidenceLevel.UNVERIFIED, farming.confidence)
    }
}
