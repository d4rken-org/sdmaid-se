package eu.darken.sdmse.appcleaner.core.forensics.filter

import eu.darken.sdmse.common.files.Segments
import eu.darken.sdmse.common.files.segs

private val ACCOUNT_ROOTS = listOf(
    segs("WhatsApp"),
    segs("WhatsApp Business"),
    segs("com.whatsapp", "WhatsApp"),
    segs("com.whatsapp.w4b", "WhatsApp Business"),
)

private val ACCOUNT_ID = Regex("[0-9]+")

/**
 * Maps WhatsApp's additional accounts, `<root>/accounts/<id>/...`, onto the primary layout `<root>/...`.
 */
internal fun Segments.withoutWhatsAppAccount(): Segments {
    val root = ACCOUNT_ROOTS.firstOrNull { size >= it.size + 2 && subList(0, it.size) == it } ?: return this
    if (this[root.size] != "accounts" || !ACCOUNT_ID.matches(this[root.size + 1])) return this
    return take(root.size) + drop(root.size + 2)
}
