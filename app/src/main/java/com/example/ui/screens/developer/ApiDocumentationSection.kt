package com.example.ui.screens.developer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.API_ENDPOINT_CHAT_COMPLETIONS
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.GlowLilac
import com.example.ui.theme.NeonBorderPurple

private enum class DocLanguage(val label: String) {
    CURL("cURL"),
    JS("JavaScript Fetch"),
    PYTHON("Python Requests"),
    KOTLIN("Android Kotlin"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ApiDocumentationSection(
    customApiBaseUrl: String,
    onCopiedFeedback: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var selectedLang by rememberSaveable { mutableStateOf(DocLanguage.CURL) }

    val baseUrlDisplay = customApiBaseUrl.trim().trimEnd('/').ifEmpty { "https://<YOUR_DEPLOYED_API_BASE_URL>" }
    val fullEndpoint = "$baseUrlDisplay$API_ENDPOINT_CHAT_COMPLETIONS"

    val snippet = when (selectedLang) {
        DocLanguage.CURL -> """
curl -X POST "$fullEndpoint" \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer YOUR_ABHI_API_KEY" \
  -d '{
    "message": "Tumko kisne banaya?",
    "conversation_id": null
  }'
        """.trimIndent()

        DocLanguage.JS -> """
const response = await fetch("$fullEndpoint", {
  method: "POST",
  headers: {
    "Content-Type": "application/json",
    "Authorization": "Bearer YOUR_ABHI_API_KEY",
  },
  body: JSON.stringify({
    message: "Tumko kisne banaya?",
    conversation_id: null,
  }),
});

const data = await response.json();
console.log(data.answer);
        """.trimIndent()

        DocLanguage.PYTHON -> """
import requests

response = requests.post(
    "$fullEndpoint",
    headers={
        "Content-Type": "application/json",
        "Authorization": "Bearer YOUR_ABHI_API_KEY",
    },
    json={
        "message": "Tumko kisne banaya?",
        "conversation_id": None,
    },
    timeout=30,
)

print(response.json()["answer"])
        """.trimIndent()

        DocLanguage.KOTLIN -> """
val payload = org.json.JSONObject()
    .put("message", "Tumko kisne banaya?")
    .put("conversation_id", org.json.JSONObject.NULL)
    .toString()

val url = java.net.URL("$fullEndpoint")
val conn = (url.openConnection() as java.net.HttpURLConnection).apply {
    requestMethod = "POST"
    setRequestProperty("Content-Type", "application/json")
    setRequestProperty("Authorization", "Bearer YOUR_ABHI_API_KEY")
    doOutput = true
}
conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
val responseText = conn.inputStream.bufferedReader().readText()
println(responseText)
        """.trimIndent()
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = "API Documentation",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = ElectricCyan.copy(alpha = 0.12f),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, ElectricCyan.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(14.dp),
            ) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(18.dp))
                Text(
                    text = "External HTTPS hosting is not deployed inside this Android project. Replace <YOUR_DEPLOYED_API_BASE_URL> in API Settings once you deploy your server endpoint. Use the API Playground to test your keys live inside ABHI AI.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, NeonBorderPurple.copy(alpha = 0.6f), RoundedCornerShape(18.dp)),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(16.dp),
            ) {
                Text("Endpoint Contract", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    text = "POST $API_ENDPOINT_CHAT_COMPLETIONS",
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    color = GlowLilac,
                )
                Text(
                    text = "Header: Authorization: Bearer abhi_live_...",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Response: { \"success\": true, \"model\": \"ABHI AI\", \"answer\": \"...\", \"conversation_id\": \"...\" }",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Status Codes: 200 OK • 400 Invalid Message • 401 Missing/Invalid/Revoked Key • 429 Rate Limit (30/min)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            DocLanguage.entries.forEach { lang ->
                FilterChip(
                    selected = selectedLang == lang,
                    onClick = { selectedLang = lang },
                    label = { Text(lang.label) },
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, NeonBorderPurple.copy(alpha = 0.7f), RoundedCornerShape(16.dp)),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = snippet,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = GlowLilac,
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                )
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("ABHI AI ${selectedLang.label}", snippet))
                        onCopiedFeedback("${selectedLang.label} snippet copied")
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(48.dp),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copy Code")
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp)),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(16.dp)) {
                Text("Firestore Collections Used", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text("• apiKeys — owner-isolated SHA-256 hashes & key metadata", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("• apiKeyLimits — atomic 60s sliding-window rate counters", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("• apiUsage — append-only telemetry (no message PII)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("• abhiKnowledge — cloud-synced Knowledge Center docs", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
