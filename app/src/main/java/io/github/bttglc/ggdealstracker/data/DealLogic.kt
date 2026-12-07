package io.github.bttglc.ggdealstracker.data

import kotlin.math.roundToInt

/**
 * Picks the cheaper of the official-store and keyshop prices and works out the shop
 * icon, the discount and the ATL flag. Returns null when nobody sells the game.
 */
fun buildDeal(appId: Int, gg: GgPrices, steam: SteamPrice?): Deal? {
    val retailPrice = gg.currentRetail
    val keysPrice = gg.currentKeyshops
    val (price, isKeyshop) = when {
        retailPrice == null && keysPrice == null -> return null
        retailPrice == null -> keysPrice!! to true
        keysPrice == null -> retailPrice to false
        keysPrice < retailPrice -> keysPrice to true
        else -> retailPrice to false
    }

    val steamComparable = steam?.takeIf { it.currency.equals(gg.currency, ignoreCase = true) }

    fun discountFor(cents: Long): Int? = steamComparable
        ?.takeIf { it.initialCents > 0 }
        ?.let { (100.0 * (it.initialCents - cents) / it.initialCents).roundToInt().coerceAtLeast(0) }

    fun retailShopFor(cents: Long): Shop =
        if (steamComparable != null && steamComparable.finalCents == cents) Shop.STEAM else Shop.STORE

    val historicalLow = if (isKeyshop) gg.historicalKeyshops else gg.historicalRetail
    val shop = if (isKeyshop) Shop.KEYSHOP else retailShopFor(price)

    val retailFallback = if (isKeyshop && retailPrice != null) {
        RetailOffer(
            priceCents = retailPrice,
            shop = retailShopFor(retailPrice),
            discountPercent = discountFor(retailPrice),
            atl = gg.historicalRetail != null && retailPrice <= gg.historicalRetail,
        )
    } else {
        null
    }

    return Deal(
        appId = appId,
        title = gg.title,
        url = gg.url,
        priceCents = price,
        currency = gg.currency,
        shop = shop,
        discountPercent = discountFor(price),
        atl = historicalLow != null && price <= historicalLow,
        retail = retailFallback,
    )
}

enum class SortMode {
    DEFAULT,
    PRICE,
    DISCOUNT,
    TITLE;

    fun next(): SortMode = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromName(name: String?): SortMode = entries.find { it.name == name } ?: DEFAULT
    }
}

enum class ShopFilter {
    ALL,
    OFFICIAL,
    STEAM;

    fun next(): ShopFilter = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromName(name: String?): ShopFilter = entries.find { it.name == name } ?: ALL
    }
}

/** ATL first, then biggest discount, then title. */
val dealOrder: Comparator<Deal> = compareByDescending<Deal> { it.atl }
    .thenByDescending { it.discountPercent ?: -1 }
    .thenBy { it.title.lowercase() }

private val priceOrder: Comparator<Deal> = compareBy<Deal> { it.priceCents }
    .thenByDescending { it.discountPercent ?: -1 }
    .thenBy { it.title.lowercase() }

private val discountOrder: Comparator<Deal> = compareByDescending<Deal> { it.discountPercent ?: -1 }
    .thenBy { it.priceCents }
    .thenBy { it.title.lowercase() }

private val titleOrder: Comparator<Deal> = compareBy { it.title.lowercase() }

fun Deal.officialOffer(): Deal? = when {
    shop != Shop.KEYSHOP -> this
    retail != null -> copy(
        priceCents = retail.priceCents,
        shop = retail.shop,
        discountPercent = retail.discountPercent,
        atl = retail.atl,
        retail = null,
    )
    else -> null
}

fun filterAndSortDeals(
    deals: List<Deal>,
    sort: SortMode = SortMode.DEFAULT,
    shop: ShopFilter = ShopFilter.ALL,
    atlOnly: Boolean = false,
): List<Deal> {
    val byShop = when (shop) {
        ShopFilter.ALL -> deals
        ShopFilter.OFFICIAL -> deals.mapNotNull { it.officialOffer() }
        ShopFilter.STEAM -> deals.mapNotNull { it.officialOffer()?.takeIf { o -> o.shop == Shop.STEAM } }
    }
    val filtered = if (atlOnly) byShop.filter { it.atl } else byShop
    val comparator = when (sort) {
        SortMode.DEFAULT -> dealOrder
        SortMode.PRICE -> priceOrder
        SortMode.DISCOUNT -> discountOrder
        SortMode.TITLE -> titleOrder
    }
    return filtered.sortedWith(comparator)
}
