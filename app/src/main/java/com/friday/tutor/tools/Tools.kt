package com.friday.tutor.tools

import android.content.Context
import com.friday.tutor.data.MemoryStore
import com.friday.tutor.data.NotesStore
import com.friday.tutor.data.SessionStore
import com.friday.tutor.data.TaskStore
import com.friday.tutor.mg.MetalGuardian
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Friday's tools (function calling). The same declarations are used in calls (Gemini Live)
 * and could be reused elsewhere. Every tool runs locally on the phone.
 */
object Tools {

    private fun fn(name: String, description: String, props: Map<String, String>, required: List<String> = props.keys.toList()): JSONObject {
        val p = JSONObject()
        props.forEach { (k, d) -> p.put(k, JSONObject().put("type", "STRING").put("description", d)) }
        val o = JSONObject().put("name", name).put("description", description)
        if (props.isNotEmpty()) {
            o.put("parameters", JSONObject().put("type", "OBJECT").put("properties", p)
                .put("required", JSONArray(required)))
        }
        return o
    }

    fun declarations(): JSONArray = JSONArray().apply {
        put(fn("save_memory",
            "Save an important long-term fact about the user so you remember it in future conversations: personal details, preferences, goals, projects and their progress, decisions, instructions about how to behave, follow-ups, English weaknesses, health/fitness data. Save in English, one clear sentence. Call it quietly; don't announce every save.",
            mapOf("category" to "One of: About me, Preferences, Goals, Projects, Decisions & instructions, Follow-ups, English learning, Health & fitness, Knowledge, Work style, Other",
                "text" to "The fact to remember, one clear sentence")))
        put(fn("search_memory",
            "Search your long-term memory, past conversation summaries/transcripts and saved notes when the user refers to something from before (e.g. 'remember what we discussed about...', a project, a person) that is not already in your context.",
            mapOf("query" to "Keywords to search for")))
        put(fn("forget_memory", "Delete memories matching the query when the user asks you to forget something.",
            mapOf("query" to "What to forget")))
        put(fn("create_note",
            "Create a new note/document for the user (e.g. 'note these points, file name Caricef Marketing Strategy'). Write content in clean, well organised bullet points (markdown: '# Heading', '- point'). Keep the user's language for the content unless they ask otherwise.",
            mapOf("title" to "Document title / file name", "content" to "Organised content")))
        put(fn("add_to_note",
            "Add new points to an existing note/document (found by title, approximate match is fine).",
            mapOf("title" to "Title of the existing note", "content" to "New content to append, organised as bullet points")))
        put(fn("read_note", "Open/read a saved note so you can discuss, summarise or edit it.",
            mapOf("title" to "Title of the note")))
        put(fn("rewrite_note",
            "Replace the full content of an existing note (to edit, delete points, reorganise or summarise it). Read it first.",
            mapOf("title" to "Title of the note", "content" to "The complete new content")))
        put(fn("delete_note", "Delete a note. Only after the user clearly confirmed.",
            mapOf("title" to "Title of the note")))
        put(fn("list_notes", "List the user's saved notes/documents (titles and dates).", emptyMap()))
        put(fn("add_task",
            "Create a task or reminder for the user. If a time is given, the phone will show a reminder notification then.",
            mapOf("text" to "What to do",
                "due" to "Optional local date-time 'YYYY-MM-DD HH:MM' for the reminder (convert 'tomorrow 5 pm' etc. using today's date), or empty"),
            listOf("text")))
        put(fn("list_tasks", "List the user's open tasks and reminders.", emptyMap()))
        put(fn("complete_task", "Mark a task as done.", mapOf("query" to "Words from the task")))
        put(fn("mg_market",
            "Metal Guardian (the user's gold trading app): live gold price plus the app robot's latest analysis (state, composite score), macro series, upcoming USD news and headlines. Use for any question about gold / the market right now.",
            emptyMap()))
        put(fn("mg_my_trading",
            "Metal Guardian: the user's OWN data from the app — open trade, recent signals, trade journal, PMEX offset. Read-only. Needs the user to be logged in to Friday with the same account.",
            emptyMap()))
        put(fn("mg_signal_report",
            "Metal Guardian: the robot's signal log — how each signal type performed (success %, net R) and the last gold signals with results.",
            emptyMap()))
        put(fn("mg_app_code",
            "Metal Guardian: read the app's project overview and file list (empty path) or one source file (e.g. 'src/js/engine.js') to discuss features, bugs, weaknesses and improvements.",
            mapOf("path" to "File path from the file list, or empty for the overview"), emptyList()))
        put(fn("end_call",
            "End the call. Use ONLY when the user clearly wants to finish (e.g. 'goodbye', 'let's talk later', 'call khatam karo'). Say a short goodbye first, then call this.",
            emptyMap()))
    }

    /** Result of running a tool. [endCall] asks the app to hang up. */
    data class Result(val json: JSONObject, val endCall: Boolean = false, val changedNotes: Boolean = false)

