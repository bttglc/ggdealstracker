package io.github.bttglc.ggdealstracker.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DealLogicTest {

    private fun gg(
        retail: Long?,
        keys: Long?,
        histRetail: Long?,
        histKeys: Long?,
        currency: String = "EUR",
    ) = GgPrices("Game", "https://gg.deals/game/x/", retail, keys, histRetail, histKeys, currency)

    @Test
    fun `parses the example response from the gg dot deals docs`() {
        val body = """
            {"success":true,"data":{"1":null,"420":{"title":"Half-Life 2: Episode Two",
            "url":"https://gg.deals/game/half-life-2-episode-two/","prices":{"currentRetail":"91.99",
            "currentKeyshops":"24.30","historicalRetail":"2.89","historicalKeyshops":"5.61","currency":"PLN"}}}}
        """.trimIndent()
        val parsed = parseGgPrices(body)
        assertEquals(setOf(420), parsed.keys)
        val p = parsed.getValue(420)
        assertEquals("Half-Life 2: Episode Two", p.title)
        assertEquals(9199L, p.currentRetail)
        assertEquals(2430L, p.currentKeyshops)
        assertEquals(289L, p.historicalRetail)
        assertEquals(561L, p.historicalKeyshops)
        assertEquals("PLN", p.currency)
    }

    @Test
    fun `null prices stay null`() {
        val body = """{"success":true,"data":{"5":{"title":"T","url":"u","prices":{"currentRetail":null,
            "currentKeyshops":"3.00","historicalRetail":null,"historicalKeyshops":"2.50","currency":"EUR"}}}}"""
        val p = parseGgPrices(body).getValue(5)
        assertNull(p.currentRetail)
        assertEquals(300L, p.currentKeyshops)
    }

    @Test
    fun `gg dot deals error message is surfaced`() {
        val body = """{"success":false,"data":{"name":"Bad Request","message":"Invalid key.","code":400,"status":400}}"""
        val e = assertThrows(UserFacingException::class.java) { parseGgPrices(body) }
        assertEquals("gg.deals: Invalid key.", e.message)
    }

    @Test
    fun `parses Steam price_overview and skips free games`() {
        val body = """{"1091500":{"success":true,"data":{"price_overview":{"currency":"EUR","initial":5999,
            "final":1799,"discount_percent":70}}},"570":{"success":true,"data":[]},"9":{"success":false}}"""
        val prices = parseSteamPrices(body)
        assertEquals(setOf(1091500), prices.keys)
        assertEquals(SteamPrice(5999, 1799, "EUR"), prices[1091500])
    }

    @Test
    fun `parses wishlist in priority order`() {
        val body = """{"response":{"items":[{"appid":30,"priority":2},{"appid":10,"priority":0},{"appid":20,"priority":1}]}}"""
        assertEquals(listOf(10, 20, 30), parseWishlist(body))
        assertEquals(emptyList<Int>(), parseWishlist("""{"response":{}}"""))
    }

    @Test
    fun `reads Steam profile input`() {
        assertEquals(SteamProfile.Id64("76561197960287930"), parseSteamProfile("76561197960287930"))
        assertEquals(
            SteamProfile.Id64("76561197960287930"),
            parseSteamProfile("https://steamcommunity.com/profiles/76561197960287930/"),
        )
        assertEquals(SteamProfile.Vanity("gabe"), parseSteamProfile("https://steamcommunity.com/id/gabe/"))
        assertEquals(SteamProfile.Vanity("gabe"), parseSteamProfile(" gabe "))
        assertNull(parseSteamProfile(""))
        assertEquals("76561197960287930", parseSteamIdXml("<profile><steamID64>76561197960287930</steamID64>"))
    }

    @Test
    fun `cheapest official store price that matches Steam gets the Steam icon`() {
        val deal = buildDeal(1, gg(1799, 2500, 1799, 2000), SteamPrice(5999, 1799, "EUR"))!!
        assertEquals(1799L, deal.priceCents)
        assertEquals(Shop.STEAM, deal.shop)
        assertEquals(70, deal.discountPercent)
        assertTrue(deal.atl)
    }

    @Test
    fun `keyshop wins when cheaper and ATL compares against the keyshop low`() {
        val deal = buildDeal(1, gg(3000, 2000, 1500, 1800), SteamPrice(6000, 6000, "EUR"))!!
        assertEquals(Shop.KEYSHOP, deal.shop)
        assertEquals(2000L, deal.priceCents)
        assertEquals(67, deal.discountPercent)
        assertFalse(deal.atl)
    }

    @Test
    fun `other store when price differs from Steam, no discount without Steam price`() {
        val deal = buildDeal(1, gg(999, null, 899, null), null)!!
        assertEquals(Shop.STORE, deal.shop)
        assertNull(deal.discountPercent)
        assertFalse(deal.atl)
    }

    @Test
    fun `price below the recorded low still counts as ATL`() {
        assertTrue(buildDeal(1, gg(499, null, 599, null), null)!!.atl)
    }

    @Test
    fun `nothing for sale gives no deal`() {
        assertNull(buildDeal(1, gg(null, null, 100, 100), null))
    }

    @Test
    fun `discount never goes negative and ignores other currencies`() {
        assertEquals(0, buildDeal(1, gg(7000, null, 100, null), SteamPrice(5999, 5999, "EUR"))!!.discountPercent)
        assertNull(buildDeal(1, gg(1000, null, 100, null), SteamPrice(5999, 5999, "USD"))!!.discountPercent)
    }

    @Test
    fun `order puts ATL first then biggest discount`() {
        fun d(id: Int, pct: Int?, atl: Boolean) = Deal(id, "G$id", "", 100, "EUR", Shop.STORE, pct, atl)
        val sorted = listOf(d(1, 80, false), d(2, 10, true), d(3, null, false), d(4, 50, true))
            .sortedWith(dealOrder)
        assertEquals(listOf(4, 2, 1, 3), sorted.map { it.appId })
    }

    @Test
    fun `snapshot survives a JSON round trip`() {
        val snap = Snapshot(
            deals = listOf(Deal(7, "T", "u", 1234, "EUR", Shop.KEYSHOP, null, true)),
            updatedAt = 42,
            wishlistSize = 3,
            error = null,
        )
        assertEquals(snap, Snapshot.fromJson(snap.toJson()))
    }
}
