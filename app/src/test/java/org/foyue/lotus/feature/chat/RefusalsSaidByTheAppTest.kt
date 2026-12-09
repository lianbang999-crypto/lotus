package org.foyue.lotus.feature.chat

import org.foyue.lotus.R
import org.foyue.lotus.feature.shop.redeemRefusal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A refusal the service names with a code is said in the app's own words, so an English interface does not read
 * Chinese; a code this version does not know falls through to the service's own words.
 */
class RefusalsSaidByTheAppTest {
    @Test
    fun theChatSaysWhyItWouldNotAnswer() {
        assertEquals(R.string.chat_err_quota_used, quotaRefusal("daily_quota"))
        assertEquals(R.string.chat_err_busy, quotaRefusal("busy"))
        assertEquals(R.string.chat_err_too_many_rounds, quotaRefusal("too_many_rounds"))
        // The model service's own minute, full: our words, and never the provider's English
        // `rpm limit exceeded`, which is about its own accounting and nothing the user did.
        assertEquals(R.string.chat_err_upstream_busy, quotaRefusal(UPSTREAM_BUSY))
        assertEquals("upstream_busy", UPSTREAM_BUSY)
    }

    @Test
    fun theShopSaysWhyACodeWasRefused() {
        assertEquals(R.string.redeem_err_unknown, redeemRefusal("unknown"))
        assertEquals(R.string.redeem_err_used, redeemRefusal("used"))
        assertEquals(R.string.redeem_err_too_many_tries, redeemRefusal("too_many_tries"))
    }

    /** A row kept by an older version holds the service's words where a code now goes, and they are shown as they were. */
    @Test
    fun whatThisVersionDoesNotKnowIsLeftToTheService() {
        assertNull(quotaRefusal("今天的免費積分用完了，午夜會再補上。"))
        assertNull(quotaRefusal("some_later_code"))
        assertNull(redeemRefusal(null))
        assertNull(redeemRefusal("some_later_code"))
    }
}
