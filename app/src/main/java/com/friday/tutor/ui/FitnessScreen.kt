package com.friday.tutor.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.friday.tutor.data.Fitness
import com.friday.tutor.data.FitnessInput
import com.friday.tutor.data.FitnessResult
import com.friday.tutor.data.MemoryCategories
import com.friday.tutor.data.MemoryStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** BMI, BMR, TDEE, calories and macros. "Ask Friday" opens the chat with a meal/workout plan request. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FitnessScreen(onBack: () -> Unit, onAskFriday: (String) -> Unit) {
    val ctx = LocalContext.current
    val last = remember { Fitness.last(ctx) }
    var age by remember { mutableStateOf(last?.optInt("age")?.takeIf { it > 0 }?.toString() ?: "") }
    var male by remember { mutableStateOf(last?.optBoolean("male", true) ?: true) }
    var height by remember { mutableStateOf(last?.optDouble("height")?.takeIf { !it.isNaN() && it > 0 }?.toInt()?.toString() ?: "") }
    var weight by remember { mutableStateOf(last?.optDouble("weight")?.takeIf { !it.isNaN() && it > 0 }?.toString() ?: "") }
    var activity by remember { mutableStateOf(last?.optDouble("activity")?.takeIf { !it.isNaN() && it > 0 } ?: 1.375) }
    var goal by remember { mutableStateOf(last?.optString("goal")?.ifBlank { null } ?: "lose") }
    var diet by remember { mutableStateOf(last?.optString("diet") ?: "") }
    var result by remember { mutableStateOf<FitnessResult?>(null) }
    var input by remember { mutableStateOf<FitnessInput?>(null) }
    val history = remember(result) { Fitness.history(ctx) }

    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        TopBar("Diet & fitness", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            SectionCard("Your details") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(age, { age = it.filter(Char::isDigit) }, label = { Text("Age") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                    OutlinedTextField(height, { height = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Height cm") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(weight, { weight = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Weight kg") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }
                Text("Height in feet? 5'8\" ≈ 173 cm (1 inch = 2.54 cm)", color = TextDim, fontSize = 11.sp)
                Row(Modifier.padding(top = 8.dp)) {
                    Pick("♂ Male", male) { male = true }
                    Pick("♀ Female", !male) { male = false }
                }
                Text("Activity", color = TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                FlowRow { Fitness.activities.forEach { (v, l) -> Pick(l, activity == v) { activity = v } } }
                Text("Goal", color = TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                FlowRow { Fitness.goals.forEach { (k, l) -> Pick(l, goal == k) { goal = k } } }
                OutlinedTextField(diet, { diet = it }, label = { Text("Food preferences (e.g. desi food, no beef, vegetarian)") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                Button(
                    onClick = {
                        val a = age.toIntOrNull(); val h = height.toDoubleOrNull(); val w = weight.toDoubleOrNull()
                        if (a == null || h == null || w == null || a !in 12..100 || h !in 100.0..230.0 || w !in 30.0..300.0) {
                            Toast.makeText(ctx, "Please enter a valid age, height (cm) and weight (kg).", Toast.LENGTH_LONG).show()
                        } else {
                            val i = FitnessInput(a, male, h, w, activity, goal, diet)
                            val r = Fitness.calculate(i)
                            input = i; result = r
                            Fitness.saveEntry(ctx, i, r)
                            MemoryStore.remember(ctx, MemoryCategories.HEALTH,
                                "Fitness profile (${SimpleDateFormat("d MMM yyyy", Locale.ENGLISH).format(Date())}): ${i.age}y ${if (male) "male" else "female"}, " +
                                    "${i.heightCm.toInt()} cm, ${i.weightKg} kg, BMI ${"%.1f".format(r.bmi)}, goal: ${Fitness.goals.first { it.first == goal }.second}, " +
                                    "target ${r.target} kcal/day, protein ${r.protein} g" + if (diet.isNotBlank()) ", food preferences: $diet" else "")
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Pink)
                ) { Text("Calculate", color = Bg) }
            }

            result?.let { r ->
                SectionCard("Results") {
                    Line("BMI", "%.1f — %s".format(r.bmi, r.bmiCategory))
                    Line("BMR (at rest)", "${r.bmr} kcal")
                    Line("TDEE (daily burn)", "${r.tdee} kcal")
                    Line("Daily target", "${r.target} kcal" + when { r.adjustment < 0 -> " (deficit ${-r.adjustment})"; r.adjustment > 0 -> " (surplus +${r.adjustment})"; else -> "" })
                    Line("Protein", "${r.protein} g")
                    Line("Carbs", "${r.carbs} g")
                    Line("Fat", "${r.fat} g")
                    if (r.warning.isNotBlank()) Text("⚠️ ${r.warning}", color = Amber, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                    Text("Estimates from standard formulas (Mifflin-St Jeor). For medical conditions, check with a doctor or dietitian.",
                        color = TextDim, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                }
                val i = input
                if (i != null) {
                    val base = "My details: ${i.age} years, ${if (i.male) "male" else "female"}, ${i.heightCm.toInt()} cm, ${i.weightKg} kg. " +
                        "Goal: ${Fitness.goals.first { it.first == i.goal }.second}. Daily target ${r.target} kcal, protein ${r.protein} g, carbs ${r.carbs} g, fat ${r.fat} g." +
                        (if (i.diet.isNotBlank()) " Food preferences: ${i.diet}." else "")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                        OutlinedButton(onClick = { onAskFriday("$base Make me a simple 7-day Pakistani meal plan (desi foods, easy to cook, with approximate calories and protein per meal).") },
                            modifier = Modifier.weight(1f)) { Text("🍛 Meal plan") }
                        OutlinedButton(onClick = { onAskFriday("$base Make me a weekly workout routine I can follow (home or gym), with sets and reps.") },
                            modifier = Modifier.weight(1f)) { Text("🏋️ Workout") }
                    }
                }
            }

            if (history.length() > 1) SectionCard("Weight history") {
                val fmt = SimpleDateFormat("d MMM yyyy", Locale.ENGLISH)
                for (k in (history.length() - 1) downTo maxOf(0, history.length() - 10)) {
                    val o = history.optJSONObject(k) ?: continue
                    Line(fmt.format(Date(o.optLong("date"))), "${o.optDouble("weight")} kg · BMI ${"%.1f".format(o.optDouble("bmi"))}")
                }
            }
            Text("Tip: in chat you can send a photo of your meal and ask \"is meal mein kitni calories aur protein hain?\"",
                color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(vertical = 12.dp))
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun Line(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, color = TextDim, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(value, color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Pick(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(label, color = if (selected) Bg else TextMain, fontSize = 12.sp,
        modifier = Modifier.padding(end = 6.dp, bottom = 6.dp).clip(RoundedCornerShape(50))
            .background(if (selected) Pink else Card).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp))
}
