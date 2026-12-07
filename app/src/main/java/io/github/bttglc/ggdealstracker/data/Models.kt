package io.github.bttglc.ggdealstracker.data

import org.json.JSONArray
import org.json.JSONObject

/** Where the cheapest current price comes from. gg.deals' API does not name the shop. */
enum class Shop {
    /** Official store price that matches Steam's own current price. */
    STEAM,

    /** Some other official store (GOG, Humble, Fanatical, ...). */
    STORE,

    /** Keyshop (G2A, Kinguin, ...). */
    KEYSHOP,
}

data class Deal(
    val appId: Int,
    val title: String,
    /** gg.deals game page, kept as returned by the API. */
    val url: String,
    val priceCents: Long,
    val currency: String,
    val shop: Shop,
    /** Discount against Steam's regular price, or null when Steam has no price. */
    val discountPercent: Int?,
    /** Current price is at or below gg.deals' historical low for the same shop type. */
    val atl: Boolean,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("appId", appId)
        .put("title", title)
        .put("url", url)
        .put("priceCents", priceCents)
        .put("currency", currency)
        .put("shop", shop.name)
        .put("discountPercent", discountPercent ?: JSONObject.NULL)
        .put("atl", atl)

    companion object {
        fun fromJson(o: JSONObject) = Deal(
            appId = o.getInt("appId"),
            title = o.getString("title"),
            url = o.getString("url"),
            priceCents = o.getLong("priceCents"),
            currency = o.getString("currency"),
            shop = Shop.valueOf(o.getString("shop")),
            discountPercent = if (o.isNull("discountPercent")) null else o.getInt("discountPercent"),
            atl = o.getBoolean("atl"),
        )
    }
}

data class Snapshot(
    val deals: List<Deal>,
    /** Epoch millis of the last refresh that reached gg.deals; 0 if none yet. */
    val updatedAt: Long,
    val wishlistSize: Int,
    val error: String?,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("deals", JSONArray().apply { deals.forEach { put(it.toJson()) } })
        .put("updatedAt", updatedAt)
        .put("wishlistSize", wishlistSize)
        .put("error", error ?: JSONObject.NULL)

    companion object {
        val EMPTY = Snapshot(emptyList(), 0, 0, null)

        fun fromJson(o: JSONObject): Snapshot {
            val arr = o.getJSONArray("deals")
            return Snapshot(
                deals = List(arr.length()) { Deal.fromJson(arr.getJSONObject(it)) },
                updatedAt = o.getLong("updatedAt"),
                wishlistSize = o.optInt("wishlistSize"),
                error = if (o.isNull("error")) null else o.getString("error"),
            )
        }
    }
}

/** Error whose message is fit to show on the widget as is. */
class UserFacingException(message: String) : Exception(message)
