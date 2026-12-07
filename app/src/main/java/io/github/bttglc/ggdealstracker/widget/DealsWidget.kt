package io.github.bttglc.ggdealstracker.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.currentState
import androidx.glance.action.Action
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.action.ActionParameters
import androidx.glance.background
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
import androidx.glance.layout.wrapContentHeight
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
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

// Always dark, whatever the system theme: black background, white text and icons.
private val white = ColorProvider(Color.White)
private val atlGreen = ColorProvider(Color(0xFF4CD97B))
private val errorRed = ColorProvider(Color(0xFFFF8A80))

/** Below this height (about one home-screen row) the header moves to the end of the list. */
private val tallHeight = 120.dp

private val collapsedKey = booleanPreferencesKey("collapsed")

class DealsWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(
        setOf(DpSize(180.dp, 40.dp), DpSize(180.dp, tallHeight)),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = DealStore.get(context)
        provideContent {
            val prefs = currentState<Preferences>()
            val collapsed = prefs[collapsedKey] ?: false
            val snapshot by store.snapshot.collectAsState()
            val refreshing by store.refreshing.collectAsState()
            DealsContent(snapshot, refreshing, collapsed)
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

class ToggleCollapseAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        updateAppWidgetState(context, glanceId) { prefs ->
            prefs[collapsedKey] = !(prefs[collapsedKey] ?: false)
        }
        DealsWidget().update(context, glanceId)
    }
}

/**
 * Tall widget: header, error, then the list. One row high: the list fills the widget and
 * the header and error sit after the last deal, so the visible lines are all deals.
 * Tapping the GG.deals header bar collapses the card to a single line (and expands it again).
 */
@Composable
private fun DealsContent(snapshot: Snapshot?, refreshing: Boolean, collapsed: Boolean) {
    val compact = LocalSize.current.height < tallHeight
    Box(
        modifier = GlanceModifier.fillMaxSize(),
        contentAlignment = Alignment.TopStart,
    ) {
        val cardSize = if (collapsed) {
            GlanceModifier.fillMaxWidth().wrapContentHeight()
        } else {
            GlanceModifier.fillMaxSize()
        }
        Column(
            modifier = cardSize
                .appWidgetBackground()
                .background(Color.Black)
                .cornerRadius(20.dp)
                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        ) {
            if (collapsed) {
                Header(snapshot, refreshing)
                return@Column
            }
            if (!compact) {
                Header(snapshot, refreshing)
                ErrorLine(snapshot?.error)
            }
            when {
                snapshot == null || (snapshot.updatedAt == 0L && snapshot.deals.isEmpty()) -> Message(
                    when {
                        refreshing -> "Loading prices…"
                        compact && snapshot?.error != null -> snapshot.error
                        else -> "Tap to add your gg.deals API key and Steam profile"
                    },
                    actionStartActivity<MainActivity>(),
                )
                snapshot.deals.isEmpty() -> Message(
                    if (compact && snapshot.error != null) snapshot.error else "No offers for your wishlist right now",
                    actionStartActivity<MainActivity>(),
                )
                else -> LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(snapshot.deals, itemId = { it.appId.toLong() }) { DealRow(it) }
                    if (compact) {
                        item(itemId = -1L) {
                            Column(modifier = GlanceModifier.fillMaxWidth().padding(top = 4.dp)) {
                                Header(snapshot, refreshing)
                                ErrorLine(snapshot.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorLine(error: String?) {
    if (error == null) return
    Text(
        text = error,
        maxLines = 2,
        style = TextStyle(color = errorRed, fontSize = 11.sp),
        modifier = GlanceModifier.padding(end = 8.dp, bottom = 4.dp),
    )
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
        Row(
            modifier = GlanceModifier
                .defaultWeight()
                .padding(vertical = 8.dp)
                .clickable(actionRunCallback<ToggleCollapseAction>()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "GG.deals",
                style = TextStyle(color = white, fontSize = 14.sp, fontWeight = FontWeight.Bold),
            )
            Text(
                text = status,
                maxLines = 1,
                style = TextStyle(color = white, fontSize = 12.sp, textAlign = TextAlign.End),
                modifier = GlanceModifier.defaultWeight().padding(start = 8.dp),
            )
        }
        Image(
            provider = ImageProvider(R.drawable.arcticons_refresh),
            contentDescription = "Refresh",
            modifier = GlanceModifier.size(36.dp).padding(8.dp).clickable(actionRunCallback<RefreshAction>()),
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
            modifier = GlanceModifier.size(18.dp),
        )
        Spacer(GlanceModifier.width(8.dp))
        Text(
            text = deal.title,
            maxLines = 1,
            style = TextStyle(color = white, fontSize = 13.sp),
            modifier = GlanceModifier.defaultWeight(),
        )
        Text(
            text = percent,
            maxLines = 1,
            style = TextStyle(
                color = if (deal.atl) atlGreen else white,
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
                color = white,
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
            style = TextStyle(color = white, fontSize = 13.sp, textAlign = TextAlign.Center),
        )
    }
}

private val Shop.icon: Int
    get() = when (this) {
        Shop.STEAM -> R.drawable.arcticons_steam
        Shop.STORE -> R.drawable.arcticons_shopping
        Shop.KEYSHOP -> R.drawable.arcticons_key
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
