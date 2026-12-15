package eu.darken.sdmse.appcleaner.core.forensics.filter

import androidx.core.util.Pair
import eu.darken.sdmse.appcleaner.core.forensics.BaseFilterTest
import eu.darken.sdmse.appcleaner.core.forensics.neg
import eu.darken.sdmse.appcleaner.core.forensics.pos
import eu.darken.sdmse.common.areas.DataArea.Type.PUBLIC_DATA
import eu.darken.sdmse.common.areas.DataArea.Type.PUBLIC_MEDIA
import eu.darken.sdmse.common.areas.DataArea.Type.SDCARD
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class WhatsAppSentFilterTest : BaseFilterTest() {

    @BeforeEach
    override fun setup() {
        super.setup()
    }

    @AfterEach
    override fun teardown() {
        super.teardown()
    }

    private fun create() = WhatsAppSentFilter(
        dynamicSieveFactory = createDynamicSieve2Factory(),
        gatewaySwitch = gatewaySwitch,
    )

    // @formatter:off
    @Test fun `test whatsapp sent filter`() = runTest{
        addDefaultNegatives()
        for (p in PKGS) {
            neg(p.first, SDCARD, p.second)
            neg(p.first, SDCARD, "${p.second}/Media")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Calls")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Calls/testfile")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Calls/.nomedia")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Calls/Private/.nomedia")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Images")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Images/testfile")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Images/Private/testfile")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Images/Sent/.nomedia")
            pos(p.first, SDCARD, "${p.second}/Media/${p.second} Images/Sent/testfile")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Audio")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Audio/testfile")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Audio/Private/testfile")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Audio/Sent/.nomedia")
            pos(p.first, SDCARD, "${p.second}/Media/${p.second} Audio/Sent/testfile")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Video")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Video/testfile")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Video/Sent/.nomedia")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Video/Private/testFile")
            pos(p.first, SDCARD, "${p.second}/Media/${p.second} Video/Sent/testfile")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Documents")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Documents/testfile")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Documents/Private/testfile")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Documents/Sent/.nomedia")
            pos(p.first, SDCARD, "${p.second}/Media/${p.second} Documents/Sent/testfile")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Animated Gifs")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Animated Gifs/.nomedia")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Animated Gifs/testfile")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Animated Gifs/Private/testfile")
            pos(p.first, SDCARD, "${p.second}/Media/${p.second} Animated Gifs/Sent/testfile")
            pos(p.first, SDCARD, "${p.second}/Media/${p.second} Animated Gifs/Sent/VID-20170330-WA0016.mp4")
            pos(p.first, SDCARD, "${p.second}/Media/${p.second} Animated Gifs/Sent/VID-20170330-WA0016.gif")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Voice Notes")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Voice Notes/201402/testfile")
            neg(p.first, SDCARD, "${p.second}/Media/${p.second} Voice Notes/.nomedia")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Calls")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Calls/testfile")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Calls/.nomedia")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Calls/Private/.nomedia")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Images")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Images/testfile")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Images/Private/testfile")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Images/Sent/.nomedia")
            pos(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Images/Sent/testfile")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Audio")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Audio/testfile")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Audio/Private/testfile")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Audio/Sent/.nomedia")
            pos(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Audio/Sent/testfile")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Video")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Video/testfile")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Video/Sent/.nomedia")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Video/Private/testFile")
            pos(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Video/Sent/testfile")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Documents")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Documents/testfile")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Documents/Private/testfile")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Documents/Sent/.nomedia")
            pos(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Documents/Sent/testfile")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Animated Gifs")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Animated Gifs/.nomedia")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Animated Gifs/testfile")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Animated Gifs/Private/testfile")
            pos(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Animated Gifs/Sent/testfile")
            pos(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Animated Gifs/Sent/VID-20170330-WA0016.mp4")
            pos(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Animated Gifs/Sent/VID-20170330-WA0016.gif")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Voice Notes")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Voice Notes/201402/testfile")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second}/Media/${p.second} Voice Notes/.nomedia")
        }
        confirm(create())
    }
    // @formatter:on

    @Test fun `test whatsapp sent filter for additional accounts`() = runTest {
        addDefaultNegatives()
        for (p in PKGS) {
            for ((area, root) in accountRoots(p.first, p.second)) {
                for (id in ACCOUNT_IDS) {
                    val media = "$root/accounts/$id/Media"
                    neg(p.first, area, "$root/accounts/$id")
                    neg(p.first, area, media)
                    neg(p.first, area, "$media/${p.second} Calls/testfile")
                    for (kind in setOf("Images", "Audio", "Video", "Documents", "Animated Gifs")) {
                        neg(p.first, area, "$media/${p.second} $kind")
                        neg(p.first, area, "$media/${p.second} $kind/testfile")
                        neg(p.first, area, "$media/${p.second} $kind/Private/testfile")
                        neg(p.first, area, "$media/${p.second} $kind/Sent")
                        neg(p.first, area, "$media/${p.second} $kind/Sent/.nomedia")
                        pos(p.first, area, "$media/${p.second} $kind/Sent/testfile")
                    }
                    neg(p.first, area, "$media/${p.second} Voice Notes/201402/testfile")
                }
            }
        }
        confirm(create())
    }

    @Test fun `ignore sent media of malformed or foreign account layouts`() = runTest {
        addDefaultNegatives()
        for (p in PKGS) {
            val file = "Media/${p.second} Images/Sent/testfile"
            for ((area, root) in accountRoots(p.first, p.second)) {
                neg(p.first, area, "$root/accounts/abc/$file")
                neg(p.first, area, "$root/accounts/+1/$file")
                neg(p.first, area, "$root/accounts/1a/$file")
                neg(p.first, area, "$root/accounts/$file")
                neg(p.first, area, "$root/accounts/1001/x/$file")
                neg(p.first, area, "$root/accounts/1001/accounts/2/$file")
                neg(p.first, area, "$root/Accounts/1001/$file")
                neg(testPkg, area, "$root/accounts/1001/$file")
            }
            neg(p.first, PUBLIC_MEDIA, "${p.first}/accounts/1001/$file")
            neg(p.first, SDCARD, "${p.second.lowercase()}/accounts/1001/$file")
            neg(p.first, PUBLIC_MEDIA, "${p.first}/${p.second.lowercase()}/accounts/1001/$file")
            neg(p.first, PUBLIC_DATA, "${p.first}/${p.second}/accounts/1001/$file")
            neg(p.first, SDCARD, "Other/${p.second}/accounts/1001/$file")
        }
        confirm(create())
    }

    private fun accountRoots(pkg: String, name: String) = listOf(
        SDCARD to name,
        PUBLIC_MEDIA to "$pkg/$name",
    )

    companion object {
        private val PKGS = listOf(
            Pair.create("com.whatsapp", "WhatsApp"),
            Pair.create("com.whatsapp.w4b", "WhatsApp Business")
        )
        private val ACCOUNT_IDS = listOf("1001", "2")
    }
}