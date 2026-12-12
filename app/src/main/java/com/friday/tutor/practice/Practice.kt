package com.friday.tutor.practice

import com.friday.tutor.data.Profile

/** Built-in sentences for offline practice (used together with the learner's own corrected sentences). */
object PhraseBank {
    val sentences: Map<String, List<String>> = mapOf(
        "Daily life" to listOf(
            "I usually wake up at seven and have a cup of tea before work.",
            "Yesterday I went to the market with my brother.",
            "I'm thinking about going for a walk this evening.",
            "Could you please tell me where the nearest pharmacy is?",
            "I didn't sleep well last night, so I'm a bit tired today.",
            "We are planning a family dinner this weekend.",
        ),
        "Work & meetings" to listOf(
            "Let me share a quick update on our progress this month.",
            "Could you please send me the report by Friday?",
            "I'd like to add one point before we move on.",
            "I completely agree with you, but we should also consider the budget.",
            "Sorry, could you repeat that? I didn't catch the last part.",
            "Let's schedule a follow-up meeting next week.",
        ),
        "Sales" to listOf(
            "Thank you for your time. I'd like to tell you about our new product.",
            "This product is clinically proven and very safe for daily use.",
            "What challenges are your patients facing right now?",
            "If you have any questions, I'll be happy to answer them.",
            "Our sales increased by twenty percent compared to last year.",
            "May I visit you again next week to get your feedback?",
        ),
        "Marketing" to listOf(
            "Our target audience is young professionals in big cities.",
            "We need a clear message that customers can remember easily.",
            "The campaign performed better than we expected.",
            "Let's compare our brand with the main competitors.",
            "Social media is the most effective channel for this product.",
        ),
        "Small talk" to listOf(
            "How was your weekend? Did you do anything interesting?",
            "The weather is really pleasant today, isn't it?",
            "I've heard a lot about you. It's nice to finally meet you.",
            "What do you usually do in your free time?",
            "That sounds amazing! How did you get into that?",
        ),
        "Opinions" to listOf(
            "In my opinion, technology has made our lives much easier.",
            "I see your point, but I have a slightly different view.",
            "One advantage is that it saves time; however, it can be expensive.",
            "I'm not sure about that. Could you give me an example?",
        ),
    )

    /** Practice list: the learner's own sentences first, then built-in ones. */
    fun forLearner(p: Profile, category: String?): List<String> {
        val own = (p.practice + p.mistakes.map { it.correct }).distinct()
        return if (category == null || category == MY) {
            own.ifEmpty { sentences.values.flatten() }
        } else sentences[category] ?: emptyList()
    }

    const val MY = "My sentences"
}

data class WordResult(val word: String, val ok: Boolean)

/** Compares what the learner said with the target sentence, word by word. */
object Compare {
    private fun norm(s: String): List<String> =
        s.lowercase()
            .replace("’", "'")
            .replace(Regex("[^a-z0-9' ]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }

    fun score(target: String, spoken: String): Pair<Int, List<WordResult>> {
        val tWords = target.split(Regex("\\s+")).filter { it.isNotBlank() }
        val t = tWords.map { norm(it).joinToString("") }
        val s = norm(spoken)
        // longest common subsequence to mark which target words were said
        val dp = Array(t.size + 1) { IntArray(s.size + 1) }
        for (i in t.indices.reversed()) for (j in s.indices.reversed()) {
            dp[i][j] = if (t[i] == s[j]) dp[i + 1][j + 1] + 1 else maxOf(dp[i + 1][j], dp[i][j + 1])
        }
        val ok = BooleanArray(t.size)
        var i = 0; var j = 0
        while (i < t.size && j < s.size) {
            when {
                t[i] == s[j] -> { ok[i] = true; i++; j++ }
                dp[i + 1][j] >= dp[i][j + 1] -> i++
                else -> j++
            }
        }
        val matched = ok.count { it }
        val extra = (s.size - matched).coerceAtLeast(0)
        val pct = if (t.isEmpty()) 0 else (100 * matched / (t.size + extra / 2)).coerceIn(0, 100)
        return pct to tWords.mapIndexed { k, w -> WordResult(w, ok[k] || t[k].isEmpty()) }
    }
}
