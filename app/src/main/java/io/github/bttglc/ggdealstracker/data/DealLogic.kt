package io.github.bttglc.ggdealstracker.data

import kotlin.math.roundToInt

/**
 * Picks the cheaper of the official-store and keyshop prices and works out the shop
 * icon, the discount and the ATL flag. Returns null when nobody sells the game.
 */
fun buildDeal(appId: Int, gg: GgPrices, steam: SteamPrice?): Deal? {
    val retail = gg.currentRetail
    val keys = gg.currentKeyshops
    val (price, isKeyshop) = when {
        retail == null && keys == null -> return null
        retail == null -> keys!! to true
        keys == null -> retail to false
        keys < retail -> keys to true
        else -> retail to false
    }

    val historicalLow = if (isKeyshop) gg.historicalKeyshops else gg.historicalRetail
    val steamComparable = steam?.takeIf { it.currency.equals(gg.currency, ignoreCase = true) }

    val shop = when {
        isKeyshop -> Shop.KEYSHOP
        steamComparable != null && steamComparable.finalCents == price -> Shop.STEAM
        else -> Shop.STORE
    }

    val discount = steamComparable
        ?.takeIf { it.initialCents > 0 }
        ?.let { (100.0 * (it.initialCents - price) / it.initialCents).roundToInt().coerceAtLeast(0) }

    return Deal(
        appId = appId,
        title = gg.title,
        url = gg.url,
        priceCents = price,
        currency = gg.currency,
        shop = shop,
        discountPercent = discount,
        atl = historicalLow != null && price <= historicalLow,
    )
}

/** ATL first, then biggest discount, then title. */
val dealOrder: Comparator<Deal> = compareByDescending<Deal> { it.atl }
    .thenByDescending { it.discountPercent ?: -1 }
    .thenBy { it.title.lowercase() }
