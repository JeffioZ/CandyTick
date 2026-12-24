package io.candy.tick.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Generates Startup Profile (cold start only) and Baseline Profile (full core user journeys)
 * for CandyTick.
 *
 * Run on Gradle Managed Device (`pixel6Api34` aosp-atd):
 *   `bash gradlew :app:generateReleaseBaselineProfile`
 *
 * Or on a connected local device:
 *   `bash gradlew :app:generateReleaseBaselineProfile -PcandyTickUseConnectedDevice=true`
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    private val targetPackage: String
        get() = InstrumentationRegistry.getArguments().getString("targetAppId") ?: "io.candy.tick"

    @Test
    fun generateStartupProfile() {
        rule.collect(
            packageName = targetPackage,
            includeInStartupProfile = true,
            maxIterations = 3,
        ) {
            pressHome()
            startActivityAndWait()
            // Wait for the top-level navigation shell to complete first-frame composition.
            device.wait(Until.hasObject(By.pkg(targetPackage).depth(0)), TIMEOUT_MS)
            device.wait(
                Until.hasObject(By.text("Settings")),
                TIMEOUT_MS,
            )
            device.waitForIdle()
        }
    }

    @Test
    fun generateBaselineProfile() {
        rule.collect(
            packageName = targetPackage,
            includeInStartupProfile = false,
            maxIterations = 3,
        ) {
            pressHome()
            startActivityAndWait()
            device.wait(Until.hasObject(By.pkg(targetPackage).depth(0)), TIMEOUT_MS)
            device.waitForIdle()

            // 1. Repos tab -> open Add repository screen and return
            findTabOrButton(device, "Add", "Add repository")?.let { addBtn ->
                addBtn.click()
                device.waitForIdle()
                Thread.sleep(400)
                device.pressBack()
                device.waitForIdle()
            }

            // 2. Stores tab -> wait for render and exercise list scroll
            clickNavTab(device, "Stores")
            scrollMainContent(device)

            // 3. Inspect tab -> scroll installed apps list, open an app detail screen, and return
            clickNavTab(device, "Inspect")
            Thread.sleep(800)
            device.waitForIdle()
            scrollMainContent(device)
            // Tap an installed app row (CandyTick or Android system package) to warm AppDetailScreen
            val inspectRow = device.findObject(By.textContains("CandyTick"))
                ?: device.findObject(By.textContains("Android"))
                ?: device.findObject(By.textContains("Settings"))
            if (inspectRow != null) {
                ignoreFailure {
                    inspectRow.click()
                    device.waitForIdle()
                    Thread.sleep(600)
                    scrollMainContent(device)
                    device.pressBack()
                    device.waitForIdle()
                }
            }

            // 4. Settings tab -> scroll settings and open a subpage
            clickNavTab(device, "Settings")
            scrollMainContent(device)
            findTabOrButton(device, "Open-source licenses", "About")?.let { sub ->
                ignoreFailure {
                    sub.click()
                    device.waitForIdle()
                    Thread.sleep(400)
                    scrollMainContent(device)
                    device.pressBack()
                    device.waitForIdle()
                }
            }

            // 5. Return to Repos tab
            clickNavTab(device, "Repos")
        }
    }

    private fun clickNavTab(device: UiDevice, label: String) {
        val target = device.wait(Until.findObject(By.text(label)), TIMEOUT_MS)
            ?: device.wait(Until.findObject(By.desc(label)), 1_500L)
            ?: return
        ignoreFailure {
            target.click()
            device.waitForIdle()
            Thread.sleep(350)
        }
    }

    private fun findTabOrButton(device: UiDevice, vararg labels: String): UiObject2? {
        for (label in labels) {
            device.findObject(By.text(label))?.let { return it }
            device.findObject(By.desc(label))?.let { return it }
            device.findObject(By.textContains(label))?.let { return it }
            device.findObject(By.descContains(label))?.let { return it }
        }
        return null
    }

    private fun scrollMainContent(device: UiDevice) {
        val scrollable = device.findObject(By.scrollable(true)) ?: return
        ignoreFailure {
            scrollable.setGestureMargin(device.displayWidth / 5)
            scrollable.fling(Direction.DOWN)
            device.waitForIdle()
            scrollable.fling(Direction.UP)
            device.waitForIdle()
        }
    }

    private inline fun ignoreFailure(block: () -> Unit) {
        try {
            block()
        } catch (_: Throwable) {
            // Keep profile collection resilient to transient UI state differences.
        }
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
    }
}
