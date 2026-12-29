package com.example

import com.example.data.local.SipAccountEntity
import com.example.data.local.derivePortalUrlFromDomain
import com.example.data.local.detectProviderDisplayName
import com.example.data.local.formatVoipRate
import com.example.data.local.parseSipUriInput
import com.example.data.remote.AmarIpBalanceFetcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class VoipAutoSetupTest {

    @Test
    fun parseSipUriInput_extractsUsernameDomainAndPort() {
        val full = parseSipUriInput("sip:1001@sip.example.com:5080;transport=tcp")
        assertNotNull(full)
        assertEquals("1001", full?.username)
        assertEquals("sip.example.com", full?.domain)
        assertEquals(5080, full?.port)

        val shortUri = parseSipUriInput("alice@voip.provider.org")
        assertNotNull(shortUri)
        assertEquals("alice", shortUri?.username)
        assertEquals("voip.provider.org", shortUri?.domain)
        assertNull(shortUri?.port)

        val hostPort = parseSipUriInput("103.170.231.10:5060")
        assertNotNull(hostPort)
        assertNull(hostPort?.username)
        assertEquals("103.170.231.10", hostPort?.domain)
        assertEquals(5060, hostPort?.port)

        val ipv6 = parseSipUriInput("[2001:db8::1]:5061")
        assertNotNull(ipv6)
        assertEquals("2001:db8::1", ipv6?.domain)
        assertEquals(5061, ipv6?.port)
    }

    @Test
    fun derivePortalUrl_recognizesProvidersAndIgnoresPrivateIps() {
        assertEquals("https://amarip.net", derivePortalUrlFromDomain("103.170.231.10"))
        assertEquals("https://amarip.net", derivePortalUrlFromDomain("sip.example.com", "AmarIP"))
        assertEquals("https://icctalk.com/ICC/", derivePortalUrlFromDomain("sip.icctalk.net", "ICC Talk"))
        assertEquals("https://icctalk.com/ICC/", derivePortalUrlFromDomain("pbx.icc.com.bd"))
        assertEquals("https://icctalk.com/ICC/", derivePortalUrlFromDomain("icctalk.com"))
        assertEquals("https://sip.telnyx.com", derivePortalUrlFromDomain("sip:1001@sip.telnyx.com:5060"))
        assertEquals("", derivePortalUrlFromDomain("192.168.1.10"))
        assertEquals("", derivePortalUrlFromDomain("127.0.0.1"))
    }

    @Test
    fun effectivePortalUrl_honorsSavedCustomPortalUrl() {
        val custom = SipAccountEntity(
            label = "Global VoIP",
            username = "1001",
            domain = "198.51.100.10",
            password = "secret",
            portalUrl = "https://billing.myvoip.com"
        )
        assertEquals("https://billing.myvoip.com", custom.effectivePortalUrl)
        assertEquals("https://billing.myvoip.com", custom.rechargeUrl)

        val amarIp = SipAccountEntity(
            label = "AmarIP",
            username = "1001",
            domain = "103.170.231.10",
            password = "secret"
        )
        assertEquals("https://amarip.net", amarIp.effectivePortalUrl)
        assertEquals("https://amarip.net/#recharge", amarIp.rechargeUrl)
    }

    @Test
    fun detectProviderDisplayName_matchesVerifiedProviders() {
        assertEquals("AmarIP", detectProviderDisplayName("103.170.231.10"))
        assertEquals("AmarIP", detectProviderDisplayName("pbx.local", "Bangla Call"))
        assertEquals("ICC Talk", detectProviderDisplayName("sip.icc.com.bd"))
        assertEquals("ICC Talk", detectProviderDisplayName("203.0.113.5", "ICC Talk"))
        assertNull(detectProviderDisplayName("sip.telnyx.com", "Telnyx"))
    }

    @Test
    fun formatVoipRate_formatsPoishaAndInternationalRatesCleanly() {
        assertEquals("35p/min", formatVoipRate(0.35, "৳", verbose = false))
        assertEquals("35 poisha/min", formatVoipRate(0.35, "৳", verbose = true))
        assertEquals("$0.015/min", formatVoipRate(0.015, "$", verbose = true))
        assertEquals("$0.0085/min", formatVoipRate(0.0085, "$", verbose = false))
        assertEquals("$0.30/min", formatVoipRate(0.3, "$", verbose = true))
        assertEquals("Auto rate", formatVoipRate(0.0, "$", verbose = false))
    }

    @Test
    fun extractRateFromPlainText_supportsPoishaPulseAndInternationalFormats() {
        assertEquals(0.35, AmarIpBalanceFetcher.extractRateFromPlainText("Current tariff: 35 poisha/min")!!, 0.0001)
        assertEquals(0.45, AmarIpBalanceFetcher.extractRateFromPlainText("Call plan 45p/min all operators")!!, 0.0001)
        assertEquals(0.35, AmarIpBalanceFetcher.extractRateFromPlainText("Pulse 60/60 @ ৳0.35")!!, 0.0001)
        assertEquals(0.015, AmarIpBalanceFetcher.extractRateFromPlainText("Rate: $0.015/min")!!, 0.0001)
        assertEquals(0.0085, AmarIpBalanceFetcher.extractRateFromPlainText("Call rate: 0.0085 USD/min")!!, 0.0001)
        assertEquals(0.4, AmarIpBalanceFetcher.extractRateFromPlainText("৳0.40 per minute")!!, 0.0001)
    }

    @Test
    fun detectCurrencySymbol_detectsGlobalCurrencies() {
        assertEquals("$", AmarIpBalanceFetcher.detectCurrencySymbol("Balance: $12.50"))
        assertEquals("৳", AmarIpBalanceFetcher.detectCurrencySymbol("৳150.00"))
        assertEquals("৳", AmarIpBalanceFetcher.detectCurrencySymbol("Available: 50.00 BDT"))
        assertEquals("$", AmarIpBalanceFetcher.detectCurrencySymbol("Credit 4.20 USD"))
        assertEquals("€", AmarIpBalanceFetcher.detectCurrencySymbol("€10.00"))
        assertEquals("£", AmarIpBalanceFetcher.detectCurrencySymbol("£5.50"))
        assertEquals("₹", AmarIpBalanceFetcher.detectCurrencySymbol("₹100.00"))
        assertEquals("$", AmarIpBalanceFetcher.detectCurrencySymbol("""{"balance": "9.50", "currency": "USD"}"""))
    }
}
