package com.khatasync

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.khatasync.ai.LocalLlmEngine
import com.khatasync.bridge.OfficeKitExporter
import com.khatasync.data.*
import com.khatasync.domain.ReconciliationEngine
import com.khatasync.telemetry.DeviceTelemetryMonitor
import kotlinx.coroutines.launch
import java.time.LocalDate

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val telemetryMonitor = DeviceTelemetryMonitor(this)
        val llmEngine = LocalLlmEngine()

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                KhataSyncApp(telemetryMonitor = telemetryMonitor, llmEngine = llmEngine)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KhataSyncApp(
    telemetryMonitor: DeviceTelemetryMonitor,
    llmEngine: LocalLlmEngine
) {
    val scope = rememberCoroutineScope()
    var syncStatus by remember { mutableStateOf("Ready (100% Offline Mode)") }

    val sampleResults = remember {
        val po = BillDocument(
            id = "po-1",
            documentNumber = "PO-2026-104",
            type = DocumentType.PURCHASE_ORDER,
            vendorName = "Shree Balaji Packaging",
            vendorGstin = "29ABCDE1234F1Z5",
            issueDateIso = LocalDate.now().minusDays(48).toString(),
            items = listOf(LineItem("Corrugated Boxes 12x12", 100.0, 42.0, 18.0)),
            declaredTotalInr = 4956.0,
            direction = Direction.PURCHASE // we bought the boxes, so we owe the vendor
        )
        // Delivered 2 days after the PO: the MSMED clock starts here, not at the invoice date.
        val challan = po.copy(
            id = "ch-1",
            documentNumber = "CH-882",
            type = DocumentType.DELIVERY_CHALLAN,
            issueDateIso = LocalDate.now().minusDays(46).toString(),
            items = listOf(LineItem("Corrugated Boxes 12x12", 95.0, 42.0, 18.0)),
            declaredTotalInr = 4708.2
        )
        val invoice = po.copy(
            id = "inv-1",
            documentNumber = "INV-2026-991",
            type = DocumentType.GST_INVOICE,
            issueDateIso = LocalDate.now().minusDays(44).toString(),
            items = listOf(LineItem("Corrugated Boxes 12x12", 100.0, 45.0, 18.0)),
            declaredTotalInr = 5310.0
        )
        listOf(ReconciliationEngine.reconcileThreeWay(po, challan, invoice))
    }

    val telemetry = remember {
        telemetryMonitor.snapshot(
            ocrLatencyMs = 0L,
            llmLatencyMs = 0L,
            activeBackend = llmEngine.activeBackendLabel
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("KhataSync • Offline MSME Shield", fontWeight = FontWeight.Bold) }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("HackTracker Telemetry HUD", fontWeight = FontWeight.SemiBold)
                        Text("Backend: ${telemetry.activeBackend}")
                        Text("Thermal: ${telemetry.thermalStatusLabel} | Battery: ${telemetry.batteryTempCelsius}°C")
                        Text("Bridge Status: $syncStatus", color = Color(0xFF80CBC4))
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = {
                            scope.launch {
                                val res = OfficeKitExporter.pushToLocalCompanion(sampleResults)
                                syncStatus = res.getOrElse { "Local Companion Offline (Saved CSV Ready)" }
                            }
                        }) {
                            Text("Sync Batch to Office Kit Companion")
                        }
                    }
                }
            }

            items(sampleResults) { result ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "${result.vendorName} (${result.referenceKey})",
                            fontWeight = FontWeight.Bold
                        )
                        Text("Status: ${result.severity} • Total: ₹${"%.2f".format(result.invoiceTotalInr)}")
                        Text(
                            "MSMED pay-by: ${result.payByIso ?: "paused (objection open)"} • ${result.clockBasis} " +
                                "(Remaining: ${result.daysRemainingMsmed}d | Est. Interest: ₹${"%.2f".format(result.estimatedStatutoryInterestInr)})"
                        )
                        result.discrepancies.forEach { d ->
                            Text(
                                "• ${d.field}: expected ${d.expected}, got ${d.actual} (Δ ₹${"%.2f".format(d.impactInr)})",
                                color = Color(0xFFFF8A80)
                            )
                        }
                    }
                }
            }
        }
    }
}
