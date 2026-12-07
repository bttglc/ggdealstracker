package io.github.bttglc.ggdealstracker.data

import java.net.URLEncoder
import kotlinx.coroutines.delay
import org.json.JSONException

/** Region for gg.deals and country for Steam prices. Both return EUR for Italy. */
private const val REGION = "it"

/** gg.deals accepts 100 IDs per request and 100 records per minute. */
private const val GG_BATCH = 100
private const val GG_WINDOW_MS = 61_000L
private const val STEAM_BATCH = 100

object DealFetcher {

    suspend fun resolveSteamId(input: String): String =
        when (val profile = parseSteamProfile(input)) {
            null -> throw UserFacingException("Not a Steam profile link, name or ID")
            is SteamProfile.Id64 -> profile.id
            is SteamProfile.Vanity -> {
                val r = httpGet("https://steamcommunity.com/id/${encode(profile.name)}/?xml=1")
                parseSteamIdXml(r.body)
                    ?: throw UserFacingException("Steam profile \"${profile.name}\" not found")
            }
        }

    /**
     * Reads the Steam wishlist, prices it on gg.deals and Steam, and returns a sorted
     * snapshot. Games gg.deals refused because of its rate limit keep their price from
     * [previous].
     */
    suspend fun fetch(apiKey: String, steamId: String, previous: Snapshot?): Snapshot {
        val wishlist = fetchWishlist(steamId)
        if (wishlist.isEmpty()) {
            throw UserFacingException("Steam wishlist is empty or private")
        }

        val gg = HashMap<Int, GgPrices>()
        val missed = ArrayList<Int>()
        wishlist.chunked(GG_BATCH).forEachIndexed { index, batch ->
            if (missed.isNotEmpty()) {
                missed += batch
                return@forEachIndexed
            }
            if (index > 0) delay(GG_WINDOW_MS)
            val r = httpGet(
                "https://api.gg.deals/v1/prices/by-steam-app-id/" +
                    "?ids=${batch.joinToString(",")}&key=${encode(apiKey)}&region=$REGION",
            )
            if (r.code == 429) {
                missed += batch
            } else {
                gg += try {
                    parseGgPrices(r.body)
                } catch (e: JSONException) {
                    throw UserFacingException("gg.deals: HTTP ${r.code}")
                }
            }
        }
        if (gg.isEmpty() && missed.isNotEmpty() && previous == null) {
            throw UserFacingException("gg.deals rate limit reached, try again later")
        }

        val forSale = gg.filterValues { it.currentRetail != null || it.currentKeyshops != null }
        val steam = fetchSteamPrices(forSale.keys.toList())

        val fresh = forSale.mapNotNull { (id, prices) -> buildDeal(id, prices, steam[id]) }
        val missedIds = missed.toSet()
        val kept = previous?.deals.orEmpty().filter { it.appId in missedIds }

        return Snapshot(
            deals = (fresh + kept).sortedWith(dealOrder),
            updatedAt = System.currentTimeMillis(),
            wishlistSize = wishlist.size,
            error = if (missed.isEmpty()) null else "gg.deals rate limit: ${missed.size} games not refreshed",
        )
    }

    private suspend fun fetchWishlist(steamId: String): List<Int> {
        val r = httpGet("https://api.steampowered.com/IWishlistService/GetWishlist/v1/?steamid=$steamId")
        if (r.code != 200) throw UserFacingException("Steam wishlist: HTTP ${r.code}")
        return try {
            parseWishlist(r.body)
        } catch (e: JSONException) {
            throw UserFacingException("Steam wishlist: unreadable reply")
        }
    }

    /** Steam's regular and current price per game. Failures only cost the discount column. */
    private suspend fun fetchSteamPrices(appIds: List<Int>): Map<Int, SteamPrice> {
        val out = HashMap<Int, SteamPrice>()
        for (batch in appIds.chunked(STEAM_BATCH)) {
            val r = httpGet(
                "https://store.steampowered.com/api/appdetails" +
                    "?appids=${batch.joinToString(",")}&cc=$REGION&filters=price_overview",
            )
            if (r.code != 200) break
            try {
                out += parseSteamPrices(r.body)
            } catch (e: JSONException) {
                break
            }
        }
        return out
    }

    private fun encode(s: String): String = URLEncoder.encode(s, "UTF-8")
}
