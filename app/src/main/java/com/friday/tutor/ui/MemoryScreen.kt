package com.friday.tutor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.friday.tutor.data.MemoryCategories
import com.friday.tutor.data.MemoryItem
import com.friday.tutor.data.MemoryStore

/** View, edit, add and delete everything Friday remembers. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MemoryScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var items by remember { mutableStateOf(MemoryStore.all(ctx)) }
    var editing by remember { mutableStateOf<MemoryItem?>(null) }
    var adding by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    fun reload() { items = MemoryStore.all(ctx) }

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        TopBar("Friday's memory", onBack) {
            TextButton(onClick = { adding = true }) { Text("+ Add") }
        }
        Text("Friday saves important things from your conversations here and uses them in every new call. You can edit or delete anything.",
            color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 18.dp))
        OutlinedTextField(query, { query = it }, placeholder = { Text("Search memory") }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), shape = RoundedCornerShape(14.dp))
        val shown = items.filter { query.isBlank() || it.text.contains(query, true) || it.category.contains(query, true) }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            if (shown.isEmpty()) item {
                Text("Nothing saved yet. Talk to Friday — she'll remember the important things.", color = TextDim, modifier = Modifier.padding(16.dp))
            }
            MemoryCategories.all.forEach { cat ->
                val inCat = shown.filter { it.category == cat }
                if (inCat.isNotEmpty()) {
                    item(key = "h_$cat") {
                        Text("$cat (${inCat.size})", color = Pink, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                    }
                    items(inCat, key = { it.id }) { m ->
                        Row(Modifier.fillMaxWidth().clickable { editing = m }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text((if (m.pinned) "📌 " else "• ") + m.text, color = TextMain, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            TextButton(onClick = { MemoryStore.delete(ctx, m.id); reload() }) { Text("✕", color = TextDim) }
                        }
                    }
                }
            }
            if (items.isNotEmpty()) item {
                TextButton(onClick = { confirmClear = true }, modifier = Modifier.padding(vertical = 16.dp)) {
                    Text("Delete all memories", color = Red)
                }
            }
        }
    }

    if (editing != null || adding) {
        val m = editing
        var text by remember(m) { mutableStateOf(m?.text ?: "") }
        var cat by remember(m) { mutableStateOf(m?.category ?: MemoryCategories.ABOUT) }
        var pinned by remember(m) { mutableStateOf(m?.pinned ?: false) }
        AlertDialog(
            onDismissRequest = { editing = null; adding = false },
            title = { Text(if (m == null) "Add memory" else "Edit memory") },
            text = {
                Column {
                    OutlinedTextField(text, { text = it }, label = { Text("What Friday should remember") })
                    Text("Category", color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                    androidx.compose.foundation.layout.FlowRow {
                        MemoryCategories.all.forEach { c ->
                            Text(c, fontSize = 12.sp, color = if (c == cat) Bg else TextMain,
                                modifier = Modifier.padding(3.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(if (c == cat) Pink else Card)
                                    .clickable { cat = c }
                                    .padding(horizontal = 10.dp, vertical = 5.dp))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { pinned = !pinned }.padding(top = 6.dp)) {
                        androidx.compose.material3.Checkbox(pinned, { pinned = it })
                        Text("📌 Important (always remember)", color = TextMain, fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (m == null) {
                        val saved = MemoryStore.remember(ctx, cat, text)
                        if (pinned) MemoryStore.update(ctx, saved.copy(pinned = true))
                    } else MemoryStore.update(ctx, m.copy(text = text.trim(), category = cat, pinned = pinned))
                    editing = null; adding = false; reload()
                }, enabled = text.isNotBlank()) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null; adding = false }) { Text("Cancel") } }
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Delete all memories?") },
            text = { Text("Friday will forget everything she saved about you (notes and reports are kept).") },
            confirmButton = { TextButton(onClick = { MemoryStore.clear(ctx); reload(); confirmClear = false }) { Text("Delete all", color = Red) } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
        )
    }
}

