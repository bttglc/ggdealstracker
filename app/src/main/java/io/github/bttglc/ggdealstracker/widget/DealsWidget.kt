package io.github.bttglc.ggdealstracker.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.action.ActionParameters
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import io.github.bttglc.ggdealstracker.R
import io.github.bttglc.ggdealstracker.data.Deal
import io.github.bttglc.ggdealstracker.data.DealStore
import io.github.bttglc.ggdealstracker.data.Shop
import io.github.bttglc.ggdealstracker.data.Snapshot
import io.github.bttglc.ggdealstracker.ui.MainActivity
import io.github.bttglc.ggdealstracker.work.RefreshWorker
import java.text.NumberFormat
import java.util.Currency
import java.util.Date
import java.util.Locale

private val atlGreen = ColorProvider(day = Color(0xFF137333), night = Color(0xFF81C995))

class DealsWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = DealStore.get(context)
        provideContent {
            val snapshot by store.snapshot.collectAsState()
            val refreshing by store.refreshing.collectAsState()
            GlanceTheme {
                DealsContent(snapshot, refreshing)
            }
        }
    }
}

class DealsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DealsWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        RefreshWorker.schedule(context)
        if (DealStore.get(context).snapshot.value == null) RefreshWorker.refreshNow(context)
    }
}

class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        RefreshWorker.refreshNow(context)
    }
}

@Composable
private fun DealsContent(snapshot: Snapshot?, refreshing: Boolean) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(20.dp)
            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
    ) {
        Header(snapshot, refreshing)
        snapshot?.error?.let {
            Text(
                text = it,
                maxLines = 2,
                style = TextStyle(color = GlanceTheme.colors.error, fontSize = 11.sp),
                modifier = GlanceModifier.padding(end = 8.dp, bottom = 4.dp),
            )
        }
        when {
            snapshot == null || (snapshot.updatedAt == 0L && snapshot.deals.isEmpty()) -> Message(
                if (refreshing) "Loading prices…" else "Tap to add your gg.deals API key and Steam profile",
                actionStartActivity<MainActivity>(),
            )
            snapshot.deals.isEmpty() -> Message("No offers for your wishlist right now", null)
            else -> LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                items(snapshot.deals, itemId = { it.appId.toLong() }) { DealRow(it) }
            }
        }
    }
}

@Composable
private fun Header(snapshot: Snapshot?, refreshing: Boolean) {
    val context = LocalContext.current
    val status = when {
        refreshing -> "Updating…"
        snapshot == null || snapshot.updatedAt == 0L -> ""
        else -> "${snapshot.deals.size} offers · ${DateFormat.getTimeFormat(context).format(Date(snapshot.updatedAt))}"
    }
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // gg.deals' API terms ask for a visible credit that links to them.
        Text(
            text = "GG.deals",
            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold),
            modifier = GlanceModifier.clickable(viewUrl("https://gg.deals/")),
        )
        Text(
            text = status,
            maxLines = 1,
            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp, textAlign = TextAlign.End),
            modifier = GlanceModifier.defaultWeight().padding(start = 8.dp).clickable(actionStartActivity<MainActivity>()),
        )
        Image(
            provider = ImageProvider(R.drawable.ic_refresh),
            contentDescription = "Refresh",
            colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
            modifier = GlanceModifier.size(36.dp).padding(9.dp).clickable(actionRunCallback<RefreshAction>()),
        )
    }
}

@Composable
private fun DealRow(deal: Deal) {
    val percent = deal.discountPercent?.let { "-$it%" } ?: if (deal.atl) "ATL" else ""
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 4.dp, end = 8.dp)
            .clickable(viewUrl(deal.url)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            provider = ImageProvider(deal.shop.icon),
            contentDescription = deal.shop.label,
            colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
            modifier = GlanceModifier.size(14.dp),
        )
        Spacer(GlanceModifier.width(8.dp))
        Text(
            text = deal.title,
            maxLines = 1,
            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 13.sp),
            modifier = GlanceModifier.defaultWeight(),
        )
        Text(
            text = percent,
            maxLines = 1,
            style = TextStyle(
                color = if (deal.atl) atlGreen else GlanceTheme.colors.onSurfaceVariant,
                fontSize = 13.sp,
                fontWeight = if (deal.atl) FontWeight.Bold else FontWeight.Normal,
                textAlign = TextAlign.End,
            ),
            modifier = GlanceModifier.width(46.dp),
        )
        Text(
            text = formatPrice(deal),
            maxLines = 1,
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.End,
            ),
            modifier = GlanceModifier.width(66.dp),
        )
    }
}

@Composable
private fun Message(text: String, onClick: Action?) {
    Box(
        modifier = GlanceModifier.fillMaxSize().padding(end = 8.dp)
            .let { if (onClick != null) it.clickable(onClick) else it },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp, textAlign = TextAlign.Center),
        )
    }
}

private val Shop.icon: Int
    get() = when (this) {
        Shop.STEAM -> R.drawable.ic_shop_steam
        Shop.STORE -> R.drawable.ic_shop_store
        Shop.KEYSHOP -> R.drawable.ic_shop_key
    }

private val Shop.label: String
    get() = when (this) {
        Shop.STEAM -> "Steam"
        Shop.STORE -> "Official store"
        Shop.KEYSHOP -> "Keyshop"
    }

private fun viewUrl(url: String): Action =
    actionStartActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

/** Italian formatting: 17,99 €. */
private fun formatPrice(deal: Deal): String {
    val format = NumberFormat.getCurrencyInstance(Locale.ITALY)
    runCatching { format.currency = Currency.getInstance(deal.currency) }
    return format.format(deal.priceCents / 100.0)
}
