package org.foyue.lotus.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiObject2
import java.util.regex.Pattern
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Walks the app as someone does on an ordinary day: it starts, then each tab opens and is scrolled, a book and an
 * article are opened, the counter, settings. What ran on the way is written down as the baseline profile, so a phone
 * compiles that code ahead rather than interpreting it while the user waits (docs/PERFORMANCE.md).
 *
 * Nothing is written to the journal or counted; a step that cannot find what it looks for is passed over, so a
 * change to one page never stops the rest from being profiled.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() = rule.collect(packageName = PACKAGE) {
        pressHome()
        startActivityAndWait()
        settle()
        // The first open of all is 蓮寶 hatching; a touch hurries it.
        device.click(device.displayWidth / 2, device.displayHeight / 2)
        settle(3_000)
        // Android 13's question about notifications, put once at a later start.
        device.findObject(By.res("com.android.permissioncontroller:id/permission_deny_button"))?.click()

        tab("蓮寶|Lotus") { scroll(Direction.DOWN); scroll(Direction.UP) }
        tab("功課|Practice") {
            scroll(Direction.DOWN); scroll(Direction.UP)
            // The counter's tile, by its name; it opens full screen, and Back brings the tabs again.
            if (open("南無阿彌陀佛")) back()
        }
        tab("手帳|Journal") { scroll(Direction.UP); scroll(Direction.DOWN) }
        tab("閱讀|Read") {
            scroll(Direction.DOWN); scroll(Direction.UP)
            if (open("白話精選讀本")) {
                scroll(Direction.DOWN)
                // The first article of the book, and a way through it.
                if (open("大師自述")) {
                    scroll(Direction.DOWN); scroll(Direction.DOWN)
                    back()
                }
                back()
            }
        }
        tab("聽|Listen") { scroll(Direction.DOWN); scroll(Direction.UP) }
        tab("蓮寶|Lotus") {}
    }

    private fun MacrobenchmarkScope.settle(ms: Long = 1_500) {
        device.waitForIdle(ms)
    }

    /** Opens the tab whose name matches, then does [then] on it. */
    private fun MacrobenchmarkScope.tab(name: String, then: MacrobenchmarkScope.() -> Unit) {
        val found = device.findObject(By.desc(Pattern.compile(name))) ?: device.findObject(By.text(Pattern.compile(name)))
        found?.click() ?: return
        settle()
        runCatching { then() }
    }

    /** Taps what shows [words], waits for the page it opens; false when there is no such thing on screen. */
    private fun MacrobenchmarkScope.open(words: String): Boolean {
        val target: UiObject2 = device.findObject(By.textContains(words)) ?: device.findObject(By.descContains(words)) ?: return false
        target.click()
        settle(2_500)
        return true
    }

    private fun MacrobenchmarkScope.back() {
        device.pressBack()
        settle()
    }

    /** A fling across the middle of the screen, as a thumb does. */
    private fun MacrobenchmarkScope.scroll(direction: Direction) {
        val w = device.displayWidth
        val h = device.displayHeight
        val (from, to) = if (direction == Direction.DOWN) (h * 3 / 4) to (h / 4) else (h / 4) to (h * 3 / 4)
        device.swipe(w / 2, from, w / 2, to, 12)
        settle(800)
    }

    private companion object {
        const val PACKAGE = "org.foyue.lotus"
    }
}
