package com.friday.tutor.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.friday.tutor.export.ExportFormat
import com.friday.tutor.export.Exporter

/** "PDF · Word · Text" export buttons (open the share sheet: save to Files, WhatsApp, email…). */
@Composable
fun ExportBar(title: String, markdown: () -> String) {
    val ctx = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ExportFormat.entries.forEach { f ->
            OutlinedButton(onClick = {
                try { Exporter.share(ctx, title, markdown(), f) }
                catch (e: Exception) { Toast.makeText(ctx, "Export failed: ${e.message}", Toast.LENGTH_LONG).show() }
            }, modifier = Modifier.weight(1f)) { Text("⬇ ${f.label}", fontSize = 13.sp) }
        }
    }
}
