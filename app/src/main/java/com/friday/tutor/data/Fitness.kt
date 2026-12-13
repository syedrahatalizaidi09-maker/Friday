package com.friday.tutor.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToInt

data class FitnessInput(
    val age: Int, val male: Boolean, val heightCm: Double, val weightKg: Double,
    val activity: Double, val goal: String, val diet: String,
)

data class FitnessResult(
    val bmi: Double, val bmiCategory: String, val bmr: Int, val tdee: Int, val target: Int,
    val adjustment: Int, val protein: Int, val fat: Int, val carbs: Int, val warning: String,
)

object Fitness {
    val activities = listOf(
        1.2 to "Sedentary (desk job, little exercise)",
        1.375 to "Light (exercise 1–3 days/week)",
        1.55 to "Moderate (exercise 3–5 days/week)",
        1.725 to "Very active (6–7 days/week)",
        1.9 to "Athlete / physical job",
    )
    val goals = listOf("lose" to "Lose weight", "maintain" to "Maintain", "gain" to "Build muscle")

    /** Mifflin-St Jeor BMR, activity multiplier TDEE, simple macro split. */
    fun calculate(i: FitnessInput): FitnessResult {
        val h = i.heightCm / 100.0
        val bmi = i.weightKg / (h * h)
        val cat = when {
            bmi < 18.5 -> "Underweight"
            bmi < 23 -> "Normal (Asian cut-off)"
            bmi < 25 -> "Overweight risk (Asian cut-off)"
            bmi < 30 -> "Overweight"
            else -> "Obese"
        }
        val bmr = 10 * i.weightKg + 6.25 * i.heightCm - 5 * i.age + if (i.male) 5 else -161
        val tdee = bmr * i.activity
        val adj = when (i.goal) { "lose" -> -500; "gain" -> 300; else -> 0 }
        val minSafe = if (i.male) 1500 else 1200
        var target = (tdee + adj).roundToInt()
        var warning = ""
        if (target < minSafe) {
            target = minSafe
            warning = "Calories were raised to a safe minimum of $minSafe kcal. Very low-calorie diets should be done only under medical supervision."
        }
        val proteinPerKg = when (i.goal) { "lose" -> 1.8; "gain" -> 1.8; else -> 1.4 }
        val protein = (proteinPerKg * i.weightKg).roundToInt()
        val fat = (target * 0.27 / 9).roundToInt()
        val carbs = ((target - protein * 4 - fat * 9) / 4.0).roundToInt().coerceAtLeast(0)
        return FitnessResult(bmi, cat, bmr.roundToInt(), tdee.roundToInt(), target, adj, protein, fat, carbs, warning)
    }

    // ---- history (weight tracking) ----
    private fun file(ctx: Context) = File(ctx.filesDir, "fitness.json")

    fun saveEntry(ctx: Context, i: FitnessInput, r: FitnessResult) {
        val a = history(ctx)
        a.put(JSONObject().put("date", System.currentTimeMillis()).put("age", i.age).put("male", i.male)
            .put("height", i.heightCm).put("weight", i.weightKg).put("activity", i.activity).put("goal", i.goal)
            .put("diet", i.diet).put("target", r.target).put("bmi", r.bmi))
        try { file(ctx).writeText(a.toString()) } catch (_: Exception) {}
    }

    fun history(ctx: Context): JSONArray = try {
        val f = file(ctx); if (f.exists()) JSONArray(f.readText()) else JSONArray()
    } catch (e: Exception) { JSONArray() }

    fun last(ctx: Context): JSONObject? = history(ctx).let { if (it.length() == 0) null else it.optJSONObject(it.length() - 1) }
}
