package io.github.bttglc.ggdealstracker.data

import java.math.RoundingMode
import org.json.JSONObject

/** One game from the gg.deals prices API. Prices are in cents of [currency]. */
data class GgPrices(
    val title: String,
    val url: String,
    val currentRetail: Long?,
    val currentKeyshops: Long?,
    val historicalRetail: Long?,
    val historicalKeyshops: Long?,
    val currency: String,
)

/** Steam's own price for a game, in cents. */
data class SteamPrice(val initialCents: Long, val finalCents: Long, val currency: String)

/** App IDs from IWishlistService/GetWishlist, highest priority first. */
fun parseWishlist(body: String): List<Int> {
    val items = JSONObject(body).optJSONObject("response")?.optJSONArray("items") ?: return emptyList()
    return List(items.length()) { items.getJSONObject(it) }
        .sortedBy { it.optInt("priority", Int.MAX_VALUE) }
        .map { it.getInt("appid") }
        .distinct()
}

/**
 * gg.deals `/v1/prices/by-steam-app-id/` body. Games gg.deals doesn't know come back as
 * null and are left out. Throws [UserFacingException] with gg.deals' own message when
 * the request was refused.
 */
fun parseGgPrices(body: String): Map<Int, GgPrices> {
    val root = JSONObject(body)
    if (!root.optBoolean("success")) {
        val message = root.optJSONObject("data")?.optString("message").orEmpty()
        throw UserFacingException("gg.deals: ${message.ifBlank { "request failed" }}")
    }
    val data = root.optJSONObject("data") ?: return emptyMap()
    val out = HashMap<Int, GgPrices>()
    for (key in data.keys()) {
        val game = data.optJSONObject(key) ?: continue
        val prices = game.optJSONObject("prices") ?: continue
        out[key.toInt()] = GgPrices(
            title = game.optString("title"),
            url = game.optString("url"),
            currentRetail = prices.cents("currentRetail"),
            currentKeyshops = prices.cents("currentKeyshops"),
            historicalRetail = prices.cents("historicalRetail"),
            historicalKeyshops = prices.cents("historicalKeyshops"),
            currency = prices.optString("currency", "EUR"),
        )
    }
    return out
}

private fun JSONObject.cents(name: String): Long? =
    if (isNull(name)) null
    else optString(name).toBigDecimalOrNull()?.movePointRight(2)?.setScale(0, RoundingMode.HALF_UP)?.toLong()

/** Steam `appdetails?filters=price_overview` body. Free or unsold games are left out. */
fun parseSteamPrices(body: String): Map<Int, SteamPrice> {
    val root = JSONObject(body)
    val out = HashMap<Int, SteamPrice>()
    for (key in root.keys()) {
        // "data" is an empty array, not an object, for games without a price.
        val overview = root.optJSONObject(key)?.optJSONObject("data")?.optJSONObject("price_overview") ?: continue
        out[key.toInt()] = SteamPrice(
            initialCents = overview.getLong("initial"),
            finalCents = overview.getLong("final"),
            currency = overview.optString("currency"),
        )
    }
    return out
}

sealed interface SteamProfile {
    data class Id64(val id: String) : SteamProfile
    data class Vanity(val name: String) : SteamProfile
}

/**
 * Accepts a SteamID64, a profile URL (`/profiles/<id>` or `/id/<name>`) or a bare custom
 * URL name.
 */
fun parseSteamProfile(input: String): SteamProfile? {
    val text = input.trim().trimEnd('/')
    if (text.isEmpty()) return null
    Regex("""^7656\d{13}$""").find(text)?.let { return SteamProfile.Id64(it.value) }
    Regex("""/profiles/(7656\d{13})""").find(text)?.let { return SteamProfile.Id64(it.groupValues[1]) }
    Regex("""/id/([^/?#]+)""").find(text)?.let { return SteamProfile.Vanity(it.groupValues[1]) }
    if (text.contains('/') || text.contains(' ')) return null
    return SteamProfile.Vanity(text)
}

/** steamcommunity.com `?xml=1` profile body. */
fun parseSteamIdXml(body: String): String? =
    Regex("""<steamID64>(\d+)</steamID64>""").find(body)?.groupValues?.get(1)
