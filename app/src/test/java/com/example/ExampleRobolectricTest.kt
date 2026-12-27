package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppPreferences
import com.example.data.local.CallingCard
import com.example.data.local.CallingCardCodec
import com.example.data.local.ThemeMode
import com.example.sip.SipCodec
import com.example.viewmodel.HistoryFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertTrue("Expected non-blank app_name", appName.isNotBlank())
    assertEquals("Profile", context.getString(R.string.nav_balances))
  }

  @Test
  fun `calling card codec preserves photoUri and defaults`() {
    val card = CallingCard(
      key = CallingCardCodec.normalizeCardKey("+8801742685319"),
      displayName = "Test Caller",
      subtitle = "VIP",
      themeId = 2,
      fontStyle = 1,
      photoUri = "/data/user/0/com.example/files/calling_cards/card_1.jpg"
    )
    val encoded = CallingCardCodec.encode(mapOf(card.key to card))
    val decoded = CallingCardCodec.decode(encoded)
    val parsed = decoded[card.key]
    assertEquals("Test Caller", parsed?.displayName)
    assertEquals(card.photoUri, parsed?.photoUri)

    val defaults = AppPreferences()
    assertEquals(ThemeMode.SYSTEM, defaults.themeMode)
    assertEquals("TAP", defaults.incomingCallGesture)
    assertEquals("AUTO", defaults.codecPriorityMode)
    assertEquals(20, defaults.packetCycleMs)
    assertEquals("RFC2833", defaults.dtmfMode)
    assertTrue(defaults.echoCancellationEnabled)
    assertTrue(defaults.noiseReductionEnabled)
    assertTrue(defaults.autoGainControlEnabled)
    assertTrue(HistoryFilter.entries.contains(HistoryFilter.RECORDINGS))
  }

  @Test
  fun `codec priority offer order preserves telephone-event 101`() {
    assertEquals("0 8 101", SipCodec.sdpOfferOrderFrom(listOf("PCMU", "PCMA"), SipCodec.PCMU))
    assertEquals("8 0 101", SipCodec.sdpOfferOrderFrom(listOf("PCMA", "PCMU"), SipCodec.PCMU))
    assertEquals("0 8 101", SipCodec.sdpOfferOrderFrom(emptyList(), SipCodec.PCMU))
  }
}
