package io.github.bttglc.ggdealstracker.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.bttglc.ggdealstracker.data.DealFetcher
import io.github.bttglc.ggdealstracker.data.DealStore
import io.github.bttglc.ggdealstracker.data.Settings
import io.github.bttglc.ggdealstracker.data.UserFacingException
import io.github.bttglc.ggdealstracker.widget.DealsWidgetReceiver
import io.github.bttglc.ggdealstracker.work.RefreshWorker
import java.io.IOException
import java.util.Date
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Settings(this).isConfigured) RefreshWorker.schedule(this)
        setContent {
            val context = LocalContext.current
            val colors = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            MaterialTheme(colorScheme = colors) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    SettingsScreen()
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen() {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    val store = remember { DealStore.get(context) }
    val snapshot by store.snapshot.collectAsState()
    val refreshing by store.refreshing.collectAsState()
    val scope = rememberCoroutineScope()

    var apiKey by remember { mutableStateOf(settings.apiKey) }
    var profile by remember { mutableStateOf(settings.steamProfile) }
    var saving by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("GG Deals Tracker", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Shows the cheapest gg.deals price for every game on your Steam wishlist.",
            style = MaterialTheme.typography.bodyMedium,
        )

        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it.trim() },
            label = { Text("gg.deals API key") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        TextButton(onClick = { context.openUrl("https://gg.deals/api/") }) {
            Text("Get a free key on gg.deals")
        }

        OutlinedTextField(
            value = profile,
            onValueChange = { profile = it },
            label = { Text("Steam profile link, custom URL name or ID") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            "Your wishlist must be public: Steam > Edit profile > Privacy settings > Game details: Public.",
            style = MaterialTheme.typography.bodySmall,
        )

        formError?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = !saving && apiKey.isNotBlank() && profile.isNotBlank(),
                onClick = {
                    saving = true
                    formError = null
                    scope.launch {
                        try {
                            val steamId = DealFetcher.resolveSteamId(profile)
                            val profileChanged = steamId != settings.steamId
                            settings.apiKey = apiKey
                            settings.steamProfile = profile.trim()
                            settings.steamId = steamId
                            if (profileChanged) store.clear()
                            RefreshWorker.schedule(context)
                            RefreshWorker.refreshNow(context, replace = true)
                        } catch (e: UserFacingException) {
                            formError = e.message
                        } catch (e: IOException) {
                            formError = "No connection to Steam"
                        } finally {
                            saving = false
                        }
                    }
                },
            ) { Text(if (saving) "Checking…" else "Save and refresh") }

            OutlinedButton(onClick = { context.pinWidget() }) { Text("Add widget") }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val snap = snapshot
                val status = when {
                    refreshing -> "Updating prices…"
                    snap == null || snap.updatedAt == 0L -> "No prices yet"
                    else -> "Last update ${DateFormat.getTimeFormat(context).format(Date(snap.updatedAt))}: " +
                        "${snap.deals.size} offers for ${snap.wishlistSize} wishlist games"
                }
                Text(status, style = MaterialTheme.typography.bodyMedium)
                snap?.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        }

        Text(
            "Percent is the discount from Steam's regular price; green means the price is at its " +
                "all-time low on gg.deals. Icons: Steam, other official store, keyshop.",
            style = MaterialTheme.typography.bodySmall,
        )
        TextButton(onClick = { context.openUrl("https://gg.deals/") }) {
            Text("Prices from GG.deals. Unofficial app, not affiliated with GG.deals.")
        }
    }
}

private fun Context.openUrl(url: String) {
    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
}

private fun Context.pinWidget() {
    val manager = getSystemService(AppWidgetManager::class.java)
    if (manager.isRequestPinAppWidgetSupported) {
        manager.requestPinAppWidget(ComponentName(this, DealsWidgetReceiver::class.java), null, null)
    }
}
