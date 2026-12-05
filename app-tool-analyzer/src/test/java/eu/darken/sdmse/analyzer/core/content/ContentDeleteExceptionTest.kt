package eu.darken.sdmse.analyzer.core.content

import android.content.Context
import android.content.res.Resources
import eu.darken.sdmse.analyzer.R
import eu.darken.sdmse.common.files.APath
import eu.darken.sdmse.common.files.WriteException
import eu.darken.sdmse.common.files.local.LocalPath
import eu.darken.sdmse.exclusion.ui.PathExclusionEditorRoute
import eu.darken.sdmse.exclusion.ui.editor.path.PathExclusionEditorOptions
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import testhelpers.BaseTest
import java.io.IOException

class ContentDeleteExceptionTest : BaseTest() {

    private val res = mockk<Resources>().apply {
        every { getQuantityString(any(), any(), *anyVararg()) } answers {
            val quantity = secondArg<Int>()
            when (firstArg<Int>()) {
                eu.darken.sdmse.common.R.plurals.general_delete_success_deleted_x -> "Deleted $quantity items."
                R.plurals.analyzer_content_delete_failed_x_items -> "$quantity items couldn't be deleted."
                R.plurals.analyzer_content_delete_failed_more_x -> "…and $quantity more."
                else -> "unknown"
            }
        }
    }

    private val context = mockk<Context>().apply {
        every { resources } returns res
        every { getString(R.string.analyzer_content_delete_incomplete_title) } returns "Deletion incomplete"
        every {
            getString(eu.darken.sdmse.common.R.string.general_error_cant_access_msg, *anyVararg())
        } returns "Can't access path."
    }

    private fun Context.mockFirstReason(reason: String) {
        every {
            getString(R.string.analyzer_content_delete_failed_first_reason, reason)
        } returns "Error for the first item: $reason"
    }

    private fun path(name: String): APath = LocalPath.build("storage", "emulated", "0", name)

    private fun ContentDeleteException.description(): String = getLocalizedError().description.get(context)

    @Test
    fun `one failed item and nothing deleted`() {
        val a = path("a")
        val error = ContentDeleteException(
            failedPaths = setOf(a),
            deletedCount = 0,
            cause = WriteException(path = a, cause = IOException("ADB delete() call returned false")),
        )

        val localized = error.getLocalizedError()

        localized.label.get(context) shouldBe "Deletion incomplete"
        localized.description.get(context) shouldBe listOf(
            "1 items couldn't be deleted.",
            a.path,
            "ADB delete() call returned false",
        ).joinToString("\n\n")
        localized.infoActionLabel.shouldNotBeNull()
        localized.infoActionRoute shouldBe PathExclusionEditorRoute(
            initial = PathExclusionEditorOptions(targetPath = a),
        )
    }

    @Test
    fun `one deleted and six failed lists five paths and an overflow line`() {
        val paths = (1..6).map { path("item$it") }
        context.mockFirstReason("Delete failed")
        val error = ContentDeleteException(
            failedPaths = paths.toSet(),
            deletedCount = 1,
            cause = WriteException(path = paths.first(), cause = IOException("Delete failed")),
        )

        val localized = error.getLocalizedError()

        localized.description.get(context) shouldBe listOf(
            "Deleted 1 items. 6 items couldn't be deleted.",
            paths.take(5).joinToString("\n") { it.path } + "\n…and 1 more.",
            "Error for the first item: Delete failed",
        ).joinToString("\n\n")
        localized.infoActionLabel.shouldBeNull()
        localized.infoActionRoute.shouldBeNull()
    }

    @Test
    fun `five failed items have no overflow line`() {
        val paths = (1..5).map { path("item$it") }
        val error = ContentDeleteException(
            failedPaths = paths.toSet(),
            deletedCount = 0,
            cause = WriteException(path = paths.first()),
        )

        error.description() shouldBe listOf(
            "5 items couldn't be deleted.",
            paths.take(5).joinToString("\n") { it.path },
        ).joinToString("\n\n")
    }

    @Test
    fun `a double wrapped failure shows the innermost reason`() {
        val a = path("a")
        val error = ContentDeleteException(
            failedPaths = setOf(a),
            deletedCount = 0,
            cause = WriteException(
                path = a,
                cause = WriteException(path = a, cause = IOException("ADB delete() call returned false")),
            ),
        )

        val description = error.description()

        description shouldBe listOf(
            "1 items couldn't be deleted.",
            a.path,
            "ADB delete() call returned false",
        ).joinToString("\n\n")
        description shouldNotContain "Can't access"
    }

    @Test
    fun `a failure without a cause has no reason paragraph`() {
        val a = path("a")
        val error = ContentDeleteException(
            failedPaths = setOf(a),
            deletedCount = 0,
            cause = WriteException(path = a),
        )

        error.description() shouldBe listOf(
            "1 items couldn't be deleted.",
            a.path,
        ).joinToString("\n\n")
    }

    @Test
    fun `several failures show the first failure's reason after the first listed path`() {
        val a = path("a")
        val b = path("b")
        context.mockFirstReason("reason A")
        val error = ContentDeleteException(
            failedPaths = linkedSetOf(a, b),
            deletedCount = 0,
            cause = WriteException(path = a, cause = IOException("reason A")),
        )

        error.description() shouldBe listOf(
            "2 items couldn't be deleted.",
            "${a.path}\n${b.path}",
            "Error for the first item: reason A",
        ).joinToString("\n\n")
    }
}
