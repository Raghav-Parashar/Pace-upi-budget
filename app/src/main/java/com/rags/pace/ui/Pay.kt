package com.rags.pace.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.rags.pace.core.Bucket
import com.rags.pace.core.Upi
import com.rags.pace.core.UpiLink
import com.rags.pace.core.UpiStatus
import com.rags.pace.core.rupees
import com.rags.pace.data.Prefs
import com.rags.pace.data.Repo

/** UPI apps that Scan and pay can hand a payment to. A null package lets Android ask each time. */
data class PayApp(val id: String, val name: String, val pkg: String?)

val PayApps = listOf(
    PayApp("gpay", "Google Pay", "com.google.android.apps.nbu.paisa.user"),
    PayApp("phonepe", "PhonePe", "com.phonepe.app"),
    PayApp("paytm", "Paytm", "net.one97.paytm"),
    PayApp("any", "Ask each time", null),
)

fun payAppOf(id: String): PayApp = PayApps.firstOrNull { it.id == id } ?: PayApps.first()

/** Opens Google's code scanner. It needs no camera permission of Pace's own. */
fun scanUpiCode(context: Context, onLink: (UpiLink) -> Unit, onProblem: (String) -> Unit) {
    val options = GmsBarcodeScannerOptions.Builder()
        .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
        .enableAutoZoom()
        .build()
    GmsBarcodeScanning.getClient(context, options).startScan()
        .addOnSuccessListener { code ->
            val link = code.rawValue?.let { Upi.parse(it) }
            if (link != null) onLink(link) else onProblem("That is not a UPI payment code.")
        }
        .addOnFailureListener { onProblem("The scanner could not start. Try again in a moment.") }
}

/**
 * Pay through Pace: the budget check happens before the money leaves. Pace then hands
 * the payment to Google Pay, and logs it when Google Pay reports the result.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaySheet(link: UpiLink, ui: Ui, repo: Repo, onDone: () -> Unit) {
    val context = LocalContext.current
    val payAppId by Prefs.get(context).payApp.collectAsState()
    val app = payAppOf(payAppId)
    val appName = if (app.pkg == null) "a UPI app" else app.name
    var amount by remember { mutableStateOf(link.amountPaise?.let { plainRupees(it) } ?: "") }
    var bucket by remember { mutableStateOf(if (ui.active != null) Bucket.OUTING else Bucket.DAILY) }
    var friends by remember { mutableIntStateOf(0) }
    var names by remember { mutableStateOf("") }
    var askOutcome by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    val paise = link.amountPaise ?: toPaise(amount)
    val each = if (paise != null) paise / (friends + 1) else 0L
    val mine = if (paise != null) paise - each * friends else 0L

    // A payee paid before keeps the bucket chosen last time, unless an outing is running.
    LaunchedEffect(link.payeeId) {
        if (ui.active == null) repo.rememberedBucket(link.payeeId)?.let { bucket = it }
    }

    fun log(ref: String?) {
        paise?.let {
            repo.addSpend(
                paise = it,
                bucket = bucket,
                note = link.note,
                people = people(names, friends),
                payee = link.displayName,
                payeeKey = link.payeeId,
                source = "pace_pay",
                ref = ref,
            )
        }
        onDone()
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val outcome = Upi.parseResponse(result.data?.getStringExtra("response"))
        when (outcome.status) {
            UpiStatus.SUCCESS -> log(outcome.ref)
            UpiStatus.FAILURE -> failed = true
            // Some UPI apps report nothing back, so ask instead of guessing.
            UpiStatus.PENDING, UpiStatus.UNKNOWN -> askOutcome = true
        }
    }

    fun pay() {
        val target = paise ?: return
        val view = Intent(Intent.ACTION_VIEW, Uri.parse(link.payUri(target)))
        try {
            launcher.launch(if (app.pkg != null) Intent(view).setPackage(app.pkg) else view)
        } catch (e: ActivityNotFoundException) {
            try {
                launcher.launch(view)
            } catch (none: ActivityNotFoundException) {
                failed = true
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDone,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column {
                Text("Paying", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(link.displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                if (link.payeeName.isNotBlank()) {
                    Text(link.payeeId, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            OutlinedTextField(
                value = amount,
                onValueChange = { amount = it },
                enabled = link.amountPaise == null,
                label = { Text(if (link.amountPaise == null) "Amount" else "Amount set by the code") },
                prefix = { Text("₹") },
                singleLine = true,
                textStyle = MaterialTheme.typography.headlineMedium,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )

            if (paise != null) ImpactCard(ui, repo, mine, each, friends, bucket)

            BucketChips(bucket, showFixed = ui.config.fixedPaise > 0) { bucket = it }
            SplitStepper(friends) { friends = it }
            if (friends > 0) {
                OutlinedTextField(
                    value = names,
                    onValueChange = { names = it },
                    label = { Text("Names, comma separated (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FriendChips(ui, names) { picked, count ->
                    names = picked
                    if (count > friends) friends = count
                }
            }

            if (paise != null && !link.canCarryAmount && link.amountPaise == null) {
                Text(
                    "This code is locked by the shop, so the UPI app will ask for the amount again. Enter ${rupees(paise)} there.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(enabled = paise != null, onClick = { pay() }, modifier = Modifier.fillMaxWidth()) {
                Text(if (paise != null) "Pay ${rupees(paise)} with $appName" else "Pay with $appName")
            }
        }
    }

    if (askOutcome) {
        AlertDialog(
            onDismissRequest = { askOutcome = false },
            title = { Text("Did the payment go through?") },
            text = { Text("The UPI app did not report a result. Pace logs the spend only if you confirm it.") },
            confirmButton = { TextButton(onClick = { askOutcome = false; log(null) }) { Text("Yes, log it") } },
            dismissButton = { TextButton(onClick = { askOutcome = false }) { Text("No") } },
        )
    }
    if (failed) {
        AlertDialog(
            onDismissRequest = { failed = false },
            title = { Text("Payment not completed") },
            text = { Text("Nothing was logged. You can try again or close this sheet.") },
            confirmButton = { TextButton(onClick = { failed = false }) { Text("OK") } },
        )
    }
}
