package com.epicscanner.offline.data.db

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.epicscanner.offline.data.model.IntegrityStatus
import com.epicscanner.offline.data.model.SearchOutcome
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RobolectricEpicDatabaseTest {

    private lateinit var helper: EpicDatabaseHelper
    private lateinit var repository: SqliteEpicRepository

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        helper = EpicDatabaseHelper(context)
        repository = SqliteEpicRepository(helper)
    }

    @After
    fun tearDown() {
        helper.close()
    }

    @Test
    fun bundledDatabaseWarmsUpAndVerifiesIntegrity() = runTest {
        val meta = repository.warmup()
        assertEquals(IntegrityStatus.VERIFIED, meta.integrityStatus)
        assertTrue(meta.sqliteQuickCheckOk)
        assertEquals(18748, meta.totalRecords)
        assertEquals(18744, meta.uniqueEpics)
        assertEquals(4, meta.duplicateEpicGroups)
        assertEquals("epic_data_1.pdf", meta.sourcePdfFilename)
        assertEquals(meta.expectedRecordsSha256, meta.actualRecordsSha256)
    }

    @Test
    fun exactLookupReturnsSingleMatchForRealPhotoEpic() = runTest {
        val outcome = repository.lookupExact("XBL2873313")
        assertTrue(outcome is SearchOutcome.Found)
        val found = outcome as SearchOutcome.Found
        assertFalse(found.hasDuplicates)
        assertEquals(1, found.records.size)
        assertEquals(14529, found.records.single().serialNumber)
        assertEquals(302, found.records.single().partNumber)
        assertEquals(251, found.records.single().sourcePage)
    }

    @Test
    fun exactLookupNormalizesCaseAndWhitespaceAndSupportsNonXblPrefixes() = runTest {
        val whitespaceInput = repository.lookupExact(" xbl 2873313 ")
        assertTrue(whitespaceInput is SearchOutcome.Found)
        assertEquals(14529, (whitespaceInput as SearchOutcome.Found).records.single().serialNumber)

        val tso = repository.lookupExact("TSO1643865") as SearchOutcome.Found
        assertEquals(11630, tso.records.single().serialNumber)

        val uky = repository.lookupExact("UKY7491921") as SearchOutcome.Found
        assertEquals(12010, uky.records.single().serialNumber)

        val ixe = repository.lookupExact("IXE2561850") as SearchOutcome.Found
        assertEquals(14473, ixe.records.single().serialNumber)

        val ydg = repository.lookupExact("YDG3557295") as SearchOutcome.Found
        assertEquals(18634, ydg.records.single().serialNumber)
    }

    @Test
    fun duplicateEpicReturnsAllMatchingSerialNumbersAndFlagsDuplicate() = runTest {
        val outcome = repository.lookupExact("XBL2764587")
        assertTrue(outcome is SearchOutcome.Found)
        val found = outcome as SearchOutcome.Found
        assertTrue(found.hasDuplicates)
        assertEquals(listOf(1742, 1789), found.records.map { it.serialNumber })

        val dup2 = repository.lookupExact("XBL2756815") as SearchOutcome.Found
        assertTrue(dup2.hasDuplicates)
        assertEquals(listOf(3910, 4359), dup2.records.map { it.serialNumber })
    }

    @Test
    fun nonExistentAndNearMatchReturnNotFoundStrictly() = runTest {
        assertTrue(repository.lookupExact("XBL0000000") is SearchOutcome.NotFound)
        assertTrue(repository.lookupExact("XBL28733I3") is SearchOutcome.NotFound)
    }
}
