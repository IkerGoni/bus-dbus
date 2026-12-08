package eus.busdonostia.app.domain.inapp

import eus.busdonostia.app.domain.AnnouncementConfig
import eus.busdonostia.app.domain.InAppMessagingConfig
import eus.busdonostia.app.domain.LocalizedCopyEntry
import eus.busdonostia.app.domain.LocalizedInAppCopy
import eus.busdonostia.app.domain.WhatsNewConfig

internal object InAppMessagingConfigFixture {
    fun singleAnnouncement(
        id: String,
        revision: Int = 1,
        endEpochMs: Long = 2_000_000_000_000L,
    ): InAppMessagingConfig = InAppMessagingConfig(
        whatsNew = WhatsNewConfig(enabled = false),
        announcement = AnnouncementConfig(
            id = id,
            revision = revision,
            enabled = true,
            minVersionCode = 1,
            startEpochMs = 1_000L,
            endEpochMs = endEpochMs,
            localizedCopy = LocalizedInAppCopy(
                es = LocalizedCopyEntry("Aviso", "Cuerpo"),
                eu = LocalizedCopyEntry("Oharra", "Gorputza"),
                en = LocalizedCopyEntry("Notice", "Body"),
            ),
        ),
    )
}
