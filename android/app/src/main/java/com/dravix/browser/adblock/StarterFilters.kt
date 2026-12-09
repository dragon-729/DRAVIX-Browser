package com.dravix.browser.adblock

/**
 * A small built-in rule set, written for DRAVIX, so some blocking works before EasyList/EasyPrivacy are
 * downloaded. It only lists well-known third-party ad and tracking domains and is not a replacement for the full lists.
 */
object StarterFilters {
    private val domains = listOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com",
        "adnxs.com", "adsrvr.org", "amazon-adsystem.com", "criteo.com", "criteo.net", "taboola.com",
        "outbrain.com", "rubiconproject.com", "pubmatic.com", "openx.net", "casalemedia.com",
        "advertising.com", "moatads.com", "adform.net", "smartadserver.com", "teads.tv", "mgid.com",
        "revcontent.com", "popads.net", "propellerads.com", "yieldmo.com",
        "scorecardresearch.com", "quantserve.com", "google-analytics.com", "hotjar.com", "mixpanel.com",
    )

    val lines: Sequence<String> = domains.asSequence().map { "||$it^\$third-party" }
}
