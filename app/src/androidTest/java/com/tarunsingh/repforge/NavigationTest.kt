package com.tarunsingh.repforge

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun tabsAndExerciseGuideWork() {
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Workouts")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Workouts").performClick()
        compose.onNodeWithText("Your weekly training split").assertIsDisplayed()
        compose.onNodeWithText("Legs A").performClick()
        compose.onNodeWithText("Exercise order").assertIsDisplayed()
        compose.onNodeWithText("Barbell Squat").performScrollTo()
        compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Exercise guide"))[0].performScrollTo().performClick()
        compose.onNodeWithText("1. Standing position").assertExists()
        compose.onNodeWithText("Next").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("2. Bottom position")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Progress").performClick()
        compose.onNodeWithText("Training history and measurements").assertIsDisplayed()
        compose.onNodeWithText("Profile").performClick()
        compose.onNodeWithContentDescription("Edit profile").assertIsDisplayed()
        compose.onNodeWithText("Settings").performScrollTo().performClick()
        compose.onNodeWithText("Appearance").assertIsDisplayed()
    }
}

