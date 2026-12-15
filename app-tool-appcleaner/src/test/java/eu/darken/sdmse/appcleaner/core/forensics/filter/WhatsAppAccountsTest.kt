package eu.darken.sdmse.appcleaner.core.forensics.filter

import eu.darken.sdmse.common.files.segs
import eu.darken.sdmse.common.files.toSegs
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import org.junit.jupiter.api.Test
import testhelpers.BaseTest

class WhatsAppAccountsTest : BaseTest() {

    private fun String.stripped() = toSegs().withoutWhatsAppAccount()

    @Test
    fun `account pair after a root is removed`() {
        "WhatsApp/accounts/1001/Databases/msgstore-2026-12-05.1.db.crypt14".stripped() shouldBe
            "WhatsApp/Databases/msgstore-2026-12-05.1.db.crypt14".toSegs()
        "WhatsApp Business/accounts/2/Backups/wa.db.crypt14".stripped() shouldBe
            "WhatsApp Business/Backups/wa.db.crypt14".toSegs()
        "com.whatsapp/WhatsApp/accounts/1001/Media/WhatsApp Images/a.jpg".stripped() shouldBe
            "com.whatsapp/WhatsApp/Media/WhatsApp Images/a.jpg".toSegs()
        "com.whatsapp.w4b/WhatsApp Business/accounts/0042/Media".stripped() shouldBe
            "com.whatsapp.w4b/WhatsApp Business/Media".toSegs()
    }

    @Test
    fun `account folder itself maps to the root`() {
        "WhatsApp/accounts/1001".stripped() shouldBe segs("WhatsApp")
        "com.whatsapp/WhatsApp/accounts/1001".stripped() shouldBe segs("com.whatsapp", "WhatsApp")
    }

    @Test
    fun `input is not modified`() {
        val input = "WhatsApp/accounts/1001/Media".toSegs()
        input.withoutWhatsAppAccount() shouldBe segs("WhatsApp", "Media")
        input shouldBe segs("WhatsApp", "accounts", "1001", "Media")
    }

    @Test
    fun `empty segments stay unchanged`() {
        val input = emptyList<String>()
        input.withoutWhatsAppAccount() shouldBeSameInstanceAs input
    }

    @Test
    fun `paths that end before the id stay unchanged`() {
        for (raw in listOf("WhatsApp", "WhatsApp/accounts", "com.whatsapp/WhatsApp/accounts")) {
            val input = raw.toSegs()
            input.withoutWhatsAppAccount() shouldBeSameInstanceAs input
        }
    }

    @Test
    fun `ids that are not ASCII digits stay unchanged`() {
        for (id in listOf("", "abc", "1a", "+1", "-1", "1.0", " 1", "١٠٠١")) {
            val input = segs("WhatsApp", "accounts", id, "Databases")
            input.withoutWhatsAppAccount() shouldBeSameInstanceAs input
        }
    }

    @Test
    fun `missing id stays unchanged`() {
        val input = "WhatsApp/accounts/Databases/msgstore-2026-12-05.1.db.crypt14".toSegs()
        input.withoutWhatsAppAccount() shouldBeSameInstanceAs input
    }

    @Test
    fun `unrelated leading directory stays unchanged`() {
        for (raw in listOf(
            "Other/WhatsApp/accounts/1001/Databases",
            "Download/com.whatsapp/WhatsApp/accounts/1001/Databases",
            "WhatsApp/Media/accounts/1001/Databases",
        )) {
            val input = raw.toSegs()
            input.withoutWhatsAppAccount() shouldBeSameInstanceAs input
        }
    }

    @Test
    fun `roots without the inner WhatsApp folder stay unchanged`() {
        for (raw in listOf(
            "com.whatsapp/accounts/1001/Databases",
            "com.whatsapp.w4b/accounts/1001/Databases",
            "com.whatsapp/WhatsApp Business/accounts/1001/Databases",
            "com.whatsapp.w4b/WhatsApp/accounts/1001/Databases",
        )) {
            val input = raw.toSegs()
            input.withoutWhatsAppAccount() shouldBeSameInstanceAs input
        }
    }

    @Test
    fun `nested account pair is removed only once`() {
        "WhatsApp/accounts/1001/accounts/2/Databases".stripped() shouldBe
            "WhatsApp/accounts/2/Databases".toSegs()
        "com.whatsapp/WhatsApp/accounts/1001/Media/accounts/2".stripped() shouldBe
            "com.whatsapp/WhatsApp/Media/accounts/2".toSegs()
    }

    @Test
    fun `primary paths stay unchanged`() {
        for (raw in listOf(
            "WhatsApp/Databases/msgstore-2026-12-05.1.db.crypt14",
            "WhatsApp Business/Backups/wa-2026-12-05.1.db.crypt15",
            "com.whatsapp/WhatsApp/Media/WhatsApp Images/Sent/a.jpg",
            "com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Business Voice Notes/202649/a.opus",
        )) {
            val input = raw.toSegs()
            input.withoutWhatsAppAccount() shouldBeSameInstanceAs input
        }
    }

    @Test
    fun `root and accounts are matched case-sensitively`() {
        for (raw in listOf(
            "whatsapp/accounts/1001/Databases",
            "WHATSAPP/accounts/1001/Databases",
            "WhatsApp business/accounts/1001/Databases",
            "com.whatsapp/whatsapp/accounts/1001/Databases",
            "COM.WHATSAPP/WhatsApp/accounts/1001/Databases",
            "WhatsApp/Accounts/1001/Databases",
            "WhatsApp/ACCOUNTS/1001/Databases",
        )) {
            val input = raw.toSegs()
            input.withoutWhatsAppAccount() shouldBeSameInstanceAs input
        }
    }
}
