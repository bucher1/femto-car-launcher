package io.github.seijikohara.femto.ui.settings.components

import android.content.Context
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.ui.settings.SettingsCategoryId
import io.github.seijikohara.femto.ui.settings.visibleSettingsCategories
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class SettingsCategoryListTest {
    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `visibleSettingsCategories returns the five streamlined categories`() {
        val categories = visibleSettingsCategories()
        assertEquals(
            listOf(
                SettingsCategoryId.APPEARANCE,
                SettingsCategoryId.UNITS,
                SettingsCategoryId.PANELS,
                SettingsCategoryId.MAP,
                SettingsCategoryId.SYSTEM,
            ),
            categories,
        )
    }

    @Test
    fun `every active rail item keeps the automotive tap target and selects its category`() {
        val categories = visibleSettingsCategories()
        val selected = mutableListOf<SettingsCategoryId>()
        rule.setContent {
            FemtoTheme {
                SettingsCategoryRail(
                    categories = categories,
                    selectedId = SettingsCategoryId.APPEARANCE,
                    onSelect = { selected += it },
                )
            }
        }
        rule.waitForIdle()

        categories.forEach { id ->
            rule
                .onNodeWithContentDescription(selectDescription(id))
                .performScrollTo()
                .assertHeightIsAtLeast(FemtoDimens.MinTouchTarget)
                .performClick()
        }

        assertEquals(categories, selected)
        rule.waitForIdle()
    }

    private fun selectDescription(id: SettingsCategoryId) =
        context.getString(R.string.settings_category_select, context.getString(id.titleRes))
}
