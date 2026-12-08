package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.ui.theme.RecapCutTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `app name matches RecapCut`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("RecapCut", appName)
    }

    @Test
    fun `home screen supports adding multi-part video links and opening key vault`() {
        composeRule.setContent {
            RecapCutTheme {
                RecapCutStudioRoot()
            }
        }

        composeRule.onNodeWithTag("youtube_url_input_1").assertIsDisplayed()
        composeRule.onNodeWithTag("add_video_part_button").performClick()
        composeRule.onNodeWithTag("youtube_url_input_2").assertIsDisplayed()
        composeRule.onNodeWithTag("youtube_url_input_1").performTextInput("https://youtu.be/dQw4w9WgXcQ")

        composeRule.onNodeWithTag("header_key_vault_pill").performClick()
        composeRule.onNodeWithTag("generate_key_link_button").assertIsDisplayed()
        composeRule.onNodeWithTag("key_name_input").assertIsDisplayed()
        composeRule.onNodeWithTag("key_value_input").assertIsDisplayed()
    }
}
