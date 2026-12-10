package eu.darken.sdmse.appcleaner.core.automation

import eu.darken.sdmse.common.pkgs.Pkg
import eu.darken.sdmse.common.pkgs.features.InstallId
import eu.darken.sdmse.common.user.UserHandle2
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import testhelpers.BaseTest

class ClearCacheVerificationsTest : BaseTest() {

    private fun installId(pkgName: String) = InstallId(Pkg.Id(pkgName), UserHandle2(handleId = 0))

    @Test
    fun `only verified ids among the asked ones are answered`() {
        val verifications = ClearCacheVerifications()
        val verified = installId("pkg.verified")
        val failed = installId("pkg.failed")
        val plain = installId("pkg.plain")
        verifications.markVerified(verified)
        verifications.markVerified(failed)

        // A press verified for an app that then failed is not among the successes.
        verifications.verifiedAmong(listOf(verified, plain)) shouldBe setOf(verified)
    }

    @Test
    fun `a new clean forgets the verifications of the last one`() {
        val verifications = ClearCacheVerifications()
        val id = installId("pkg.a")
        verifications.markVerified(id)

        verifications.startClean()

        verifications.verifiedAmong(listOf(id)) shouldBe emptySet()
    }
}
