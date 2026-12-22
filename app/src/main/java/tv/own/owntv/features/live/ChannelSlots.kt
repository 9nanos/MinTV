package tv.own.owntv.features.live

import java.util.Locale
import tv.own.owntv.features.metadata.VodTitles

/**
 * Channel list rows that are no channel. Providers keep hundreds of pay-per-view slots that carry
 * nothing until an event is booked ("PPV 12: NO EVENT STREAMING"), and file headings as channels
 * ("▬▬ SWEDEN ▬▬", "####### SPORT #######"). The channel lists leave both out; a booked slot
 * ("LIVE | A VS B | … | PPV 10") is a channel like any other and stays.
 */
internal object ChannelSlots {
    private val empty = listOf("NO EVENT STREAMING", "NO EVENT SCHEDULED", "NO EVENTS STREAMING")

    fun isPlaceholder(name: String): Boolean {
        val upper = name.uppercase(Locale.ROOT)
        return empty.any { it in upper } || VodTitles.isDivider(name)
    }
}