    private val fmt = SimpleDateFormat("d MMM yyyy HH:mm", Locale.ENGLISH)

    fun run(ctx: Context, name: String, args: JSONObject): Result {
        fun a(k: String) = args.optString(k).trim()
        fun ok() = JSONObject().put("status", "ok")
        return try {
            when (name) {
                "save_memory" -> {
                    if (a("text").isBlank()) Result(JSONObject().put("status", "error").put("message", "empty text"))
                    else { MemoryStore.remember(ctx, a("category"), a("text")); Result(ok()) }
                }
                "search_memory" -> {
                    val q = a("query")
                    val mem = MemoryStore.search(ctx, q).map { "[${it.category}] ${it.text}" }
                    val sessions = SessionStore.search(ctx, q)
                    val notes = NotesStore.all(ctx).filter { n -> q.split(" ").any { it.length > 2 && n.title.contains(it, true) || it.length > 3 && n.content.contains(it, true) } }
                        .take(5).map { "${it.title} (updated ${fmt.format(Date(it.updated))})" }
                    Result(ok().put("memories", JSONArray(mem)).put("past_conversations", JSONArray(sessions))
                        .put("notes", JSONArray(notes)))
                }
                "forget_memory" -> Result(ok().put("deleted", MemoryStore.forget(ctx, a("query"))))
                "create_note" -> {
                    val existing = NotesStore.find(ctx, a("title"))
                    if (existing != null && existing.title.equals(a("title"), true)) {
                        NotesStore.append(ctx, existing, a("content"))
                        Result(ok().put("note", existing.title).put("info", "A note with this title existed; content was added to it."), changedNotes = true)
                    } else {
                        val n = NotesStore.create(ctx, a("title"), a("content"))
                        Result(ok().put("note", n.title), changedNotes = true)
                    }
                }
                "add_to_note" -> {
                    val n = NotesStore.find(ctx, a("title"))
                    if (n == null) Result(JSONObject().put("status", "not_found")
                        .put("existing_titles", JSONArray(NotesStore.all(ctx).take(20).map { it.title })))
                    else { NotesStore.append(ctx, n, a("content")); Result(ok().put("note", n.title), changedNotes = true) }
                }
                "read_note" -> {
                    val n = NotesStore.find(ctx, a("title"))
                    if (n == null) Result(JSONObject().put("status", "not_found")
                        .put("existing_titles", JSONArray(NotesStore.all(ctx).take(20).map { it.title })))
                    else Result(ok().put("title", n.title).put("updated", fmt.format(Date(n.updated))).put("content", n.content.take(8000)))
                }
                "rewrite_note" -> {
                    val n = NotesStore.find(ctx, a("title"))
                    if (n == null) Result(JSONObject().put("status", "not_found"))
                    else {
                        NotesStore.save(ctx, n.copy(content = a("content"), updated = System.currentTimeMillis()))
                        Result(ok().put("note", n.title), changedNotes = true)
                    }
                }
                "delete_note" -> {
                    val n = NotesStore.find(ctx, a("title"))
                    if (n == null) Result(JSONObject().put("status", "not_found"))
                    else { NotesStore.delete(ctx, n.id); Result(ok().put("deleted", n.title), changedNotes = true) }
                }
                "list_notes" -> Result(ok().put("notes", JSONArray(NotesStore.all(ctx).take(40).map {
                    "${it.title} — created ${fmt.format(Date(it.created))}, updated ${fmt.format(Date(it.updated))}"
                })))
                "add_task" -> {
                    val due = TaskStore.parseDue(a("due"))
                    val t = TaskStore.add(ctx, a("text"), due)
                    Result(ok().put("task", t.text).put("reminder", if (due > 0) fmt.format(Date(due)) else "none"))
                }
                "list_tasks" -> Result(ok().put("open_tasks", JSONArray(TaskStore.all(ctx).filter { !it.done }.take(30).map {
                    it.text + if (it.due > 0) " (due ${fmt.format(Date(it.due))})" else ""
                })))
                "complete_task" -> {
                    val t = TaskStore.find(ctx, a("query"))
                    if (t == null) Result(JSONObject().put("status", "not_found"))
                    else { TaskStore.setDone(ctx, t.id, true); Result(ok().put("done", t.text)) }
                }
                "mg_market" -> Result(ok().put("data", MetalGuardian.market()))
                "mg_my_trading" -> Result(ok().put("data", MetalGuardian.myTrading(ctx)))
                "mg_signal_report" -> Result(ok().put("data", MetalGuardian.signalReport()))
                "mg_app_code" -> Result(ok().put("data", MetalGuardian.code(a("path"))))
                "end_call" -> Result(ok(), endCall = true)
                else -> Result(JSONObject().put("status", "error").put("message", "unknown tool $name"))
            }
        } catch (e: Exception) {
            Result(JSONObject().put("status", "error").put("message", e.message ?: "failed"))
        }
    }
}
