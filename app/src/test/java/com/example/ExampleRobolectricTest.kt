package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.example.data.model.TelegramAuthState
import com.example.ui.screens.AuthScreen
import com.example.ui.theme.TeleStreamTheme
import com.example.util.QrCodeGenerator
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun `main activity launches and qr generator works`() {
    composeTestRule.waitForIdle()
    val qr = QrCodeGenerator.generateQrBitmap("tg://login?token=test_token_123", 256)
    assertNotNull("Expected QR bitmap to be generated", qr)
  }
}
