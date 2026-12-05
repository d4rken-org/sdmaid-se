package eu.darken.sdmse.analyzer.core.content

import android.content.Context
import android.content.res.Resources
import eu.darken.sdmse.analyzer.R
import eu.darken.sdmse.common.ByteFormatter
import eu.darken.sdmse.common.files.local.LocalPath
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import testhelpers.BaseTest

class ContentDeleteTaskResultTest : BaseTest() {

    private val res = mockk<Resources>().apply {
        every { getQuantityString(any(), any(), *anyVararg()) } answers {
            val quantity = secondArg<Int>()
            when (firstArg<Int>()) {
                eu.darken.sdmse.common.R.plurals.general_delete_success_deleted_x -> "Deleted $quantity items."
                eu.darken.sdmse.common.R.plurals.general_result_x_space_freed -> "Freed 2 KB space."
                R.plurals.analyzer_content_delete_failed_x_items -> "$quantity items couldn't be deleted."
                else -> "unknown"
            }
        }
    }

    private val context = mockk<Context>().apply {
        every { resources } returns res
    }

    @BeforeEach
    fun setup() {
        mockkObject(ByteFormatter)
        every { ByteFormatter.formatSize(any(), any(), any()) } returns ("2 KB" to 2)
    }

    @AfterEach
    fun teardown() {
        unmockkObject(ByteFormatter)
    }

    private fun result(failedCount: Int) = ContentDeleteTask.Result(
        affectedSpace = 2048L,
        affectedPaths = setOf(
            LocalPath.build("storage", "emulated", "0", "a"),
            LocalPath.build("storage", "emulated", "0", "b"),
            LocalPath.build("storage", "emulated", "0", "c"),
        ),
        failedCount = failedCount,
    )

    @Test
    fun `failed items are mentioned after the deleted and freed clauses`() {
        result(failedCount = 2).primaryInfo.get(context) shouldBe
            "Deleted 3 items. Freed 2 KB space. 2 items couldn't be deleted."
    }

    @Test
    fun `without failures the summary is unchanged`() {
        result(failedCount = 0).primaryInfo.get(context) shouldBe "Deleted 3 items. Freed 2 KB space."
    }
}
